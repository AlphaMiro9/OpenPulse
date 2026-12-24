// Answers the slash commands of the OpenPulse Discord server. Runs as a Cloudflare Worker, because
// Discord wants an answer within three seconds and the bot in GitHub Actions only runs now and then.
// It needs no secrets: the public key below only proves that a request comes from Discord.

const PUBLIC_KEY = 'cc430e45f11055a068850a6f2d742fbe43e14c7cc48ae4daa5def64412787ad0';
const WRAPPED_CHANNEL = '';

const PING = 1, COMMAND = 2;
const ONLY_FOR_YOU = 1 << 6;

const wrapped = () => ({
  embeds: [{
    title: '🎉 Dein OpenPulse Wrapped',
    description: [
      'Dein Rückblick liegt nur auf deinem Gerät. So kommt er hierher:',
      '',
      '**1.** In OpenPulse **Einstellungen → Wrapped** öffnen',
      '**2.** Auf der letzten Karte **Teilen** drücken',
      `**3.** Das Bild in ${WRAPPED_CHANNEL ? `<#${WRAPPED_CHANNEL}>` : '#wrapped'} posten`,
    ].join('\n'),
    color: 0x7c5cff,
  }],
  flags: ONLY_FOR_YOU,
});

const COMMANDS = { wrapped };

const bytes = (hex) => new Uint8Array((hex.match(/../g) || []).map((b) => parseInt(b, 16)));

async function fromDiscord(request, body) {
  const signature = request.headers.get('X-Signature-Ed25519') || '';
  const time = request.headers.get('X-Signature-Timestamp') || '';
  if (!/^[0-9a-f]{128}$/i.test(signature)) return false;
  const key = await crypto.subtle.importKey('raw', bytes(PUBLIC_KEY), { name: 'Ed25519' }, false, ['verify']);
  return crypto.subtle.verify({ name: 'Ed25519' }, key, bytes(signature), new TextEncoder().encode(time + body));
}

export default {
  async fetch(request) {
    if (request.method !== 'POST') return new Response('OpenPulse');
    const body = await request.text();
    if (!(await fromDiscord(request, body))) return new Response('invalid signature', { status: 401 });
    const event = JSON.parse(body);
    if (event.type === PING) return Response.json({ type: 1 });
    const answer = event.type === COMMAND && COMMANDS[event.data.name];
    if (!answer) return new Response('unknown command', { status: 400 });
    return Response.json({ type: 4, data: answer() });
  },
};
