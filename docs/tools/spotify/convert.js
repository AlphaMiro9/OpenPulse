// Reads the playlists in the data Spotify sends its users (Playlist1.json, YourLibrary.json) and in
// CSV tables of a playlist, alone or together in a zip. Gives the app a LinkImportData, see ImportData.kt.
import { t } from '../../site.js';
import { unzip } from '../unzip.js';

const MAX_SONGS = 10000; // What the app reads in one file.

const songOf = (uri, title, artists, album, seconds = 0) => (title ? {
  key: /^spotify:track:/.test(uri || '') ? uri : `name:${title}\n${artists.join()}`.toLowerCase(),
  title,
  artistName: artists,
  albumName: album || null,
  durationSeconds: seconds,
} : null);

function fromJson(content) {
  let data;
  try {
    data = JSON.parse(content);
  } catch {
    throw new Error('file');
  }
  const lists = (Array.isArray(data.playlists) ? data.playlists : []).map((list) => ({
    name: list.name || 'Playlist',
    songs: (list.items || []).map(({ track }) => track && songOf(track.trackUri, track.trackName, [track.artistName].filter(Boolean), track.albumName)),
  }));
  if (Array.isArray(data.tracks)) {
    lists.push({ name: t('Lieblingssongs', 'Liked songs'), songs: data.tracks.map((track) => songOf(track.uri, track.track, [track.artist].filter(Boolean), track.album)) });
  }
  return lists;
}

/** The rows of a CSV file. A quoted field may hold commas, line breaks and doubled quotes. */
function table(content) {
  const rows = [[]];
  for (const [, quoted, plain, stop] of content.replace(/^\uFEFF/, '').matchAll(/(?:"((?:[^"]|"")*)"|([^,\r\n]*))(,|\r?\n|$)/g)) {
    rows.at(-1).push(quoted === undefined ? plain : quoted.replaceAll('""', '"'));
    if (stop === '') break;
    if (stop !== ',') rows.push([]);
  }
  return rows;
}

function fromCsv(content, name) {
  const [head = [], ...rows] = table(content);
  const column = (pattern) => head.findIndex((title) => pattern.test(title.trim()));
  const [uri, title, artist, album, length] = [/^(track|spotify) uri$/i, /^track name$/i, /^artist name(\(s\)|s)?$/i, /^album name$/i, /duration.*ms/i].map(column);
  if (title < 0 || artist < 0) return [];
  return [{
    name: name.replace(/^.*\//, '').replace(/\.csv$/i, '').replaceAll('_', ' '),
    songs: rows.map((row) => songOf(row[uri], row[title], (row[artist] || '').split(/[,;]\s*/).filter(Boolean), row[album], Math.round(Number(row[length]) / 1000) || 0)),
  }];
}

/** Every playlist with songs in the file, in its own order. */
export async function read(name, bytes) {
  const zipped = bytes[0] === 0x50 && bytes[1] === 0x4b;
  const files = zipped ? [...unzip(bytes)] : [[name, async () => bytes]];
  const lists = [];
  let known = false;
  for (const [path, content] of files) {
    const csv = /\.csv$/i.test(path);
    // The zip also holds things that are none of our business, such as payments and searches.
    if (zipped && !csv && !/(^|\/)(Playlist\d*|YourLibrary)\.json$/i.test(path)) continue;
    known = true;
    const text = new TextDecoder().decode(await content());
    lists.push(...(csv ? fromCsv(text, path) : fromJson(text)));
  }
  if (!known) throw new Error('library');
  return lists.map((list) => ({ ...list, songs: list.songs.filter(Boolean) })).filter((list) => list.songs.length);
}

/** The file OpenPulse imports, and how many entries did not fit in it. */
export function convert(lists) {
  const songs = new Map();
  let leftOut = 0;
  const playlists = lists.map((list) => {
    const keys = [];
    for (const song of list.songs) {
      if (!songs.has(song.key)) {
        if (songs.size === MAX_SONGS) {
          leftOut++;
          continue;
        }
        songs.set(song.key, song);
      }
      keys.push(song.key);
    }
    return { title: list.name, keys };
  });
  return { data: { songs: [...songs.values()], playlists: playlists.filter((list) => list.keys.length) }, leftOut };
}
