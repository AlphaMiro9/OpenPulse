// What the website (docs) asks for: accounts, published charts, songs of a link. Runs at Cloudflare
// Pages beside the pages themselves; the database is described in functions/schema.sql.
import * as accounts from '../lib/accounts.js';
import { mostPlayed } from '../lib/charts.js';
import { songsOfLink } from '../lib/links.js';
import * as lists from '../lib/lists.js';
import { Problem } from '../lib/tools.js';

const ROUTES = {
  'GET me': (request, db) => accounts.me(request, db),
  'POST sign-out': (request, db) => accounts.signOut(request, db),
  'POST invite/read': (request, db) => accounts.readInvite(request, db),
  'POST password/set': (request, db) => accounts.setPassword(request, db),
  'POST password/sign-in': (request, db) => accounts.passwordSignIn(request, db),
  'POST passkey/challenge': (request, db) => accounts.newChallenge(request, db),
  'POST passkey/add': (request, db) => accounts.addPasskey(request, db),
  'POST passkey/sign-in': (request, db) => accounts.passkeySignIn(request, db),
  'GET discord/start': (request) => accounts.discordStart(request),
  'GET discord/callback': (request, db) => accounts.discordCallback(request, db),
  'GET accounts': (request, db) => accounts.accounts(request, db),
  'POST invites': (request, db) => accounts.invite(request, db),
  'GET invites': (request, db) => accounts.invites(request, db),
  'DELETE invites/:id': accounts.revoke,
  'GET log': (request, db) => accounts.log(request, db),
  'PUT accounts/:id': accounts.setRole,
  'PUT accounts/:id/blocked': accounts.block,
  'DELETE accounts/:id': accounts.removeAccount,
  'GET lists': (request, db) => lists.all(request, db),
  'GET lists/mine': (request, db) => lists.mine(request, db),
  'GET lists/:id': lists.one,
  'GET lists/:id/file': lists.file,
  'GET lists/:id/cover': (request, db, id) => lists.cover(db, id),
  'POST lists': (request, db) => lists.publish(request, db),
  'PUT lists/:id': lists.change,
  'PUT lists/:id/pinned': lists.pin,
  'DELETE lists/:id': lists.remove,
  'POST drafts': (request, db) => lists.leaveDraft(request, db),
  'GET drafts/:id': lists.draft,
  'GET songs': (request) => songsOfLink((new URL(request.url).searchParams.get('link') || '').trim()),
  'GET charts': (request, db) => mostPlayed(new URL(request.url).searchParams.get('country') || '', db),
};
// The app leaves drafts, and an app has no Origin. Everything else that changes something must come from our pages.
const FROM_ANYWHERE = 'POST drafts';

function route(method, [first = '', second, third]) {
  const fixed = ROUTES[`${method} ${[first, second, third].filter(Boolean).join('/')}`];
  if (fixed) return [fixed];
  return [second && /^[\w-]{1,64}$/.test(second) && ROUTES[`${method} ${first}/:id${third ? `/${third}` : ''}`], second];
}

export async function onRequest({ request, env, params }) {
  const { method } = request;
  const path = params.path || [];
  let answer;
  try {
    const [handler, id] = path.length > 3 ? [] : route(method, path);
    if (!handler) throw new Problem('missing', 404);
    if (method !== 'GET' && handler !== ROUTES[FROM_ANYWHERE] && request.headers.get('Origin') !== new URL(request.url).origin) throw new Problem('forbidden', 403);
    answer = await handler(request, env.DB, id);
  } catch (error) {
    if (!(error instanceof Problem)) console.error(error);
    answer = Response.json({ error: error instanceof Problem ? error.message : 'broken' }, { status: error instanceof Problem ? error.status : 500 });
  }
  if (!answer.headers.has('Cache-Control')) answer.headers.set('Cache-Control', 'no-store');
  answer.headers.set('X-Content-Type-Options', 'nosniff');
  return answer;
}
