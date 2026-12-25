// What people did on the website, for the owner: who published, changed, invited or removed what.
// Nothing about visitors, and nothing older than KEPT.
import { DAY } from './tools.js';

const KEPT = 180 * DAY;

/** [what] is one of the keys of ACTIONS in docs/account/account.js. Names are kept as they were then. */
export async function note(db, who, what, about = '') {
  await db.batch([
    db.prepare('DELETE FROM log WHERE at < ?').bind(Date.now() - KEPT),
    db.prepare('INSERT INTO log (at, who, what, about) VALUES (?, ?, ?, ?)').bind(Date.now(), who, what, about),
  ]);
}

export const latest = async (db) => (await db.prepare('SELECT at, who, what, about FROM log ORDER BY id DESC LIMIT 200').all()).results;
