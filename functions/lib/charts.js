import { DAY, Problem } from './tools.js';

const COUNTRIES = 'ch de at us gb fr it es br mx jp kr tr pl nl se in id vn'.split(' ');

/**
 * The most played songs of a country on Apple Music. Apple turns away many requests at once, so a
 * list is kept and asked for again only when it is old; until Apple answers, the old one is shown.
 */
export async function mostPlayed(country, db) {
  if (!COUNTRIES.includes(country)) throw new Problem('country');
  const kept = await db.prepare('SELECT at, songs FROM chart WHERE country = ?').bind(country).first();
  let songs = kept && JSON.parse(kept.songs);
  if (!kept || Date.now() - kept.at > DAY / 2) {
    const answer = await fetch(`https://rss.marketingtools.apple.com/api/v2/${country}/music/most-played/50/songs.json`);
    if (answer.ok) {
      const fresh = (await answer.json()).feed.results.map((song) => ({ title: song.name, artist: song.artistName, picture: song.artworkUrl100 }));
      if (fresh.length) {
        songs = fresh;
        await db.prepare('INSERT INTO chart (country, at, songs) VALUES (?1, ?2, ?3) ON CONFLICT (country) DO UPDATE SET at = ?2, songs = ?3').bind(country, Date.now(), JSON.stringify(songs)).run();
      }
    }
  }
  if (!songs) throw new Problem('unreachable', 502);
  return Response.json({ songs }, { headers: { 'Cache-Control': 'max-age=1800' } });
}
