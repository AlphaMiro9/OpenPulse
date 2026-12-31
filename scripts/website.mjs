// The website on this computer, with an empty database in memory.
//   node scripts/website.mjs        serves it at http://localhost:8123 and prints an invitation for an admin
//   node scripts/website.mjs test   checks accounts, rights and published charts
import assert from 'node:assert/strict';
import { createHash, generateKeyPairSync, randomBytes, sign } from 'node:crypto';
import { readFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { DatabaseSync } from 'node:sqlite';
import { onRequest } from '../functions/api/[[path]].js';

const root = new URL('../', import.meta.url);
const sqlite = new DatabaseSync(':memory:');
sqlite.exec(await readFile(new URL('functions/schema.sql', root), 'utf8'));

/** What the functions use of Cloudflare D1. */
const prepare = (query) => {
  const statement = (values) => ({
    bind: (...bound) => statement(bound),
    first: async () => sqlite.prepare(query).get(...values) ?? null,
    all: async () => ({ results: sqlite.prepare(query).all(...values) }),
    run: async () => sqlite.prepare(query).run(...values),
  });
  return statement([]);
};
const DB = { prepare, batch: async (statements) => { for (const statement of statements) await statement.run(); } };
const hash = (text) => createHash('sha256').update(text).digest('base64url');

function invitation(role) {
  const code = randomBytes(32).toString('base64url');
  sqlite.prepare('INSERT INTO invite (id, role, until) VALUES (?, ?, ?)').run(hash(code), role, Date.now() + 1e8);
  return code;
}

const answer = (request) => {
  const path = new URL(request.url).pathname.replace(/^\/api\/?/, '').split('/').filter(Boolean).map(decodeURIComponent);
  return onRequest({ request, env: { DB }, params: { path } });
};

const TYPES = { html: 'text/html; charset=utf-8', js: 'text/javascript', css: 'text/css', png: 'image/png', wasm: 'application/wasm', json: 'application/json' };

function serve() {
  createServer(async (incoming, outgoing) => {
    const url = new URL(incoming.url, 'http://localhost:8123');
    try {
      if (url.pathname.startsWith('/api')) {
        const chunks = [];
        for await (const chunk of incoming) chunks.push(chunk);
        const reply = await answer(new Request(url, { method: incoming.method, headers: incoming.headers, ...(chunks.length && { body: Buffer.concat(chunks) }) }));
        const headers = Object.fromEntries(reply.headers);
        if (reply.headers.has('set-cookie')) headers['set-cookie'] = reply.headers.getSetCookie();
        outgoing.writeHead(reply.status, headers);
        return outgoing.end(Buffer.from(await reply.arrayBuffer()));
      }
      const file = new URL(`docs${url.pathname}${url.pathname.endsWith('/') ? 'index.html' : ''}`, root);
      const content = await readFile(file);
      outgoing.writeHead(200, { 'Content-Type': TYPES[file.pathname.split('.').pop()] || 'text/plain', 'Cache-Control': 'no-store' });
      return outgoing.end(content);
    } catch (error) {
      outgoing.writeHead(404);
      return outgoing.end(error.message);
    }
  }).listen(8123, 'localhost', () => console.log(`http://localhost:8123/account/#invite=${invitation('owner')}`));
}

async function test() {
  const SITE = 'https://site.test';
  let checks = 0;
  const equal = (actual, expected, what = 'not as expected') => { assert.deepEqual(actual, expected, what); checks++; };

  /** A browser: keeps its cookies. */
  function browser(origin = SITE) {
    const jar = new Map();
    return async (method, path, data) => {
      const headers = { Cookie: [...jar].map(([name, value]) => `${name}=${value}`).join('; ') };
      if (method !== 'GET' && origin) headers.Origin = origin;
      const reply = await answer(new Request(`${SITE}/api/${path}`, { method, headers, ...(data !== undefined && { body: typeof data === 'string' ? data : JSON.stringify(data) }) }));
      for (const line of reply.headers.getSetCookie()) {
        assert.match(line, /^__Host-[^;]*; Path=\/; Secure; HttpOnly; SameSite=Lax; Max-Age=\d+$/);
        const [, name, value] = line.match(/^([^=]+)=([^;]*)/);
        if (value) jar.set(name, value); else jar.delete(name);
      }
      const content = reply.status === 204 || reply.status === 302 ? null : await reply.json();
      return { status: reply.status, body: content, error: content?.error, to: reply.headers.get('Location') };
    };
  }
  const key = (text) => createHash('sha256').update(text).digest('base64url');
  const song = { title: 'Lied', artist: 'Band', videoId: 'abcdefghijk', seconds: 61, picture: 'https://i.ytimg.com/vi/a/b.jpg' };

  // Nobody gets in without an invitation, and an invitation works once.
  const admin = browser();
  equal((await admin('GET', 'me')).body, { user: null });
  equal((await admin('POST', 'password/set', { name: 'Chef', key: key('a') })).error, 'signed-out');
  equal((await admin('POST', 'password/set', { name: 'Chef', key: key('a'), invite: 'x' })).error, 'invite');
  const first = invitation('owner');
  equal((await admin('POST', 'invite/read', { invite: first })).body, { role: 'owner', name: null });
  equal((await admin('POST', 'password/set', { name: 'x', key: key('a'), invite: first })).error, 'name');
  equal((await admin('POST', 'password/set', { name: 'Chef', key: 'kurz', invite: first })).error, 'request');
  equal((await admin('POST', 'password/set', { name: ' Chef ', key: key('a'), invite: first })).status, 204);
  equal((await admin('POST', 'password/set', { name: 'Zwei', key: key('a'), invite: first })).error, 'invite');
  const boss = (await admin('GET', 'me')).body.user;
  equal([boss.name, boss.role, boss.logins], ['Chef', 'owner', ['password']]);

  // Nothing readable in the database.
  const stored = JSON.stringify(['login', 'session', 'invite'].map((table) => sqlite.prepare(`SELECT * FROM ${table}`).all()));
  equal([stored.includes(key('a')), stored.includes(first)], [false, false]);

  // Partners: invited by the admin, with rights over their own charts only.
  const invite = async (data) => (await admin('POST', 'invites', data)).body.invite;
  const partner = browser();
  const second = await invite({ role: 'partner' });
  equal((await partner('POST', 'password/set', { name: 'CHEF', key: key('b'), invite: second })).error, 'taken');
  equal((await partner('POST', 'password/set', { name: 'Zoë', key: key('b'), invite: second })).status, 204);
  const zoe = (await partner('GET', 'me')).body.user;
  equal(zoe.role, 'partner');
  for (const [method, path, data] of [['GET', 'accounts'], ['POST', 'invites', { role: 'admin' }], ['PUT', `accounts/${zoe.id}`, { role: 'admin' }], ['DELETE', `accounts/${boss.id}`]]) {
    equal((await partner(method, path, data)).error, 'forbidden', `${method} ${path}`);
    equal((await browser()(method, path, data)).error, 'signed-out', `${method} ${path}`);
  }
  for (const role of ['king', 'owner']) equal((await admin('POST', 'invites', { role })).error, 'request');

  // Other websites cannot act for somebody who is signed in.
  const foreign = browser('https://evil.test');
  equal((await foreign('POST', 'sign-out')).error, 'forbidden');
  equal((await browser(null)('POST', 'password/sign-in', { name: 'Chef', key: key('a') })).error, 'forbidden');

  // Signing in, and a pause after ten wrong passwords.
  const guess = browser();
  equal((await guess('POST', 'password/sign-in', { name: 'Niemand', key: key('a') })).error, 'password');
  equal((await guess('POST', 'password/sign-in', { name: 'zoë', key: key('b') })).status, 204);
  for (let i = 0; i < 10; i++) equal((await browser()('POST', 'password/sign-in', { name: 'Zoë', key: key(`${i}`) })).error, 'password');
  equal((await browser()('POST', 'password/sign-in', { name: 'Zoë', key: key('b') })).error, 'locked');
  sqlite.exec('UPDATE login SET locked = 1');
  equal((await browser()('POST', 'password/sign-in', { name: 'Zoë', key: key('b') })).status, 204);

  // A new sign-in link keeps the account, and the old password and sessions are gone.
  const again = browser();
  const reset = await invite({ user: zoe.id });
  equal((await again('POST', 'invite/read', { invite: reset })).body, { role: 'partner', name: 'Zoë' });
  equal((await again('POST', 'password/set', { name: 'egal', key: key('c'), invite: reset })).status, 204);
  equal((await again('GET', 'me')).body.user.id, zoe.id);
  equal((await partner('GET', 'me')).body.user, null);
  equal((await partner('POST', 'password/sign-in', { name: 'Zoë', key: key('b') })).error, 'password');
  equal((await partner('POST', 'password/sign-in', { name: 'Zoë', key: key('c') })).status, 204);

  // Passkeys, with both kinds of keys devices use.
  for (const [algorithm, pair] of [[-7, generateKeyPairSync('ec', { namedCurve: 'P-256' })], [-257, generateKeyPairSync('rsa', { modulusLength: 2048 })]]) {
    const device = browser();
    const id = randomBytes(16).toString('base64url');
    const speak = async (type, { origin = SITE, host = 'site.test', flags = 5, challenge } = {}) => {
      challenge ??= (await device('POST', 'passkey/challenge')).body.challenge;
      const client = Buffer.from(JSON.stringify({ type, challenge, origin }));
      const data = Buffer.concat([createHash('sha256').update(host).digest(), Buffer.from([flags, 0, 0, 0, 0])]);
      const signature = sign('sha256', Buffer.concat([data, createHash('sha256').update(client).digest()]), pair.privateKey);
      return { id, client: client.toString('base64url'), data: data.toString('base64url'), signature: signature.toString('base64url') };
    };
    const code = await invite({ role: 'partner' });
    const add = async (options) => device('POST', 'passkey/add', { ...await speak('webauthn.create', options), name: `Gerät ${-algorithm}`, invite: code, algorithm, key: pair.publicKey.export({ type: 'spki', format: 'der' }).toString('base64url') });
    equal((await add({ origin: 'https://evil.test' })).error, 'passkey');
    equal((await add()).status, 204);
    await device('POST', 'sign-out');
    equal((await device('GET', 'me')).body.user, null);
    for (const bad of [{ origin: 'https://evil.test' }, { host: 'evil.test' }, { flags: 1 }, { challenge: 'erfunden' }]) {
      equal((await device('POST', 'passkey/sign-in', await speak('webauthn.get', bad))).error, 'passkey', JSON.stringify(bad));
    }
    const good = await speak('webauthn.get');
    for (let i = 0; i < 20; i++) equal((await device('POST', 'passkey/sign-in', await speak('webauthn.get'))).status, 204);
    equal((await device('POST', 'passkey/sign-in', good)).status, 204);
    equal((await device('POST', 'passkey/sign-in', good)).error, 'passkey', 'used twice');
    const forged = await speak('webauthn.get');
    equal((await device('POST', 'passkey/sign-in', { ...forged, signature: good.signature })).error, 'passkey');
    equal((await device('POST', 'passkey/sign-in', { ...await speak('webauthn.get'), id: 'unbekannt' })).error, 'passkey-unknown');
  }

  // Discord.
  const realFetch = globalThis.fetch;
  let person = { id: '1', username: 'chef', global_name: 'Chef' };
  let sent;
  globalThis.fetch = async (address, options) => {
    if (address.endsWith('/token')) { sent = options.body; return Response.json({ access_token: 'x' }); }
    return Response.json(person);
  };
  const visit = async (who, code, state) => {
    const start = await who('GET', `discord/start${code ? `?invite=${code}` : ''}`);
    const to = new URL(start.to);
    const result = await who('GET', `discord/callback?code=c&state=${state || to.searchParams.get('state')}`);
    if (!state) equal(hash(sent.get('code_verifier')), to.searchParams.get('code_challenge'));
    return result.to;
  };
  const chat = browser();
  equal(await visit(chat), '/account/#problem=no-account');
  equal(await visit(chat, await invite({ role: 'partner' }), 'falsch'), '/account/#problem=discord');
  equal(await visit(chat, await invite({ role: 'partner' })), '/account/');
  const other = (await chat('GET', 'me')).body.user;
  equal([other.name, other.logins], ['Chef 2', ['discord']], 'a taken name gets a number');
  await chat('POST', 'sign-out');
  equal(await visit(chat), '/account/');
  equal((await chat('GET', 'me')).body.user.id, other.id);
  person = { id: '2', username: 'zoe' };
  equal(await visit(partner), '/account/');
  equal((await partner('GET', 'me')).body.user.logins.sort(), ['discord', 'password']);
  globalThis.fetch = realFetch;

  // Publishing: cleaned, limited, and changed only by whoever may.
  equal((await browser()('POST', 'lists', { title: 'A', songs: [song] })).error, 'signed-out');
  equal((await partner('POST', 'lists', { title: ' ', songs: [song] })).error, 'title');
  equal((await partner('POST', 'lists', { title: 'A', songs: [] })).error, 'no-songs');
  equal((await partner('POST', 'lists', { title: 'A', songs: [null, 3, {}] })).error, 'no-songs');
  equal((await partner('POST', 'lists', { title: 'A', songs: Array(501).fill(song) })).error, 'many-songs');
  equal((await partner('POST', 'lists', 'kaputt')).error, 'request');
  const { id } = (await partner('POST', 'lists', { title: 'Zoës\u202e  Charts\n', about: '<b>', cover: 'javascript:alert(1)', songs: [song, { title: 'Ohne', videoId: '"><script>', picture: 'https://evil.test/ytimg.com/x.png' }] })).body;
  const list = (await browser()('GET', `lists/${id}`)).body;
  equal([list.title, list.about, list.cover, list.author, list.user], ['Zoës Charts', '<b>', song.picture, 'Zoë', undefined]);
  equal([list.songs[1].videoId, list.songs[1].picture], [null, null]);
  equal((await browser()('GET', `lists/${id}/file`)).body.playlists[0].keys, ['abcdefghijk', 'name:ohne\n']);
  equal((await chat('PUT', `lists/${id}`, { title: 'Meins', songs: [song] })).error, 'forbidden');
  equal((await chat('DELETE', `lists/${id}`)).error, 'forbidden');
  equal((await partner('PUT', `lists/${id}`, { title: 'Neu', songs: [song, song] })).status, 200);
  const file = (await browser()('GET', `lists/${id}/file`)).body;
  equal([file.songs.length, file.songs[0].videoId, file.songs[0].duration, file.playlists[0].videoIds], [1, song.videoId, '1:01', [song.videoId, song.videoId]]);
  equal((await browser()('GET', 'lists')).body.lists.map((entry) => entry.title), ['Neu']);
  equal((await admin('PUT', `lists/${id}`, { title: 'Vom Chef', songs: [song] })).status, 200);

  // A picture of one's own: a JPEG that is kept with the list and shown at an address of its own.
  const jpeg = Buffer.concat([Buffer.from([0xff, 0xd8, 0xff, 0xe0]), randomBytes(3000)]);
  const own = `data:image/jpeg;base64,${jpeg.toString('base64')}`;
  const wrong = [`data:image/svg+xml;base64,${jpeg.toString('base64')}`, `data:image/jpeg;base64,${Buffer.from('<script>').toString('base64')}`, 'data:image/jpeg;base64,', 'data:image/jpeg;base64,<b>', `data:image/jpeg;base64,/9j/${'A'.repeat(410000)}`];
  for (const cover of wrong) equal((await partner('PUT', `lists/${id}`, { title: 'Bild', cover, songs: [song] })).error, 'picture', cover.slice(0, 40));
  equal((await partner('PUT', `lists/${id}`, { title: 'Bild', cover: own, songs: [song] })).status, 200);
  const shown = (await browser()('GET', `lists/${id}`)).body.cover;
  equal(shown.startsWith(`${SITE}/api/lists/${id}/cover?v=`), true);
  equal((await browser()('GET', 'lists')).body.lists.map((entry) => entry.cover), [shown]);
  equal((await browser()('GET', `lists/${id}/file`)).body.playlists[0].thumbnail, shown);
  const seen = await answer(new Request(shown));
  equal([seen.status, seen.headers.get('Content-Type'), seen.headers.get('X-Content-Type-Options'), Buffer.from(await seen.arrayBuffer()).equals(jpeg)], [200, 'image/jpeg', 'nosniff', true]);
  // Saving again keeps it; another list cannot take it over; without one a song's picture is back.
  equal((await partner('PUT', `lists/${id}`, { title: 'Bild 2', cover: shown, songs: [song] })).status, 200);
  equal((await answer(new Request(shown))).status, 200);
  const copy = (await partner('POST', 'lists', { title: 'Kopie', cover: shown, songs: [song] })).body.id;
  equal((await browser()('GET', `lists/${copy}`)).body.cover, song.picture);
  equal((await partner('DELETE', `lists/${copy}`)).status, 204);
  equal((await partner('PUT', `lists/${id}`, { title: 'Vom Chef', cover: null, songs: [song] })).status, 200);
  equal((await browser()('GET', `lists/${id}`)).body.cover, song.picture);
  equal((await browser()('GET', `lists/${id}/cover`)).error, 'missing');
  // The app is not signed in, so it cannot leave one.
  const withPicture = (await browser(null)('POST', 'drafts', { title: 'Entwurf', cover: own, songs: [song] })).body.id;
  equal((await partner('GET', `drafts/${withPicture}`)).body.cover, song.picture);

  for (let i = 1; i < 50; i++) await partner('POST', 'lists', { title: `${i}`, songs: [song] });
  equal((await partner('POST', 'lists', { title: 'zu viel', songs: [song] })).error, 'many-lists');
  equal((await admin('DELETE', `lists/${id}`)).status, 204);
  equal((await browser()('GET', `lists/${id}`)).error, 'missing');

  // From the app: left without signing in, read only by somebody who is.
  const draft = (await browser(null)('POST', 'drafts', { title: 'Aus der App', songs: [song] })).body.id;
  equal((await browser()('GET', `drafts/${draft}`)).error, 'signed-out');
  equal((await partner('GET', `drafts/${draft}`)).body.title, 'Aus der App');
  sqlite.exec('UPDATE draft SET until = 1');
  equal((await partner('GET', `drafts/${draft}`)).error, 'missing');

  // Only for the owner: blocking, pinning, invitations and the history.
  const waiting = await invite({ role: 'partner' });
  const open = (await admin('GET', 'invites')).body.invites.find((entry) => entry.id === hash(waiting));
  equal([open.role, open.maker, open.name], ['partner', 'Chef', null]);
  equal((await admin('DELETE', `invites/${open.id}`)).status, 204);
  equal((await admin('DELETE', `invites/${open.id}`)).error, 'missing');
  equal((await browser()('POST', 'invite/read', { invite: waiting })).error, 'invite');
  const { id: oldest, title: oldestTitle } = (await browser()('GET', 'lists')).body.lists.at(-1);
  equal((await admin('PUT', `lists/${oldest}/pinned`, { pinned: true })).status, 204);
  equal((await browser()('GET', 'lists')).body.lists[0].id, oldest);
  equal((await admin('PUT', `lists/${oldest}/pinned`, { pinned: 'ja' })).error, 'request');
  equal((await admin('PUT', `accounts/${boss.id}/blocked`, { blocked: true })).error, 'forbidden');
  equal((await admin('PUT', `accounts/${zoe.id}/blocked`, { blocked: true })).status, 204);
  equal((await partner('GET', 'me')).body.user, null);
  equal((await partner('POST', 'password/sign-in', { name: 'Zoë', key: key('c') })).error, 'blocked');
  equal((await browser()('GET', 'lists')).body.lists, []);
  equal((await browser()('GET', `lists/${oldest}`)).error, 'missing');
  equal((await browser()('GET', `lists/${oldest}/file`)).error, 'missing');
  equal((await admin('PUT', `accounts/${zoe.id}/blocked`, { blocked: false })).status, 204);
  equal((await partner('POST', 'password/sign-in', { name: 'Zoë', key: key('c') })).status, 204);
  equal((await browser()('GET', 'lists')).body.lists.length, 49);
  const { log } = (await admin('GET', 'log')).body;
  equal(log.slice(0, 4).map((entry) => [entry.who, entry.what, entry.about]), [['Chef', 'unblocked', 'Zoë'], ['Chef', 'blocked', 'Zoë'], ['Chef', 'pinned', oldestTitle], ['Chef', 'revoked', 'partner']]);
  equal(JSON.stringify(log).includes(waiting), false);
  const owners = [['GET', 'invites'], ['DELETE', `invites/${open.id}`], ['GET', 'log'], ['PUT', `lists/${oldest}/pinned`, { pinned: false }], ['PUT', `accounts/${zoe.id}/blocked`, { blocked: true }]];
  for (const [method, path, data] of owners) {
    equal((await partner(method, path, data)).error, 'forbidden', `partner: ${method} ${path}`);
    equal((await browser()(method, path, data)).error, 'signed-out', `${method} ${path}`);
  }

  // The owner stays, whoever tries. Admins look after partners, but not after each other.
  equal((await admin('PUT', `accounts/${boss.id}`, { role: 'partner' })).error, 'forbidden');
  equal((await admin('DELETE', `accounts/${boss.id}`)).error, 'owner');
  equal((await admin('PUT', `accounts/${other.id}`, { role: 'owner' })).error, 'request');
  const old = await invite({ user: other.id });
  equal((await admin('PUT', `accounts/${other.id}`, { role: 'admin' })).status, 204);
  equal((await admin('GET', 'accounts')).body.accounts.map((account) => [account.name, account.role, account.lists]), [['Chef', 'owner', 0], ['Zoë', 'partner', 49], ['Gerät 7', 'partner', 0], ['Gerät 257', 'partner', 0], ['Chef 2', 'admin', 0]]);
  equal((await browser()('POST', 'invite/read', { invite: old })).error, 'invite');
  equal((await chat('GET', 'accounts')).status, 200);
  equal((await chat('POST', 'invites', { role: 'partner' })).status, 200);
  equal((await chat('POST', 'invites', { user: zoe.id })).status, 200);
  for (const [method, path, data] of [...owners, ['POST', 'invites', { role: 'admin' }], ['POST', 'invites', { user: boss.id }], ['PUT', `accounts/${zoe.id}`, { role: 'admin' }], ['PUT', `accounts/${boss.id}`, { role: 'partner' }], ['DELETE', `accounts/${boss.id}`]]) {
    equal((await chat(method, path, data)).error, 'forbidden', `admin: ${method} ${path}`);
  }
  equal((await chat('DELETE', `accounts/${zoe.id}`)).status, 204);
  equal((await partner('GET', 'me')).body.user, null, 'signed out with the account');
  equal((await browser()('GET', 'lists')).body.lists, []);
  equal((await chat('DELETE', `accounts/${other.id}`)).status, 204);
  equal((await browser()('GET', 'gibtesnicht/a/b/c')).error, 'missing');
  equal((await browser()('GET', 'constructor')).error, 'missing');
  console.log(`${checks} checks passed`);
}

if (process.argv[2] === 'test') await test();
else serve();
