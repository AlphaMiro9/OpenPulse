// Accounts. Nobody can sign up on their own: a new account needs an invitation. An
// account can have several ways to sign in, and none of them leaves anything readable in the
// database: a password arrives already stretched by the browser and is salted and hashed again,
// a passkey only has its public key here, and of Discord only the number of the account is kept.
import { latest, note } from './log.js';
import { body, cookie, DAY, digest, fromBase64, line, MINUTE, newId, Problem, random, same, setCookie, toBase64 } from './tools.js';

const SESSION = '__Host-session';
const SESSION_AGE = 60 * DAY;
const INVITE_AGE = 7 * DAY;
const MAX_FAILS = 10;
const LOCK = 5 * MINUTE;
/** From least to most; whoever has a role may do what the ones before it may. */
const ROLES = ['partner', 'admin', 'owner'];
/** The roles people can be given. */
const GIVEN = ['partner', 'admin'];

const encoder = new TextEncoder();
const EMPTY = { status: 204 };

export async function currentUser(request, db) {
  const session = cookie(request, SESSION);
  if (!session) return null;
  return db.prepare('SELECT u.id, u.name, u.role FROM session s JOIN user u ON u.id = s.user WHERE s.id = ? AND s.until > ? AND u.blocked = 0').bind(await digest(session), Date.now()).first();
}

export const hasRole = (user, role) => ROLES.indexOf(user.role) >= ROLES.indexOf(role);

export async function signedIn(request, db, role) {
  const user = await currentUser(request, db);
  if (!user) throw new Problem('signed-out', 401);
  if (role && !hasRole(user, role)) throw new Problem('forbidden', 403);
  return user;
}

async function startSession(db, user) {
  const account = await db.prepare('SELECT blocked FROM user WHERE id = ?').bind(user).first();
  if (!account || account.blocked) throw new Problem('blocked', 403);
  const session = random();
  await db.batch([
    db.prepare('DELETE FROM session WHERE until < ?').bind(Date.now()),
    db.prepare('INSERT INTO session (id, user, until) VALUES (?, ?, ?)').bind(await digest(session), user, Date.now() + SESSION_AGE),
  ]);
  return setCookie(SESSION, session, SESSION_AGE / 1000);
}

const enter = async (db, user) => new Response(null, { ...EMPTY, headers: { 'Set-Cookie': await startSession(db, user) } });

export async function me(request, db) {
  const user = await currentUser(request, db);
  if (!user) return Response.json({ user: null });
  const logins = await db.prepare('SELECT DISTINCT kind FROM login WHERE user = ?').bind(user.id).all();
  return Response.json({ user: { ...user, logins: logins.results.map((login) => login.kind) } });
}

export async function signOut(request, db) {
  const session = cookie(request, SESSION);
  if (session) await db.prepare('DELETE FROM session WHERE id = ?').bind(await digest(session)).run();
  return new Response(null, { ...EMPTY, headers: { 'Set-Cookie': setCookie(SESSION, '', 0) } });
}

function nameOf(value) {
  const name = line(value, 31);
  if (name.length < 2 || name.length > 30) throw new Problem('name');
  return name;
}

const invitation = async (db, code) => {
  const found = code && await db.prepare('SELECT i.role, i.user, u.name FROM invite i LEFT JOIN user u ON u.id = i.user WHERE i.id = ? AND i.until > ?').bind(await digest(String(code)), Date.now()).first();
  if (!found) throw new Problem('invite', 403);
  return found;
};

export async function readInvite(request, db) {
  const { role, name } = await invitation(db, (await body(request)).invite);
  return Response.json({ role, name });
}

/**
 * The account a new way to sign in belongs to: the one the invitation was made for, a new one with
 * the invitation's role, or without an invitation the one that is signed in. Uses the invitation up.
 */
async function owner(request, db, code, name, findName = false) {
  if (!code) return (await signedIn(request, db)).id;
  const invite = await invitation(db, code);
  if (!invite.user) {
    name = nameOf(name);
    for (let i = 2; await db.prepare('SELECT 1 FROM user WHERE handle = ?').bind(name.toLowerCase()).first(); i++) {
      if (!findName || i > 50) throw new Problem('taken', 409);
      name = `${name.replace(/ \d+$/, '').slice(0, 26)} ${i}`;
    }
  }
  // Only one of two requests at the same moment gets a row back.
  const used = await db.prepare('DELETE FROM invite WHERE id = ? RETURNING id').bind(await digest(String(code))).first();
  if (!used) throw new Problem('invite', 403);
  if (invite.user) return invite.user;
  const id = newId();
  await db.prepare('INSERT INTO user (id, name, handle, role, created) VALUES (?, ?, ?, ?, ?)').bind(id, name, name.toLowerCase(), invite.role, Date.now()).run();
  await note(db, name, 'joined', invite.role);
  return id;
}

