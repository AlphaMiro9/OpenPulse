import { element, save, say, t } from '../../site.js';
import { convert, open, playlistsOf } from './convert.js';

const $ = (id) => document.getElementById(id);
const PROBLEMS = {
  file: t('Das ist kein Backup, das wir lesen können. Wähle die Datei, die deine alte App gespeichert hat.', 'We cannot read this as a backup. Choose the file your old app saved.'),
  library: t('In diesem Backup steckt keine Musikbibliothek. Mach in der alten App ein Backup mit Bibliothek.', 'This backup holds no music library. Make one in your old app that includes the library.'),
  empty: t('In diesem Backup sind keine Playlists mit Songs.', 'There are no playlists with songs in this backup.'),
};
let database = null;
let reading = 0;

const boxes = () => [...$('lists').querySelectorAll('input')];
const chosen = () => boxes().filter((box) => box.checked).map((box) => box.value);
const refresh = () => { $('save').disabled = !chosen().length; };

async function read(file) {
  const mine = ++reading;
  $('found').hidden = $('next').hidden = true;
  say(t('Backup wird gelesen …', 'Reading backup …'));
  try {
    const opened = await open(new Uint8Array(await file.arrayBuffer()));
    if (mine !== reading) return opened.close();
    if (database) database.close();
    database = opened;
    const lists = playlistsOf(database);
    if (!lists.length) throw new Error('empty');
    $('lists').replaceChildren(...lists.map((list) => element('li', {}, element('label', {},
      element('input', { type: 'checkbox', value: list.id, checked: true, onchange: refresh }),
      element('span', { class: 'name' }, list.name),
      element('span', { class: 'soft' }, `${list.count} Songs`)))));
    $('found').hidden = false;
    refresh();
    say('');
  } catch (error) {
    if (mine !== reading) return;
    console.error(error);
    say(PROBLEMS[error.message] || PROBLEMS.file, true);
  }
}

$('file').addEventListener('change', () => {
  if ($('file').files[0]) read($('file').files[0]);
  $('file').value = '';
});
$('drop').addEventListener('dragover', (event) => { event.preventDefault(); $('drop').classList.add('over'); });
$('drop').addEventListener('dragleave', () => $('drop').classList.remove('over'));
$('drop').addEventListener('drop', (event) => {
  event.preventDefault();
  $('drop').classList.remove('over');
  if (event.dataTransfer.files[0]) read(event.dataTransfer.files[0]);
});
$('all').addEventListener('click', () => {
  const on = chosen().length < boxes().length;
  for (const box of boxes()) box.checked = on;
  refresh();
});
$('save').addEventListener('click', () => {
  const { data, leftOut } = convert(database, chosen());
  save('Playlists', data);
  say(leftOut
    ? t(`${data.songs.length} Songs gespeichert. ${leftOut} haben nicht mehr in die Datei gepasst: Speichere die restlichen Playlists einzeln.`,
      `${data.songs.length} songs saved. ${leftOut} did not fit in the file: save the remaining playlists one by one.`)
    : t(`${data.songs.length} Songs in ${data.playlists.length} Playlists gespeichert.`, `Saved ${data.songs.length} songs in ${data.playlists.length} playlists.`));
});
