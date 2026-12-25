// Reads a backup of the InnerTune family (InnerTune, OuterTune, Metrolist, ArchiveTune): a zip with
// a SQLite database in it. The tables below are the ones all four share, whatever their version.
import { t } from '../../site.js';

const MAX_SONGS = 10000; // What the app reads in one file, see ImportData.kt.
const MAX_PLAYLISTS = 500;
const LIKED = ':liked';
const VIDEO_ID = "length(s.id) = 11 AND s.id NOT GLOB '*[^A-Za-z0-9_-]*'"; // Files on the phone have other ids.
const SQLITE = 'SQLite format 3\0';

const isDatabase = (bytes) => bytes.length > 100 && [...SQLITE].every((letter, i) => bytes[i] === letter.charCodeAt(0));

/** The files in a zip, by name, unpacked only when asked for. */
function unzip(bytes) {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.length);
  let end = bytes.length - 22;
  while (end >= 0 && view.getUint32(end, true) !== 0x06054b50) end--;
  if (end < 0) throw new Error('file');
  const files = new Map();
  let at = view.getUint32(end + 16, true);
  for (let left = view.getUint16(end + 10, true); left > 0 && view.getUint32(at, true) === 0x02014b50; left--) {
    const method = view.getUint16(at + 10, true);
    const size = view.getUint32(at + 20, true);
    const nameLength = view.getUint16(at + 28, true);
    const start = view.getUint32(at + 42, true);
    const name = new TextDecoder().decode(bytes.subarray(at + 46, at + 46 + nameLength));
    files.set(name, async () => {
      const from = start + 30 + view.getUint16(start + 26, true) + view.getUint16(start + 28, true);
      const packed = bytes.subarray(from, from + size);
      if (method === 0) return packed.slice();
      if (method !== 8) throw new Error('file');
      return new Uint8Array(await new Response(new Blob([packed]).stream().pipeThrough(new DecompressionStream('deflate-raw'))).arrayBuffer());
    });
    at += 46 + nameLength + view.getUint16(at + 30, true) + view.getUint16(at + 32, true);
  }
  return files;
}

/** The database with the changes still waiting in its -wal file, which ArchiveTune packs beside it. */
function withLog(database, log) {
  const view = new DataView(log.buffer, log.byteOffset, log.length);
  if (log.length < 32 || (view.getUint32(0) & 0xfffffffe) !== 0x377f0682) return database;
  const page = view.getUint32(8);
  const pages = new Map();
  let waiting = [];
  let count = 0;
  for (let at = 32; at + 24 + page <= log.length; at += 24 + page) {
    if (view.getUint32(at + 8) !== view.getUint32(16) || view.getUint32(at + 12) !== view.getUint32(20)) break;
    waiting.push([view.getUint32(at), log.subarray(at + 24, at + 24 + page)]);
    const size = view.getUint32(at + 4);
    if (!size) continue; // Only a frame with a size ends a transaction.
    count = size;
    for (const [number, content] of waiting) pages.set(number, content);
    waiting = [];
  }
  if (!count) return database;
  const whole = new Uint8Array(count * page);
  whole.set(database.subarray(0, whole.length));
  for (const [number, content] of pages) if (number <= count) whole.set(content, (number - 1) * page);
  return whole;
}

let sql = null;

export async function open(bytes) {
  let database = null;
  if (isDatabase(bytes)) {
    database = bytes;
  } else {
    if (bytes[0] !== 0x50 || bytes[1] !== 0x4b) throw new Error('file');
    const files = unzip(bytes);
    for (const [name, read] of files) {
      if (!/(^|\/)[^/]+\.db$/i.test(name)) continue;
      const content = await read();
      if (!isDatabase(content)) continue;
      const log = files.get(`${name}-wal`);
      database = log ? withLog(content, await log()) : content;
      break;
    }
    if (!database) throw new Error('library');
  }
  // A database written with a log says so in its header, and then cannot be opened from memory.
  database[18] = database[19] = 1;
  sql = sql || globalThis.initSqlJs({ locateFile: (file) => new URL(`../sqljs/${file}`, import.meta.url).href });
  const opened = new (await sql).Database(database);
  const tables = new Set(rows(opened, "SELECT name FROM sqlite_master WHERE type = 'table'").map((row) => row.name));
  if (!['song', 'artist', 'playlist', 'song_artist_map', 'playlist_song_map'].every((table) => tables.has(table))) {
    opened.close();
    throw new Error('library');
  }
  return opened;
}

