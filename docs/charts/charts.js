import { element, say, SERVICE, t } from '../site.js';

const WORLD = 'world';
const COUNTRIES = ['ch', 'de', 'at', 'us', 'gb', 'fr', 'it', 'es', 'br', 'mx', 'jp', 'kr', 'tr', 'pl', 'nl', 'se', 'in', 'id', 'vn'];
const names = new Intl.DisplayNames([t('de', 'en')], { type: 'region' });
const lists = new Map();
let shown = null;

/** A country's songs, best first. */
function songsOf(country) {
  if (!lists.has(country)) {
    const list = fetch(`${SERVICE}/charts?country=${country}`).then(async (answer) => {
      if (!answer.ok) throw new Error(`${country} ${answer.status}`);
      return (await answer.json()).songs;
    });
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
  return element('li', {},
    element('a', { class: 'song', href: `openpulse://search?q=${encodeURIComponent(query)}` },
      element('span', { class: 'rank' }, String(place + 1)),
      element('img', { src: song.picture.replace('100x100', '200x200'), alt: '', loading: place < 8 ? 'eager' : 'lazy', width: 52, height: 52 }),
      element('span', { class: 'text' }, element('strong', {}, song.title), element('span', { class: 'soft' }, song.artist))),
    element('a', { class: 'yt', href: `https://music.youtube.com/search?q=${encodeURIComponent(query)}`, target: '_blank', rel: 'noopener noreferrer',
      'aria-label': t(`${song.title} auf YouTube Music suchen`, `Find ${song.title} on YouTube Music`) }, 'YouTube Music'));
}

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

document.getElementById('countries').append(...[WORLD, ...COUNTRIES].map((country) =>
  element('button', { type: 'button', value: country, 'aria-pressed': 'false', onclick: () => show(country) },
    country === WORLD ? t('Welt', 'World') : names.of(country.toUpperCase()))));

const asked = location.hash.slice(1);
show(asked === WORLD || COUNTRIES.includes(asked) ? asked : WORLD);
