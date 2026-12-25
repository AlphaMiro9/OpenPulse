// Reads the songs of a public Spotify or Apple Music link for the tools page: a browser may not read
// those itself. Nothing about it is kept.
import { Problem } from './tools.js';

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

export async function songsOfLink(link) {
  for (const [pattern, songs] of SOURCES) {
    const parts = link.match(pattern);
    if (!parts) continue;
    let file;
    try {
      file = await songs(parts);
    } catch (error) {
      console.log(error.message);
      throw new Problem('unreachable', 502);
    }
    if (!file || !file.songs.length) throw new Problem('not-found', 404);
    return Response.json(file);
  }
  throw new Problem('link');
}