// Password. The browser sends PBKDF2 of it (see stretch in docs/account/signin.js), never the password.

const seal = (salt, key) => digest(`${salt}:${key}`);

function stretched(key) {
  if (fromBase64(key).length !== 32) throw new Problem('request');
  return key;
}

export async function setPassword(request, db) {
  const { invite, name, key } = await body(request);
  stretched(key);
  const user = await owner(request, db, invite, name);
  const salt = random();
  const statements = [
    db.prepare(`INSERT INTO login (id, user, kind, secret) VALUES (?1, ?2, 'password', ?3)
      ON CONFLICT (id) DO UPDATE SET secret = ?3, fails = 0, locked = 0`).bind(`password:${user}`, user, `${salt}:${await seal(salt, key)}`),
    // Whoever knew the old password is out.
    db.prepare('DELETE FROM session WHERE user = ?').bind(user),
  ];
  await db.batch(statements);
  return enter(db, user);
}

export async function passwordSignIn(request, db) {
  const { name, key } = await body(request);
  stretched(key);
  const login = await db.prepare("SELECT l.id, l.user, l.secret, l.locked FROM login l JOIN user u ON u.id = l.user WHERE u.handle = ? AND l.kind = 'password'")
    .bind(line(name, 31).toLowerCase()).first();
  if (login && login.locked > Date.now()) throw new Problem('locked', 429);
  const [salt, hash] = login ? login.secret.split(':') : ['', ''];
  if (!same(await seal(salt, key), hash)) {
    if (login) {
      await db.prepare('UPDATE login SET locked = CASE WHEN fails + 1 >= ?1 THEN ?2 ELSE 0 END, fails = CASE WHEN fails + 1 >= ?1 THEN 0 ELSE fails + 1 END WHERE id = ?3')
        .bind(MAX_FAILS, Date.now() + LOCK, login.id).run();
    }
    throw new Problem('password', 401);
  }
  await db.prepare('UPDATE login SET fails = 0 WHERE id = ?').bind(login.id).run();
  return enter(db, login.user);
}

// Passkey: fingerprint, face or PIN of the device (WebAuthn).

