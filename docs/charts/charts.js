import { api, element, save, say, t } from '../site.js';

const $ = (id) => document.getElementById(id);

const WORLD = 'world';
const COUNTRIES = ['ch', 'de', 'at', 'us', 'gb', 'fr', 'it', 'es', 'br', 'mx', 'jp', 'kr', 'tr', 'pl', 'nl', 'se', 'in', 'id', 'vn'];
const names = new Intl.DisplayNames([t('de', 'en')], { type: 'region' });
const lists = new Map();
let shown = null;

/** A country's songs, best first. */
function songsOf(country) {
  if (!lists.has(country)) {
    const list = api('GET', `charts?country=${country}`).then((answer) => answer.songs);
    // Forget a failed try, so the next tap asks again.
    list.catch(() => lists.delete(country));
    lists.set(country, list);
  }
  return lists.get(country);
}

/** Every country gives its first song 50 points, its second 49 and so on. */
async function world() {
  const all = (await Promise.allSettled(COUNTRIES.map(songsOf))).filter((list) => list.status === 'fulfilled').map((list) => list.value);
  if (all.length < COUNTRIES.length / 2) throw new Error('too few countries');
  const points = new Map();
  for (const list of all) {
    list.forEach((song, place) => {
      const key = `${song.title}\n${song.artist}`.toLowerCase();
      const entry = points.get(key) || { ...song, points: 0 };
      entry.points += 50 - place;
      points.set(key, entry);
    });
  }
  return [...points.values()].sort((a, b) => b.points - a.points).slice(0, 50);
}

function row(song, place) {
  // The app reads the link's text apart at these signs.
  const query = `${song.title} ${song.artist}`.replace(/[&#%+?=]/g, ' ').replace(/\s+/g, ' ').trim();
  const inApp = song.videoId ? `openpulse://watch?v=${song.videoId}` : `openpulse://search?q=${encodeURIComponent(query)}`;
  const onYouTube = song.videoId ? `https://music.youtube.com/watch?v=${song.videoId}` : `https://music.youtube.com/search?q=${encodeURIComponent(query)}`;
  return element('li', {},
    element('a', { class: 'song', href: inApp },
      element('span', { class: 'rank' }, String(place + 1)),
      element('img', { src: (song.picture || '../icon.png').replace('100x100', '200x200'), alt: '', loading: place < 8 ? 'eager' : 'lazy', width: 52, height: 52 }),
      element('span', { class: 'text' }, element('strong', {}, song.title), element('span', { class: 'soft' }, song.artist))),
    // One name for all, so opening one menu closes the others.
    element('details', { class: 'more', name: 'more' },
      element('summary', { 'aria-label': t(`Mehr zu ${song.title}`, `More about ${song.title}`) }, '⋮'),
      element('a', { href: onYouTube, target: '_blank', rel: 'noopener noreferrer' }, 'YouTube Music')));
}

const closeMenu = () => document.querySelector('.more[open]')?.removeAttribute('open');
document.addEventListener('click', ({ target }) => {
  if (!target.closest('.more summary')) closeMenu();
});
document.addEventListener('keydown', ({ key }) => {
  const open = key === 'Escape' && document.querySelector('.more[open]');
  if (!open) return;
  closeMenu();
  open.querySelector('summary').focus();
});

async function show(country) {
  shown = country;
  for (const chip of document.querySelectorAll('#countries button')) chip.setAttribute('aria-pressed', String(chip.value === country));
  history.replaceState(null, '', `#${country}`);
  const list = document.getElementById('songs');
  say(t('Charts werden geladen …', 'Loading charts …'));
  try {
    const songs = await (country === WORLD ? world() : songsOf(country));
    if (shown !== country) return;
    list.replaceChildren(...songs.map(row));
    list.hidden = false;
    say('');
  } catch (error) {
    if (shown !== country) return;
    console.error(error);
    list.hidden = true;
    say(t('Die Charts sind gerade nicht erreichbar. Versuch es in ein paar Minuten noch einmal.', 'The charts cannot be reached right now. Try again in a few minutes.'), true);
  }
}

/** What OpenPulse and its partners published. Without any, or without an answer, the countries stand alone. */
async function published() {
  const { lists: found } = await api('GET', 'lists');
  if (!found.length) return;
  $('lists').replaceChildren(...found.map((list) => element('a', { class: 'cover', href: `?list=${list.id}` },
    element('img', { src: list.cover || '../icon.png', alt: '', loading: 'lazy' }),
    element('strong', {}, list.title),
    element('span', { class: 'soft' }, `${list.author} · ${list.count} Songs`))));
  $('published').hidden = false;
}

async function showList(id) {
  say(t('Charts werden geladen …', 'Loading charts …'));
  $('lead').textContent = '';
  try {
    const list = await api('GET', `lists/${encodeURIComponent(id)}`);
    document.title = `${list.title} – OpenPulse`;
    $('heading').textContent = list.title;
    $('lead').textContent = [t(`Von ${list.author}`, `By ${list.author}`), list.about].filter(Boolean).join(' · ');
    $('open').href = `openpulse://chart?id=${list.id}`;
    $('file').addEventListener('click', async () => {
      try {
        save(list.title, await api('GET', `lists/${list.id}/file`));
      } catch (error) {
        say(error.message, true);
      }
    });
    $('songs').replaceChildren(...list.songs.map(row));
    $('actions').hidden = $('songs').hidden = false;
    say('');
  } catch (error) {
    say(error.message, true);
  }
}

const list = new URLSearchParams(location.search).get('list');
if (list) {
  showList(list);
} else {
  $('countries').append(...[WORLD, ...COUNTRIES].map((country) =>
    element('button', { type: 'button', value: country, 'aria-pressed': 'false', onclick: () => show(country) },
      country === WORLD ? t('Welt', 'World') : names.of(country.toUpperCase()))));
  $('countries').hidden = false;
  const asked = location.hash.slice(1);
  show(asked === WORLD || COUNTRIES.includes(asked) ? asked : WORLD);
  published().catch((error) => console.error(error));
}
