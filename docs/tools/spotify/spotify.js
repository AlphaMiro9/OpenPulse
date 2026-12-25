import { t } from '../../site.js';
import { picker } from '../picker.js';
import { convert, read } from './convert.js';

picker(async (file) => {
  const lists = await read(file.name, new Uint8Array(await file.arrayBuffer()));
  return {
    lists: lists.map((list, id) => ({ id: String(id), name: list.name, count: list.songs.length })),
    convert: (ids) => convert(ids.map((id) => lists[id])),
    close() {},
  };
}, {
  file: t('Diese Datei können wir nicht lesen. Wähle die Zip-Datei von Spotify oder eine CSV-Datei.', 'We cannot read this file. Choose the zip file from Spotify or a CSV file.'),
  library: t('In dieser Zip-Datei sind keine Playlists. Bestell bei Spotify die „Kontodaten“.', 'There are no playlists in this zip file. Ask Spotify for your “Account data”.'),
  empty: t('In dieser Datei sind keine Playlists mit Songs.', 'There are no playlists with songs in this file.'),
});