const KEYS = {
  [-7]: { import: { name: 'ECDSA', namedCurve: 'P-256' }, verify: { name: 'ECDSA', hash: 'SHA-256' } },
  [-257]: { import: { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, verify: { name: 'RSASSA-PKCS1-v1_5' } },
};

export async function newChallenge(request, db) {
  const id = random();
  await db.batch([
    db.prepare('DELETE FROM challenge WHERE until < ?').bind(Date.now()),
    db.prepare('INSERT INTO challenge (id, until) VALUES (?, ?)').bind(id, Date.now() + 5 * MINUTE),
  ]);
  return Response.json({ challenge: id });
}

/** Checks what the device says it signed: for this website, just now, with the person confirmed. */
async function checkDevice(request, db, type, client, data) {
  const { origin, hostname } = new URL(request.url);
  let said;
  try {
    said = JSON.parse(new TextDecoder().decode(client));
  } catch {
    throw new Problem('passkey', 401);
  }
  const site = new Uint8Array(await crypto.subtle.digest('SHA-256', encoder.encode(hostname)));
  const fresh = await db.prepare('DELETE FROM challenge WHERE id = ? AND until > ? RETURNING id').bind(String(said.challenge), Date.now()).first();
  const PRESENT_AND_VERIFIED = 0b101;
  if (!fresh || said.type !== type || said.origin !== origin || said.crossOrigin || data.length < 37
    || !site.every((byte, i) => data[i] === byte) || (data[32] & PRESENT_AND_VERIFIED) !== PRESENT_AND_VERIFIED) throw new Problem('passkey', 401);
}

/** An ECDSA signature as WebCrypto wants it: r and s at full length instead of wrapped in DER. */
function plainSignature(der) {
  const plain = new Uint8Array(64);
  let at = 2;
  for (const end of [32, 64]) {
    const length = der[at + 1];
    const number = der.subarray(at + 2, at + 2 + length);
    const trimmed = number.subarray(Math.max(0, number.length - 32));
    if (der[at] !== 0x02) throw new Problem('passkey', 401);
    plain.set(trimmed, end - trimmed.length);
    at += 2 + length;
  }
  return plain;
}

export async function addPasskey(request, db) {
  const { invite, name, id, key, algorithm, client, data } = await body(request);
  await checkDevice(request, db, 'webauthn.create', fromBase64(client), fromBase64(data));
  const kind = KEYS[algorithm];
  if (!kind) throw new Problem('passkey');
  await crypto.subtle.importKey('spki', fromBase64(key), kind.import, false, ['verify']).catch(() => { throw new Problem('passkey'); });
  const login = `passkey:${toBase64(fromBase64(id))}`;
  if (await db.prepare('SELECT 1 FROM login WHERE id = ?').bind(login).first()) throw new Problem('passkey', 409);
  const user = await owner(request, db, invite, name);
  await db.prepare("INSERT INTO login (id, user, kind, secret) VALUES (?, ?, 'passkey', ?)").bind(login, user, `${algorithm}:${key}`).run();
  return enter(db, user);
}

export async function passkeySignIn(request, db) {
  const { id, client, data, signature } = await body(request);
  const [clientBytes, dataBytes, signed] = [client, data, signature].map(fromBase64);
  await checkDevice(request, db, 'webauthn.get', clientBytes, dataBytes);
  const login = await db.prepare("SELECT user, secret FROM login WHERE id = ? AND kind = 'passkey'").bind(`passkey:${id}`).first();
  if (!login) throw new Problem('passkey-unknown', 401);
  const [algorithm, key] = login.secret.split(':');
  const kind = KEYS[algorithm];
  const message = new Uint8Array(dataBytes.length + 32);
  message.set(dataBytes);
  message.set(new Uint8Array(await crypto.subtle.digest('SHA-256', clientBytes)), dataBytes.length);
  const publicKey = await crypto.subtle.importKey('spki', fromBase64(key), kind.import, false, ['verify']);
  if (!await crypto.subtle.verify(kind.verify, publicKey, algorithm === '-7' ? plainSignature(signed) : signed, message)) throw new Problem('passkey', 401);
  return enter(db, login.user);
}

// Discord, with the application the app itself signs in with. PKCE, so there is no secret to keep.

const APPLICATION = '1580624264023908404';
const ATTEMPT = '__Host-discord';
const callback = (request) => `${new URL(request.url).origin}/api/discord/callback`;
const back = (problem, ...cookies) => {
  const headers = new Headers({ Location: `/account/${problem ? `#problem=${problem}` : ''}` });
  for (const value of [setCookie(ATTEMPT, '', 0), ...cookies]) headers.append('Set-Cookie', value);
  return new Response(null, { status: 302, headers });
};

export async function discordStart(request) {
  const invite = new URL(request.url).searchParams.get('invite') || '';
  if (invite && !/^[\w-]{43}$/.test(invite)) throw new Problem('invite', 403);
  const [state, verifier] = [random(), random()];
  const query = new URLSearchParams({ client_id: APPLICATION, response_type: 'code', redirect_uri: callback(request), scope: 'identify', state, code_challenge_method: 'S256', code_challenge: await digest(verifier) });
  return new Response(null, { status: 302, headers: { Location: `https://discord.com/oauth2/authorize?${query}`, 'Set-Cookie': setCookie(ATTEMPT, `${state}.${verifier}.${invite}`, 600) } });
}

export async function discordCallback(request, db) {
  const { searchParams } = new URL(request.url);
  const [state, verifier, invite] = (cookie(request, ATTEMPT) || '').split('.');
  if (!state || !same(state, searchParams.get('state') || '')) return back('discord');
  if (!searchParams.get('code')) return back('discord');
  const tokens = await fetch('https://discord.com/api/v10/oauth2/token', {
    method: 'POST',
    body: new URLSearchParams({ client_id: APPLICATION, grant_type: 'authorization_code', code: searchParams.get('code'), redirect_uri: callback(request), code_verifier: verifier }),
  });
  if (!tokens.ok) {
    console.log(`Discord token ${tokens.status}`);
    return back('discord');
  }
  const { access_token: token } = await tokens.json();
  const answer = await fetch('https://discord.com/api/v10/users/@me', { headers: { Authorization: `Bearer ${token}` } });
  if (!answer.ok) return back('discord');
  const person = await answer.json();

  const id = `discord:${person.id}`;
  const known = await db.prepare('SELECT user FROM login WHERE id = ?').bind(id).first();
  try {
    if (known) return back('', await startSession(db, known.user));
    if (!invite && !await currentUser(request, db)) return back('no-account');
    const user = await owner(request, db, invite, line(person.global_name || person.username, 30).padEnd(2, '_'), true);
    await db.prepare("INSERT INTO login (id, user, kind) VALUES (?, ?, 'discord')").bind(id, user).run();
    return back('', await startSession(db, user));
  } catch (error) {
    if (error instanceof Problem) return back(error.message);
    throw error;
  }
}

// Managing accounts. Admins look after partners. The owner alone looks after admins too, and nobody
// can demote, delete or lock out the owner: that role is never given here, only in the database.

const manages = (user, account) => (user.role === 'owner' ? account.role !== 'owner' : user.role === 'admin' && account.role === 'partner');

async function managed(user, db, id) {
  const account = await db.prepare('SELECT id, name, role FROM user WHERE id = ?').bind(String(id)).first();
  if (!account) throw new Problem('missing', 404);
  if (!manages(user, account)) throw new Problem('forbidden', 403);
  return account;
}

export async function accounts(request, db) {
  await signedIn(request, db, 'admin');
  const { results } = await db.prepare(`SELECT u.id, u.name, u.role, u.created, u.blocked, (SELECT count(*) FROM list l WHERE l.user = u.id) AS lists,
    (SELECT group_concat(DISTINCT kind) FROM login WHERE user = u.id) AS logins FROM user u ORDER BY u.created`).all();
  return Response.json({ accounts: results });
}

export async function invite(request, db) {
  const user = await signedIn(request, db, 'admin');
  const wanted = await body(request);
  const account = wanted.user ? await managed(user, db, wanted.user) : null;
  if (!account && !GIVEN.includes(wanted.role)) throw new Problem('request');
  if (!account && !manages(user, wanted)) throw new Problem('forbidden', 403);
  const code = random();
  await db.batch([
    db.prepare('DELETE FROM invite WHERE until < ?').bind(Date.now()),
    db.prepare('INSERT INTO invite (id, role, user, until, maker) VALUES (?, ?, ?, ?, ?)').bind(await digest(code), (account || wanted).role, account && account.id, Date.now() + INVITE_AGE, user.name),
  ]);
  await note(db, user.name, account ? 'reset' : 'invited', account ? account.name : wanted.role);
  return Response.json({ invite: code });
}

// Only for the owner.

/** The invitations nobody has used yet. The id is a hash: it takes one back, but opens nothing. */
export async function invites(request, db) {
  await signedIn(request, db, 'owner');
  const { results } = await db.prepare('SELECT i.id, i.role, i.until, i.maker, u.name FROM invite i LEFT JOIN user u ON u.id = i.user WHERE i.until > ? ORDER BY i.until DESC').bind(Date.now()).all();
  return Response.json({ invites: results });
}

export async function revoke(request, db, id) {
  const user = await signedIn(request, db, 'owner');
  const gone = await db.prepare('DELETE FROM invite WHERE id = ? RETURNING role').bind(id).first();
  if (!gone) throw new Problem('missing', 404);
  await note(db, user.name, 'revoked', gone.role);
  return new Response(null, EMPTY);
}

/** A blocked account cannot sign in and its charts are hidden. Nothing is deleted. */
export async function block(request, db, id) {
  const user = await signedIn(request, db, 'owner');
  const { blocked } = await body(request);
  if (typeof blocked !== 'boolean') throw new Problem('request');
  const account = await managed(user, db, id);
  await db.batch([
    db.prepare('UPDATE user SET blocked = ? WHERE id = ?').bind(blocked ? 1 : 0, id),
    db.prepare('DELETE FROM session WHERE user = ?').bind(id),
    db.prepare('DELETE FROM invite WHERE user = ?').bind(id),
  ]);
  await note(db, user.name, blocked ? 'blocked' : 'unblocked', account.name);
  return new Response(null, EMPTY);
}

export async function log(request, db) {
  await signedIn(request, db, 'owner');
  return Response.json({ log: await latest(db) });
}

export async function setRole(request, db, id) {
  const user = await signedIn(request, db, 'owner');
  const { role } = await body(request);
  if (!GIVEN.includes(role)) throw new Problem('request');
  const account = await managed(user, db, id);
  await db.batch([
    db.prepare('UPDATE user SET role = ? WHERE id = ?').bind(role, id),
    // A sign-in link made by an admin must not open an account that is out of their hands now.
    db.prepare('DELETE FROM invite WHERE user = ?').bind(id),
  ]);
  await note(db, user.name, role === 'admin' ? 'promoted' : 'demoted', account.name);
  return new Response(null, EMPTY);
}

/** Deletes an account with everything it published: one's own, or one that is managed. */
export async function removeAccount(request, db, id) {
  const user = await signedIn(request, db);
  const account = user.id === id ? user : await managed(user, db, id);
  if (account.role === 'owner') throw new Problem('owner', 409);
  await db.prepare('DELETE FROM user WHERE id = ?').bind(id).run();
  await note(db, user.name, 'removed', account.name);
  return new Response(null, EMPTY);
}
