// Answers the slash commands of the OpenPulse bot. Runs as a Cloudflare Worker, because
// discord-bot.mjs only wakes up every few minutes and Discord wants an answer within three seconds.
//
// /wrapped posts the picture its author sent here from the app. The app sends it only when asked to,
// with the Discord login it already has: that names the account, so nobody can post for another one.
// The picture waits in the KV namespace WRAPPED and is gone after KEEP_SECONDS.
//
// It also reads the songs of a public Spotify or Apple Music link for the tools page
// (docs/tools) and the most played songs of a country for the charts page (docs/charts): a browser
// may not read those itself. Nothing about it is kept.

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

const PAGES = 'https://alphamiro9.github.io';
const SPOTIFY_SHOWS = 100;

const inPage = (html, id) => {
  const found = html.match(new RegExp(`<script[^>]*id="${id}"[^>]*>([\\s\\S]*?)</script>`));
  return found && JSON.parse(found[1]);
};
const seconds = (ms) => Math.round((ms || 0) / 1000);
const text = (value) => String(value || '').replace(/\u00a0/g, ' ').trim();

/** The file the app imports from a link: see LinkImportData in ImportData.kt. */
function linkFile(title, thumbnail, tracks, total) {
  const songs = [...new Map(tracks.map((track) => [track.key, track])).values()];
  return { songs, playlists: [{ title: text(title), thumbnail, keys: tracks.map((track) => track.key) }], total };
}

/** The player Spotify offers for other websites. It names the first SPOTIFY_SHOWS songs. */
async function fromSpotify([, kind, id]) {
  const page = await read(`https://open.spotify.com/embed/${kind}/${id}`);
  const data = inPage(page, '__NEXT_DATA__');
  const list = data && data.props.pageProps.state && data.props.pageProps.state.data.entity;
  if (!list) return null;
  const pictures = ((list.visualIdentity && list.visualIdentity.image) || []).slice().sort((a, b) => b.maxWidth - a.maxWidth);
  const cover = pictures.length ? pictures[0].url : null;
  const tracks = (list.trackList || []).filter((track) => track.uri.startsWith('spotify:track:')).map((track) => ({
    key: track.uri,
    title: text(track.title),
    artistName: text(track.subtitle).split(/,\s+/).filter(Boolean),
    albumName: kind === 'album' ? text(list.name) : null,
    durationSeconds: seconds(track.duration),
    isExplicit: !!track.isExplicit,
    thumbnails: kind === 'album' ? cover : null,
  }));
  // Spotify does not say how many there are, so a full list may have more.
  return linkFile(list.name, cover, tracks, (list.trackList || []).length >= SPOTIFY_SHOWS ? null : tracks.length);
}

async function fromApple([, country, kind, id]) {
  const page = await read(`https://music.apple.com/${country}/${kind}/${id}`);
  const data = inPage(page, 'serialized-server-data');
  const sections = data && ((Array.isArray(data) ? data : data.data)[0].data.sections || []);
  const head = sections && (sections.find((section) => section.itemKind === 'containerDetailHeaderLockup') || { items: [] }).items[0];
  if (!head) return null;
  const picture = (of) => of && of.dictionary ? of.dictionary.url.replace('{w}x{h}', '600x600').replace('{f}', 'jpg') : null;
  const cover = picture(head.artwork);
  const tracks = sections.filter((section) => section.itemKind === 'trackLockup').flatMap((section) => section.items).map((track) => ({
    key: `apple:${track.contentDescriptor.identifiers.storeAdamID}`,
    title: text(track.title),
    artistName: [text(track.artistName)].filter(Boolean),
    albumName: kind === 'album' ? text(head.title) : text(track.tertiaryLinks && track.tertiaryLinks[0] && track.tertiaryLinks[0].title) || null,
    durationSeconds: seconds(track.duration),
    isExplicit: !!track.showExplicitBadge,
    thumbnails: picture(track.artwork) || cover,
  }));
  return linkFile(head.title, cover, tracks, head.trackCount || tracks.length);
}

async function read(address) {
  const answer = await fetch(address, {
    headers: { 'User-Agent': 'Mozilla/5.0 (compatible; OpenPulse-Tools)', 'Accept-Language': 'en' },
    cf: { cacheTtl: 300, cacheEverything: true },
  });
  if (answer.status === 404) return '';
  if (!answer.ok) throw new Error(`${new URL(address).host} ${answer.status}`);
  return answer.text();
}

const SOURCES = [
  [/^https:\/\/open\.spotify\.com\/(?:intl-[a-z-]+\/)?(playlist|album)\/([A-Za-z0-9]{22})(?:[/?#]|$)/, fromSpotify],
  [/^https:\/\/(?:geo\.)?music\.apple\.com\/([a-z]{2})\/(playlist|album)\/(?:[^/?#]+\/)?(pl\.[A-Za-z0-9.-]+|\d+)(?:[/?#]|$)/, fromApple],
];

async function songsOfLink(link) {
  const answer = (body, status = 200) => Response.json(body, { status, headers: { 'Access-Control-Allow-Origin': PAGES } });
  for (const [pattern, songs] of SOURCES) {
    const parts = link.match(pattern);
    if (!parts) continue;
    try {
      const file = await songs(parts);
      return file && file.songs.length ? answer(file) : answer({ error: 'not-found' }, 404);
    } catch (e) {
      console.log(e.message);
      return answer({ error: 'unreachable' }, 502);
    }
  }
  return answer({ error: 'link' }, 400);
}

const COUNTRIES = 'ch de at us gb fr it es br mx jp kr tr pl nl se in id vn'.split(' ');
const CHART_AGE = 12 * 60 * 60 * 1000;

/**
 * The most played songs of a country on Apple Music. Apple turns away many requests at once, so a
 * list is kept and asked for again only when it is old; until Apple answers, the old one is shown.
 */
async function mostPlayed(country, env) {
  if (!COUNTRIES.includes(country)) return new Response('country', { status: 400 });
  const key = `charts:${country}`;
  const kept = await env.WRAPPED.get(key, 'json');
  let list = kept;
  if (!kept || Date.now() - kept.at > CHART_AGE) {
    const answer = await fetch(`https://rss.marketingtools.apple.com/api/v2/${country}/music/most-played/50/songs.json`);
    if (answer.ok) {
      const songs = (await answer.json()).feed.results.map((song) => ({ title: song.name, artist: song.artistName, picture: song.artworkUrl100 }));
      list = { at: Date.now(), songs };
      if (songs.length) await env.WRAPPED.put(key, JSON.stringify(list));
    }
  }
  const headers = { 'Access-Control-Allow-Origin': PAGES };
  if (!list) return Response.json({ error: 'unreachable' }, { status: 502, headers });
  return Response.json(list, { headers: { ...headers, 'Cache-Control': 'max-age=1800' } });
}

export default {
  async fetch(request, env) {
    const { pathname, searchParams } = new URL(request.url);
    if (request.method === 'PUT' && pathname === '/wrapped') return keepPicture(request, env);
    if (request.method === 'GET' && pathname === '/songs') return songsOfLink((searchParams.get('link') || '').trim());
    if (request.method === 'GET' && pathname === '/charts') return mostPlayed(searchParams.get('country') || '', env);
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
