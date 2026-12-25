// The part the pages for a chosen file share: choose or drop a file, tick playlists, save them.
import { element, save, say, t } from '../site.js';

const $ = (id) => document.getElementById(id);
const boxes = () => [...$('lists').querySelectorAll('input')];
const chosen = () => boxes().filter((box) => box.checked).map((box) => box.value);
const refresh = () => { $('save').disabled = !chosen().length; };

/**
 * [open] reads a File into { lists: [{ id, name, count }], convert(ids), close() }. convert gives
 * the file for OpenPulse and how many songs did not fit. [problems] explains the errors open throws.
 */
export function picker(open, problems) {
  let opened = null;
  let reading = 0;

  async function read(file) {
    const mine = ++reading;
    $('found').hidden = $('next').hidden = true;
    say(t('Datei wird gelesen …', 'Reading file …'));
    try {
      const fresh = await open(file);
      if (mine !== reading) return fresh.close();
      if (opened) opened.close();
      opened = fresh;
      if (!opened.lists.length) throw new Error('empty');
      $('lists').replaceChildren(...opened.lists.map((list) => element('li', {}, element('label', {},
        element('input', { type: 'checkbox', value: list.id, checked: true, onchange: refresh }),
        element('span', { class: 'name' }, list.name),
        element('span', { class: 'soft' }, `${list.count} Songs`)))));
      $('found').hidden = false;
      refresh();
      say('');
    } catch (error) {
      if (mine !== reading) return;
      console.error(error);
      say(problems[error.message] || problems.file, true);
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
    const { data, leftOut } = opened.convert(chosen());
    save('Playlists', data);
    say(leftOut
      ? t(`${data.songs.length} Songs gespeichert. ${leftOut} haben nicht mehr in die Datei gepasst: Speichere die restlichen Playlists einzeln.`,
        `${data.songs.length} songs saved. ${leftOut} did not fit in the file: save the remaining playlists one by one.`)
      : t(`${data.songs.length} Songs in ${data.playlists.length} Playlists gespeichert.`, `Saved ${data.songs.length} songs in ${data.playlists.length} playlists.`));
  });
}
