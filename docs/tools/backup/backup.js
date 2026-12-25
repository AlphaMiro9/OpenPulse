import { t } from '../../site.js';
import { picker } from '../picker.js';
import { convert, open, playlistsOf } from './convert.js';

picker(async (file) => {
  const database = await open(new Uint8Array(await file.arrayBuffer()));
  return { lists: playlistsOf(database), convert: (ids) => convert(database, ids), close: () => database.close() };
}, {
  file: t('Das ist kein Backup, das wir lesen können. Wähle die Datei, die deine alte App gespeichert hat.', 'We cannot read this as a backup. Choose the file your old app saved.'),
  library: t('In diesem Backup steckt keine Musikbibliothek. Mach in der alten App ein Backup mit Bibliothek.', 'This backup holds no music library. Make one in your old app that includes the library.'),
  empty: t('In diesem Backup sind keine Playlists mit Songs.', 'There are no playlists with songs in this backup.'),
});