function rows(database, query, values = []) {
  const statement = database.prepare(query);
  const found = [];
  try {
    statement.bind(values);
    while (statement.step()) found.push(statement.getAsObject());
  } finally {
    statement.free();
  }
  return found;
}

const columns = (database, table) => new Set(rows(database, `PRAGMA table_info(${table})`).map((row) => row.name));

export function playlistsOf(database) {
  const lists = rows(database, `SELECT p.id AS id, p.name AS name, count(*) AS count FROM playlist p
    JOIN playlist_song_map m ON m.playlistId = p.id JOIN song s ON s.id = m.songId
    WHERE ${VIDEO_ID} GROUP BY p.id ORDER BY p.rowid`);
  const liked = rows(database, `SELECT count(*) AS count FROM song s WHERE s.liked = 1 AND ${VIDEO_ID}`)[0].count;
  if (liked) lists.unshift({ id: LIKED, name: t('Lieblingssongs', 'Liked songs'), count: liked });
  return lists;
}

/** The file OpenPulse imports, and how many entries did not fit in it. */
export function convert(database, ids) {
  const has = columns(database, 'song');
  const pick = (column, otherwise) => (has.has(column) ? `s.${column}` : otherwise);
  const fields = `s.id AS id, s.title AS title, s.duration AS duration, s.thumbnailUrl AS thumbnail, s.albumId AS albumId,
    s.albumName AS albumName, ${pick('explicit', '0')} AS explicit`;
  const names = new Map(playlistsOf(database).map((list) => [list.id, list.name]));
  const songs = new Map();
  const playlists = [];
  let leftOut = 0;
  for (const id of ids) {
    const entries = id === LIKED
      ? rows(database, `SELECT ${fields} FROM song s WHERE s.liked = 1 AND ${VIDEO_ID} ORDER BY ${pick('likedDate', 's.rowid')} DESC, s.rowid`)
      : rows(database, `SELECT ${fields} FROM playlist_song_map m JOIN song s ON s.id = m.songId WHERE m.playlistId = ? AND ${VIDEO_ID} ORDER BY m.position, m.id`, [id]);
    if (playlists.length === MAX_PLAYLISTS) {
      leftOut += entries.length;
      continue;
    }
    const videoIds = [];
    for (const entry of entries) {
      if (!songs.has(entry.id)) {
        if (songs.size === MAX_SONGS) {
          leftOut++;
          continue;
        }
        songs.set(entry.id, songOf(database, entry));
      }
      videoIds.push(entry.id);
    }
    if (videoIds.length) playlists.push({ title: names.get(id), thumbnail: null, videoIds });
  }
  return { data: { songs: [...songs.values()], playlists }, leftOut };
}

function songOf(database, entry) {
  const artists = rows(database, `SELECT a.id AS id, a.name AS name FROM song_artist_map m JOIN artist a ON a.id = m.artistId
    WHERE m.songId = ? ORDER BY m.position`, [entry.id]);
  // Artists YouTube has no page for carry a made-up id; the app needs an id for every name or none.
  const known = artists.every((artist) => /^(UC|FEmusic_library_privately_owned_artist)/.test(artist.id));
  const seconds = Math.max(0, entry.duration || 0);
  return {
    videoId: entry.id,
    title: entry.title,
    artistName: artists.map((artist) => artist.name),
    artistId: known ? artists.map((artist) => artist.id) : null,
    albumId: /^MPRE/.test(entry.albumId || '') ? entry.albumId : null,
    albumName: entry.albumName,
    duration: seconds ? `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}` : '',
    durationSeconds: seconds,
    isExplicit: !!entry.explicit,
    thumbnails: entry.thumbnail,
  };
}
