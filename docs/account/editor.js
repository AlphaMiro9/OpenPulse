// Puts charts together: from the app, a link, a file or song by song.
import { api, element, explain, t } from '../site.js';

const $ = (id) => document.getElementById(id);
const MAX_SONGS = 500;
const SIDE = 640;
let id = null;
let cover = null;
let songs = [];
let done = () => {};

function say(message, bad = false) {
  $('editstatus').textContent = message;
  $('editstatus').classList.toggle('bad', bad);
}

function move(from, to) {
  songs.splice(to, 0, ...songs.splice(from, 1));
  draw();
  // The button that was pressed is a new one now; keep the keyboard where it was.
  const buttons = $('songs').children[to].querySelectorAll('button');
  const button = buttons[to < from ? 0 : 1];
  (button.disabled ? buttons[to < from ? 1 : 0] : button).focus();
}

const isOwn = () => !!cover && (cover.startsWith('data:') || cover.startsWith(`${location.origin}/api/`));

/** The picture people will see: without one of its own, a list shows the picture of a song. */
function drawCover() {
  $('cover').src = cover || (songs.find((song) => song.picture) || {}).picture || '../icon.png';
  $('nopicture').hidden = !isOwn();
}

/** The middle of a picture as a small square JPEG. Drawing it anew also leaves out where and with what it was taken. */
async function square(file) {
  const picture = await createImageBitmap(file);
  const side = Math.min(picture.width, picture.height);
  const canvas = element('canvas', { width: SIDE, height: SIDE });
  const context = canvas.getContext('2d');
  context.imageSmoothingQuality = 'high';
  context.fillStyle = '#12121c';
  context.fillRect(0, 0, SIDE, SIDE);
  context.drawImage(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side, 0, 0, SIDE, SIDE);
  picture.close();
  return canvas.toDataURL('image/jpeg', 0.85);
}

function draw() {
  drawCover();
  const button = (label, sign, action, disabled = false) => element('button', { type: 'button', class: 'small', 'aria-label': label, title: label, onclick: action, disabled }, sign);
  $('songs').replaceChildren(...songs.map((song, i) => element('li', {},
    element('span', { class: 'name' }, song.title, element('span', { class: 'soft' }, song.artist ? ` · ${song.artist}` : '')),
    button(t('Nach oben', 'Move up'), '↑', () => move(i, i - 1), i === 0),
    button(t('Nach unten', 'Move down'), '↓', () => move(i, i + 1), i === songs.length - 1),
    button(t('Entfernen', 'Remove'), '✕', () => { songs.splice(i, 1); draw(); }))));
}

function add(found) {
  const room = MAX_SONGS - songs.length;
  songs.push(...found.slice(0, room));
  draw();
  if (found.length > room) say(explain('many-songs'), true);
  else say(t(`${found.length === 1 ? 'Ein Song' : `${found.length} Songs`} hinzugefügt.`, `Added ${found.length === 1 ? 'one song' : `${found.length} songs`}.`));
}

/** The songs of a file for the app, in the order of its playlists. */
function fromFile({ songs: entries, playlists }) {
  const known = new Map(entries.map((song) => [song.videoId || song.key, song]));
  const order = (playlists || []).flatMap((list) => list.videoIds || list.keys || []);
  return (order.length ? order : [...known.keys()]).map((key) => known.get(key)).filter(Boolean).map((song) => ({
    title: song.title, artist: (song.artistName || []).join(', '), videoId: song.videoId, seconds: song.durationSeconds, picture: song.thumbnails,
  }));
}

function take(data) {
  const list = (data.playlists || [])[0];
  if (list && !$('title').value) $('title').value = list.title || '';
  if (list && !cover) cover = list.thumbnail;
  const found = fromFile(data);
  if (!found.length) throw new Error(explain('no-songs'));
  add(found);
}

export function edit(list, whenDone) {
  id = list.id || null;
  cover = list.cover || null;
  songs = [...(list.songs || [])];
  done = whenDone;
  $('editing').textContent = id ? t('Charts bearbeiten', 'Edit charts') : t('Neue Charts', 'New charts');
  $('publish').textContent = id ? t('Speichern', 'Save') : t('Veröffentlichen', 'Publish');
  $('title').value = list.title || '';
  $('about').value = list.about || '';
  $('add').value = '';
  say('');
  draw();
  $('editor').hidden = false;
  $('own').hidden = true;
  $('editor').scrollIntoView({ block: 'start' });
  $('title').focus();
}

function close() {
  $('editor').hidden = true;
  $('own').hidden = false;
}

async function addTyped() {
  const typed = $('add').value.trim();
  if (!typed) return;
  const link = typed.match(/https:\/\/\S+/);
  if (link) {
    say(t('Songs werden gelesen …', 'Reading songs …'));
    $('adding').disabled = true;
    try {
      take(await api('GET', `songs?link=${encodeURIComponent(link[0])}`));
      $('add').value = '';
    } catch (error) {
      say(error.message, true);
    } finally {
      $('adding').disabled = false;
    }
    return;
  }
  const [artist, ...title] = typed.split(/\s+[-–]\s+/);
  if (!title.length) return say(t('Schreib den Song so: Künstler - Titel', 'Write the song like this: Artist - Title'), true);
  add([{ artist, title: title.join(' - ') }]);
  $('add').value = '';
  $('add').focus();
}

$('adding').addEventListener('click', addTyped);
$('add').addEventListener('keydown', (event) => { if (event.key === 'Enter') addTyped(); });
$('import').addEventListener('change', async () => {
  const file = $('import').files[0];
  $('import').value = '';
  if (!file) return;
  try {
    take(JSON.parse(await file.text()));
  } catch (error) {
    console.error(error);
    say(t('Das ist keine Datei von unseren Tools, oder sie enthält keine Songs.', 'This is not a file from our tools, or there are no songs in it.'), true);
  }
});
$('picture').addEventListener('change', async () => {
  const file = $('picture').files[0];
  $('picture').value = '';
  if (!file) return;
  try {
    cover = await square(file);
    drawCover();
    say('');
  } catch (error) {
    console.error(error);
    say(explain('picture'), true);
  }
});
$('nopicture').addEventListener('click', () => {
  cover = null;
  drawCover();
  $('picture').focus();
});
$('cancel').addEventListener('click', close);
$('publish').addEventListener('click', async () => {
  $('publish').disabled = true;
  try {
    const list = { title: $('title').value, about: $('about').value, cover, songs };
    const saved = await (id ? api('PUT', `lists/${id}`, list) : api('POST', 'lists', list));
    close();
    done(saved.id);
  } catch (error) {
    say(error.message, true);
  } finally {
    $('publish').disabled = false;
  }
});
