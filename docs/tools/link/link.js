import { element, save, say, SERVICE, t } from '../../site.js';

const $ = (id) => document.getElementById(id);
const PROBLEMS = {
  link: t('Das ist kein Link zu einer Playlist oder einem Album von Spotify oder Apple Music.', 'That is not a link to a playlist or an album on Spotify or Apple Music.'),
  'not-found': t('Unter diesem Link sind keine Songs zu finden. Ist die Playlist öffentlich?', 'There are no songs at this link. Is the playlist public?'),
  unreachable: t('Die Seite antwortet gerade nicht. Versuch es in ein paar Minuten noch einmal.', 'The page is not answering right now. Try again in a few minutes.'),
};
let file = null;
let reading = 0;

const length = (seconds) => (seconds ? `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}` : '');

async function read() {
  const mine = ++reading;
  file = null;
  $('found').hidden = $('next').hidden = true;
  // Shared text often carries words around the link.
  const link = ($('link').value.match(/https:\/\/\S+/) || [''])[0];
  if (!link) return say(PROBLEMS.link, true);
  say(t('Songs werden gelesen …', 'Reading songs …'));
  let answer;
  try {
    answer = await (await fetch(`${SERVICE}/songs?link=${encodeURIComponent(link)}`)).json();
  } catch {
    answer = { error: 'unreachable' };
  }
  if (mine !== reading) return;
  if (!answer.songs) return say(PROBLEMS[answer.error] || PROBLEMS.unreachable, true);

  const { songs, playlists, total } = answer;
  file = { songs, playlists };
  const found = playlists[0].keys.length;
  $('title').textContent = playlists[0].title;
  $('count').textContent = `${found} Songs`;
  $('songs').replaceChildren(...songs.map((song) => element('li', {}, element('label', {},
    element('span', { class: 'name' }, song.title, element('span', { class: 'soft' }, ` · ${(song.artistName || []).join(', ')}`)),
    element('span', { class: 'soft' }, length(song.durationSeconds))))));
  $('found').hidden = false;
  if (total === null) {
    say(t(`Spotify zeigt bei einem Link nur die ersten ${found} Songs. Hat deine Playlist mehr, nimm das Werkzeug für grosse Playlists: `,
      `With a link Spotify only shows the first ${found} songs. If your playlist has more, use the tool for large playlists: `));
    $('status').append(element('a', { href: '../spotify/' }, t('Grosse Spotify-Playlists', 'Large Spotify playlists')));
  } else if (total > found) {
    say(t(`Der Link zeigt nur ${found} von ${total} Songs.`, `The link only shows ${found} of ${total} songs.`));
  } else {
    say('');
  }
}

$('read').addEventListener('click', read);
$('link').addEventListener('keydown', (event) => { if (event.key === 'Enter') read(); });
$('save').addEventListener('click', () => file && save(file.playlists[0].title, file));
