// Answers the slash commands of the OpenPulse bot. Runs as a Cloudflare Worker, because
// discord-bot.mjs only wakes up every few minutes and Discord wants an answer within three seconds.
//
// /wrapped posts the picture its author sent here from the app. The app sends it only when asked to,
// with the Discord login it already has: that names the account, so nobody can post for another one.
// The picture waits in the KV namespace WRAPPED and is gone after KEEP_SECONDS.

const PUBLIC_KEY = 'cc430e45f11055a068850a6f2d742fbe43e14c7cc48ae4daa5def64412787ad0';
const APPLICATION = '1580624264023908404';
const PING = 1, COMMAND = 2;
const ONLY_FOR_YOU = 1 << 6;
const KEEP_SECONDS = 30 * 24 * 60 * 60;
const MAX_BYTES = 8 * 1024 * 1024;
const COLOR = 0x7c5cff;

const howTo = () => Response.json({
  type: 4,
  data: {
    embeds: [{
      title: '🎉 Dein OpenPulse Wrapped',
      description: [
        'Ich habe noch kein Bild von dir. So bekomme ich es:',
        '',
        '**1.** In OpenPulse mit Discord anmelden (**Einstellungen → Discord**)',
        '**2.** **Einstellungen → Wrapped** öffnen und auf der letzten Karte das **Discord-Zeichen** drücken',
        '**3.** Hier noch einmal `/wrapped` eingeben',
      ].join('\n'),
      color: COLOR,
    }],
    flags: ONLY_FOR_YOU,
  },
});

async function wrapped(event, env) {
  const user = (event.member && event.member.user) || event.user;
  const picture = user && await env.WRAPPED.get(user.id, 'arrayBuffer');
  if (!picture) return howTo();
  const form = new FormData();
  form.append('payload_json', JSON.stringify({
    type: 4,
    data: {
      embeds: [{ title: '🎉 OpenPulse Wrapped', description: `Der Jahresrückblick von <@${user.id}>`, color: COLOR, image: { url: 'attachment://wrapped.png' } }],
      attachments: [{ id: 0, filename: 'wrapped.png' }],
      allowed_mentions: { parse: [] },
    },
  }));
  form.append('files[0]', new Blob([picture], { type: 'image/png' }), 'wrapped.png');
  return new Response(form);
}

const COMMANDS = { wrapped };

const bytes = (hex) => new Uint8Array((hex.match(/../g) || []).map((b) => parseInt(b, 16)));

async function fromDiscord(request, body) {
  const signature = request.headers.get('X-Signature-Ed25519') || '';
  const time = request.headers.get('X-Signature-Timestamp') || '';
  if (!/^[0-9a-f]{128}$/i.test(signature)) return false;
  const key = await crypto.subtle.importKey('raw', bytes(PUBLIC_KEY), { name: 'Ed25519' }, false, ['verify']);
  return crypto.subtle.verify({ name: 'Ed25519' }, key, bytes(signature), new TextEncoder().encode(time + body));
}

/** The account behind the app's Discord login, or null. A login made for another app does not count. */
async function account(request) {
  const login = request.headers.get('Authorization') || '';
  if (!login.startsWith('Bearer ')) return null;
  const answer = await fetch('https://discord.com/api/v10/oauth2/@me', { headers: { Authorization: login } });
  if (!answer.ok) return null;
  const { application, user } = await answer.json();
  return application && application.id === APPLICATION && user ? user.id : null;
}

async function keepPicture(request, env) {
  if (Number(request.headers.get('Content-Length') || 0) > MAX_BYTES) return new Response('too large', { status: 413 });
  const id = await account(request);
  if (!id) return new Response('not logged in', { status: 401 });
  const picture = await request.arrayBuffer();
  if (picture.byteLength > MAX_BYTES) return new Response('too large', { status: 413 });
  const png = [0x89, 0x50, 0x4e, 0x47].every((b, i) => new Uint8Array(picture)[i] === b);
  if (!png) return new Response('not a png', { status: 415 });
  await env.WRAPPED.put(id, picture, { expirationTtl: KEEP_SECONDS });
  return new Response(null, { status: 204 });
}

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url);
    if (request.method === 'PUT' && pathname === '/wrapped') return keepPicture(request, env);
    if (request.method !== 'POST') return new Response('OpenPulse');
    const body = await request.text();
    if (!(await fromDiscord(request, body))) return new Response('invalid signature', { status: 401 });
    const event = JSON.parse(body);
    if (event.type === PING) return Response.json({ type: 1 });
    const answer = event.type === COMMAND && COMMANDS[event.data.name];
    if (!answer) return new Response('unknown command', { status: 400 });
    return answer(event, env);
  },
};
