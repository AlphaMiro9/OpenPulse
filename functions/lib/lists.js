// The charts people publish: a playlist with a name, readable by everyone.
import { hasRole, signedIn } from './accounts.js';
import { note } from './log.js';
import { body, line, MINUTE, newId, Problem, random } from './tools.js';

const MAX_SONGS = 500;
const MAX_LISTS = 50;
const MAX_DRAFTS = 200;
const PICTURES = /^https:\/\/(?:[a-z0-9-]+\.)*(?:ytimg\.com|googleusercontent\.com|ggpht\.com|mzstatic\.com|scdn\.co|spotifycdn\.com)\/[^\s"'<>]{1,500}$/i;
const picture = (value) => (typeof value === 'string' && PICTURES.test(value) ? value : null);

/** A list as the app or the page sends it, reduced to what is shown. */
function clean(data) {
  const title = line(data.title, 80);
  if (!title) throw new Problem('title');
  if (!Array.isArray(data.songs)) throw new Problem('request');
  if (data.songs.length > MAX_SONGS) throw new Problem('many-songs');
  const songs = data.songs.map((song) => ({
    title: line(song?.title, 200),
    artist: line(song?.artist, 200),
    videoId: /^[\w-]{11}$/.test(song?.videoId) ? song.videoId : null,
    seconds: Math.min(86400, Math.max(0, Math.round(Number(song?.seconds)) || 0)),
    picture: picture(song?.picture),
  })).filter((song) => song.title);
  if (!songs.length) throw new Problem('no-songs');
  return { title, about: line(data.about, 300), cover: picture(data.cover) || (songs.find((song) => song.picture) || {}).picture || null, songs };
}

export async function all(db) {
  const { results } = await db.prepare('SELECT l.id, l.title, l.about, l.cover, l.count, l.changed, l.pinned, u.name AS author FROM list l JOIN user u ON u.id = l.user WHERE u.blocked = 0 ORDER BY l.pinned DESC, l.changed DESC LIMIT 200').all();
  return Response.json({ lists: results }, { headers: { 'Cache-Control': 'max-age=60' } });
}

async function find(db, id) {
  const list = await db.prepare('SELECT l.*, u.name AS author FROM list l JOIN user u ON u.id = l.user WHERE l.id = ? AND u.blocked = 0').bind(id).first();
  if (!list) throw new Problem('missing', 404);
  return { ...list, songs: JSON.parse(list.songs) };
}

export async function one(db, id) {
  const { user, ...list } = await find(db, id);
  return Response.json(list);
}

/** The list as a file the app imports, see ImportData.kt: by video if every song has one, else by name. */
export async function file(db, id) {
  const { title, cover, songs } = await find(db, id);
  const known = songs.every((song) => song.videoId);
  const key = known ? 'videoId' : 'key';
  const entries = songs.map((song) => ({
    [key]: song.videoId || `name:${song.title}\n${song.artist}`.toLowerCase(),
    title: song.title,
    artistName: song.artist ? [song.artist] : [],
    ...(known && song.seconds ? { duration: `${Math.floor(song.seconds / 60)}:${String(song.seconds % 60).padStart(2, '0')}` } : {}),
    durationSeconds: song.seconds,
    thumbnails: song.picture,
  }));
  return Response.json({
    songs: [...new Map(entries.map((entry) => [entry[key], entry])).values()],
    playlists: [{ title, thumbnail: cover, [known ? 'videoIds' : 'keys']: entries.map((entry) => entry[key]) }],
  });
}

export async function mine(request, db) {
  const user = await signedIn(request, db);
  const { results } = await db.prepare('SELECT id, title, count, changed FROM list WHERE user = ? ORDER BY changed DESC').bind(user.id).all();
  return Response.json({ lists: results });
}

export async function publish(request, db) {
  const user = await signedIn(request, db);
  const list = clean(await body(request));
  const id = newId();
  const done = await db.prepare(`INSERT INTO list (id, user, title, about, cover, songs, count, changed)
    SELECT ?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8 WHERE (SELECT count(*) FROM list WHERE user = ?2) < ?9 RETURNING id`)
    .bind(id, user.id, list.title, list.about, list.cover, JSON.stringify(list.songs), list.songs.length, Date.now(), MAX_LISTS).first();
  if (!done) throw new Problem('many-lists', 409);
  await note(db, user.name, 'published', list.title);
  return Response.json({ id }, { status: 201 });
}

async function editable(request, db, id) {
  const user = await signedIn(request, db);
  const list = await db.prepare('SELECT user, title FROM list WHERE id = ?').bind(id).first();
  if (!list) throw new Problem('missing', 404);
  if (list.user !== user.id && !hasRole(user, 'admin')) throw new Problem('forbidden', 403);
  return { user, title: list.title };
}

export async function change(request, db, id) {
  const { user } = await editable(request, db, id);
  const list = clean(await body(request));
  await db.prepare('UPDATE list SET title = ?, about = ?, cover = ?, songs = ?, count = ?, changed = ? WHERE id = ?')
    .bind(list.title, list.about, list.cover, JSON.stringify(list.songs), list.songs.length, Date.now(), id).run();
  await note(db, user.name, 'changed', list.title);
  return Response.json({ id });
}

/** The owner puts charts first on the charts page. */
export async function pin(request, db, id) {
  const user = await signedIn(request, db, 'owner');
  const { pinned } = await body(request);
  if (typeof pinned !== 'boolean') throw new Problem('request');
  const list = await db.prepare('UPDATE list SET pinned = ? WHERE id = ? RETURNING title').bind(pinned ? 1 : 0, id).first();
  if (!list) throw new Problem('missing', 404);
  await note(db, user.name, pinned ? 'pinned' : 'unpinned', list.title);
  return new Response(null, { status: 204 });
}

export async function remove(request, db, id) {
  const { user, title } = await editable(request, db, id);
  await db.prepare('DELETE FROM list WHERE id = ?').bind(id).run();
  await note(db, user.name, 'deleted', title);
  return new Response(null, { status: 204 });
}

/**
 * A playlist on its way from the app to the page. The app is not signed in here, the browser is: so
 * the app leaves the playlist under a name nobody can guess and opens the page with it. Nothing is
 * published by this, and it is gone after an hour.
 */
export async function leaveDraft(request, db) {
  const list = clean(await body(request));
  const id = random();
  await db.prepare('DELETE FROM draft WHERE until < ?').bind(Date.now()).run();
  const done = await db.prepare('INSERT INTO draft (id, data, until) SELECT ?1, ?2, ?3 WHERE (SELECT count(*) FROM draft) < ?4 RETURNING id')
    .bind(id, JSON.stringify(list), Date.now() + 60 * MINUTE, MAX_DRAFTS).first();
  if (!done) throw new Problem('busy', 503);
  return Response.json({ id }, { status: 201 });
}

export async function draft(request, db, id) {
  await signedIn(request, db);
  const found = await db.prepare('SELECT data FROM draft WHERE id = ? AND until > ?').bind(id, Date.now()).first();
  if (!found) throw new Problem('missing', 404);
  return new Response(found.data, { headers: { 'Content-Type': 'application/json' } });
}

