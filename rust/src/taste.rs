//! What listening says about a song. Pure arithmetic, with the same weights as the Kotlin app.
//! Times are seconds of the wall clock, so "evening" is the listener's evening.

use std::collections::{HashMap, HashSet};
use std::hash::{DefaultHasher, Hash, Hasher};

const DAY: f64 = 86400.0;

/// A play counts half after this many days, so the page follows what is heard now.
const HALF_LIFE: f64 = 30.0;
const LASTING_HALF_LIFE: f64 = 240.0;

/// A heart is worth this many full plays on the day it is given, and fades more slowly.
const HEART: f64 = 3.0;
const HEART_HALF_LIFE: f64 = 180.0;

/// Below the first share of a song it was skipped; leaving it before the second still counts a little.
const SKIPPED: f64 = 0.2;
const ABANDONED: f64 = 0.5;

/// Skips this many seconds apart are a search for something else, not that many verdicts.
const SEARCHING: i64 = 300;

const PICKED: f64 = 2.0;

/// So many plays' worth of doubt before a song counts as one for a certain time.
const DOUBT: f64 = 1.5;

/// One time a song was played.
#[derive(Debug, Clone)]
pub struct Listen {
    pub song: String,
    pub at: i64,
    pub heard: f64,
    pub length: f64,
}

impl Listen {
    fn share(&self) -> f64 {
        if self.length > 0.0 { (self.heard / self.length).clamp(0.0, 1.0) } else { 1.0 }
    }
}

#[derive(Debug, Clone, Copy, Default)]
pub struct Liking {
    /// For the song: how much of it was heard, how often, how lately, and a heart.
    pub liking: f64,
    /// Against it: left early, the earlier the stronger.
    pub against: f64,
    /// Like `liking`, but fading slowly: tells an old favourite from a song that never mattered.
    pub lasting: f64,
    pub heard_at: Option<i64>,
    pub skipped_at: Option<i64>,
}

impl Liking {
    /// One skip barely moves a song heard often, but sinks one with little else going for it.
    pub fn value(&self) -> f64 {
        self.liking * (self.liking + 1.0) / (self.liking + 1.0 + self.against)
    }

    pub fn unwanted(&self) -> bool {
        self.against > self.liking
    }

    /// How much it suits this moment: heard just now it can rest, skipped today it stays away.
    pub fn rested(&self, now: i64) -> f64 {
        let since = |at: Option<i64>| at.map_or(f64::MAX, |at| (now - at) as f64);
        if since(self.skipped_at) < DAY {
            0.0
        } else if since(self.heard_at) < DAY / 8.0 {
            0.3
        } else {
            1.0
        }
    }

    /// Once heard a lot, then not for a month, and never turned away: worth bringing back.
    pub fn forgotten(&self, now: i64) -> bool {
        !self.unwanted() && self.lasting >= 3.0 && self.heard_at.is_some_and(|at| (now - at) as f64 > 30.0 * DAY)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum MixKind {
    Morning,
    Afternoon,
    Evening,
    Weekend,
    /// Loved once, not heard for a while.
    Rediscover,
    /// Never heard before, new every week.
    New,
}

impl MixKind {
    /// Whether this mix is about a time, and `at` lies in it.
    fn covers(self, at: i64) -> bool {
        let hour = at.rem_euclid(86400) / 3600;
        match self {
            MixKind::Morning => (5..11).contains(&hour),
            MixKind::Afternoon => (11..17).contains(&hour),
            MixKind::Evening => !(5..17).contains(&hour),
            MixKind::Weekend => weekday(at) >= 5,
            MixKind::Rediscover | MixKind::New => false,
        }
    }

    /// The times it is now: one part of the day, and the weekend when it is one.
    pub fn now(now: i64) -> Vec<MixKind> {
        [MixKind::Morning, MixKind::Afternoon, MixKind::Evening, MixKind::Weekend].into_iter().filter(|kind| kind.covers(now)).collect()
    }
}

/// Monday is 0.
pub fn weekday(at: i64) -> i64 {
    (at.div_euclid(86400) + 3).rem_euclid(7)
}

/// What each song has going for and against it, from its plays and hearts.
pub fn songs(listens: &[Listen], hearts: &[(String, i64)], now: i64) -> HashMap<String, Liking> {
    let mut by_song: HashMap<&str, Vec<&Listen>> = HashMap::new();
    for listen in listens {
        by_song.entry(&listen.song).or_default().push(listen);
    }
    let skips: Vec<i64> = listens.iter().filter(|listen| listen.share() < SKIPPED).map(|listen| listen.at).collect();
    let mut found: HashMap<String, Liking> = HashMap::new();
    for (song, events) in by_song {
        let mut all = Liking::default();
        let mut days = HashSet::new();
        for event in events {
            let share = event.share();
            let fresh = faded(event.at, now, HALF_LIFE);
            if share >= SKIPPED {
                all.liking += share * fresh * fits_now(event.at, now);
                all.lasting += share * faded(event.at, now, LASTING_HALF_LIFE);
                all.heard_at = all.heard_at.max(Some(event.at));
                days.insert(event.at.div_euclid(86400));
            } else {
                all.skipped_at = all.skipped_at.max(Some(event.at));
            }
            if share < ABANDONED {
                let around = if share < SKIPPED { skips.iter().filter(|at| (*at - event.at).abs() <= SEARCHING).count() } else { 1 };
                all.against += (ABANDONED - share) / ABANDONED * fresh / (around as f64).sqrt();
            }
        }
        // Coming back on another day says more than hearing it again right away.
        all.liking *= 1.0 + 0.25 * (days.len().max(1) as f64).ln();
        found.insert(song.to_owned(), all);
    }
    for (song, at) in hearts {
        let entry = found.entry(song.clone()).or_default();
        entry.liking += HEART * faded(*at, now, HEART_HALF_LIFE);
        entry.lasting += HEART;
    }
    found
}

/// How much each artist is liked; below zero, they keep being skipped. Each song adds the logarithm
/// of its score, so one song on repeat does not outweigh an artist of whom many are heard.
pub fn artists<'a>(songs: impl Iterator<Item = (&'a str, &'a Liking)>, picked: impl Iterator<Item = &'a str>) -> HashMap<String, f64> {
    let mut scores = HashMap::new();
    for (artist, song) in songs.filter(|(artist, _)| !artist.is_empty()) {
        *scores.entry(artist.to_owned()).or_default() += song.value().ln_1p() - (song.against - song.liking).max(0.0).ln_1p();
    }
    for artist in picked {
        *scores.entry(artist.to_owned()).or_default() += PICKED;
    }
    scores
}

/// Above 1 for an artist who is liked, below for one who tends to be skipped.
pub fn lift(artist: f64) -> f64 {
    if artist >= 0.0 { 1.0 + artist.ln_1p() / 2.0 } else { 1.0 / (1.0 - artist) }
}

/// How well new songs go down, 0 to 1: the share of first meetings that was not left early.
pub fn openness(listens: &[Listen]) -> f64 {
    let mut first: HashMap<&str, &Listen> = HashMap::new();
    for listen in listens {
        let known = first.entry(&listen.song).or_insert(listen);
        if listen.at < known.at {
            *known = listen;
        }
    }
    let mut first: Vec<&Listen> = first.into_values().collect();
    first.sort_by_key(|listen| -listen.at);
    first.truncate(100);
    let enjoyed = first.iter().filter(|listen| listen.share() >= ABANDONED).count();
    (enjoyed as f64 + 5.0) / (first.len() as f64 + 10.0)
}

/// How much more than usual each song is heard at that time: 1 is no more than the rest of the music.
pub fn leanings(listens: &[Listen], kind: MixKind, now: i64) -> HashMap<String, f64> {
    let (mut all, mut all_then) = (0.0, 0.0);
    let mut songs: HashMap<&str, (f64, f64)> = HashMap::new();
    for listen in listens.iter().filter(|listen| listen.share() >= SKIPPED) {
        let weight = listen.share() * faded(listen.at, now, LASTING_HALF_LIFE);
        let song = songs.entry(&listen.song).or_default();
        all += weight;
        song.0 += weight;
        if kind.covers(listen.at) {
            all_then += weight;
            song.1 += weight;
        }
    }
    if all_then <= 0.0 {
        return HashMap::new();
    }
    let usual = all_then / all;
    songs
        .into_iter()
        .map(|(song, (sum, then))| (song.to_owned(), ((then + usual * DOUBT) / (sum + DOUBT) / usual).clamp(0.2, 4.0)))
        .collect()
}

/// A draw in which the heavier entries tend to come first, so the page changes without becoming
/// random. The same seed gives the same order, and leaving one out keeps the others in place.
pub fn draw<T>(items: impl IntoIterator<Item = T>, seed: u64, id: impl Fn(&T) -> &str, weight: impl Fn(&T) -> f64) -> Vec<T> {
    let mut drawn: Vec<(f64, T)> = items
        .into_iter()
        .filter_map(|item| {
            let weight = weight(&item);
            (weight > 0.0).then(|| {
                let chance = (hash(&(id(&item), seed)) >> 11) as f64 / (1u64 << 53) as f64;
                (chance.max(1e-12).ln() / weight, item)
            })
        })
        .collect();
    drawn.sort_by(|a, b| b.0.total_cmp(&a.0));
    drawn.into_iter().map(|(_, item)| item).collect()
}

pub fn hash(value: &impl Hash) -> u64 {
    let mut hasher = DefaultHasher::new();
    value.hash(&mut hasher);
    hasher.finish()
}

/// Merges several rankings. What several of them name rises, and `liking` lifts or lowers an entry;
/// at zero or below it is left out.
pub fn agree<T: Clone>(lists: &[Vec<T>], id: impl Fn(&T) -> &str, liking: impl Fn(&T) -> f64) -> Vec<T> {
    let mut places: HashMap<&str, usize> = HashMap::new();
    let mut found: Vec<(&T, f64)> = Vec::new();
    for list in lists {
        let mut seen = HashSet::new();
        for (rank, item) in list.iter().filter(|item| seen.insert(id(item))).enumerate() {
            let place = *places.entry(id(item)).or_insert_with(|| {
                found.push((item, 0.0));
                found.len() - 1
            });
            found[place].1 += 1.0 / (rank as f64 + 10.0);
        }
    }
    let mut scored: Vec<(&T, f64)> = found.into_iter().map(|(item, score)| (item, score * liking(item))).filter(|(_, score)| *score > 0.0).collect();
    scored.sort_by(|a, b| b.1.total_cmp(&a.1));
    scored.into_iter().map(|(item, _)| item.clone()).collect()
}

/// Takes from the lists in turn, so every source gets its place.
pub fn in_turn<T>(lists: Vec<Vec<T>>) -> Vec<T> {
    let mut lists: Vec<_> = lists.into_iter().map(Vec::into_iter).collect();
    let mut all = Vec::new();
    loop {
        let before = all.len();
        all.extend(lists.iter_mut().filter_map(Iterator::next));
        if all.len() == before {
            return all;
        }
    }
}

/// Drops what goes over `max` entries of one group, keeping the order. An empty group has no limit.
pub fn at_most<T>(max: usize, items: impl IntoIterator<Item = T>, group: impl Fn(&T) -> &str) -> Vec<T> {
    let mut counts: HashMap<String, usize> = HashMap::new();
    items
        .into_iter()
        .filter(|item| {
            let group = group(item);
            if group.is_empty() {
                return true;
            }
            let count = counts.entry(group.to_owned()).or_default();
            *count += 1;
            *count <= max
        })
        .collect()
}

/// Songs of one artist are moved apart where another one is there to go between.
pub fn apart<T>(items: Vec<T>, group: impl Fn(&T) -> &str) -> Vec<T> {
    let mut left = items;
    let mut all: Vec<T> = Vec::with_capacity(left.len());
    while !left.is_empty() {
        let next = match all.last() {
            Some(last) => left.iter().position(|item| group(item).is_empty() || group(item) != group(last)).unwrap_or(0),
            None => 0,
        };
        all.push(left.remove(next));
    }
    all
}

/// More for the time of day and the kind of day it is now, as the same music fits again.
fn fits_now(at: i64, now: i64) -> f64 {
    let apart = (at.rem_euclid(86400) - now.rem_euclid(86400)).abs() as f64 / 3600.0;
    let hours = apart.min(24.0 - apart);
    let same_hour = 1.0 + 0.5 * (-hours * hours / (2.0 * 2.5 * 2.5)).exp();
    if (weekday(at) >= 5) == (weekday(now) >= 5) { same_hour * 1.15 } else { same_hour }
}

fn faded(at: i64, now: i64, half_life: f64) -> f64 {
    0.5f64.powf(((now - at) as f64 / DAY).max(0.0) / half_life)
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Friday, 1 January 2027, 20:00.
    const NOW: i64 = 1_798_833_600;
    const DAYS: i64 = 86400;

    fn listen(song: &str, at: i64, heard: f64) -> Listen {
        Listen { song: song.into(), at, heard, length: 200.0 }
    }

    #[test]
    fn the_wall_clock_is_read_right() {
        assert_eq!(weekday(NOW), 4);
        assert_eq!(MixKind::now(NOW), [MixKind::Evening]);
        assert_eq!(MixKind::now(NOW + 14 * 3600), [MixKind::Morning, MixKind::Weekend]);
    }

    #[test]
    fn heard_to_the_end_beats_skipped_and_lately_beats_long_ago() {
        let listens = [listen("good", NOW - DAYS, 200.0), listen("bad", NOW - 2 * DAYS, 5.0), listen("old", NOW - 90 * DAYS, 200.0)];
        let songs = songs(&listens, &[], NOW);
        assert!(songs["good"].value() > songs["old"].value());
        assert!(songs["old"].value() > 0.0);
        assert!(songs["bad"].unwanted() && !songs["good"].unwanted());
    }

    #[test]
    fn one_skip_does_not_sink_a_favourite_but_it_rests_today() {
        let mut listens: Vec<Listen> = (1..8).map(|day| listen("a", NOW - day * DAYS, 200.0)).collect();
        listens.push(listen("a", NOW - 3600, 4.0));
        let song = songs(&listens, &[], NOW)["a"];
        assert!(!song.unwanted());
        assert_eq!(song.rested(NOW), 0.0);
        assert_eq!(song.rested(NOW + DAYS), 1.0);
    }

    #[test]
    fn skipping_in_a_row_weighs_less_per_song_than_skipping_alone() {
        let alone = songs(&[listen("a", NOW, 5.0)], &[], NOW)["a"].against;
        let searching: Vec<Listen> = ["a", "b", "c", "d"].iter().zip(0..).map(|(song, i)| listen(song, NOW - i * 20, 5.0)).collect();
        assert!(songs(&searching, &[], NOW)["a"].against < alone * 0.6);
    }

    #[test]
    fn an_old_favourite_is_forgotten_only_after_a_month() {
        let listens: Vec<Listen> = (40..46).map(|day| listen("a", NOW - day * DAYS, 200.0)).collect();
        assert!(songs(&listens, &[], NOW)["a"].forgotten(NOW));
        assert!(!songs(&listens, &[], NOW - 20 * DAYS)["a"].forgotten(NOW - 20 * DAYS));
    }

    #[test]
    fn a_song_of_the_evening_leans_to_the_evening() {
        let listens: Vec<Listen> =
            (1..9).flat_map(|day| [listen("evening", NOW - day * DAYS, 200.0), listen("morning", NOW - day * DAYS - 12 * 3600, 200.0)]).collect();
        let leanings = leanings(&listens, MixKind::Evening, NOW);
        assert!(leanings["evening"] > 1.4 && leanings["morning"] < 0.6);
    }

    #[test]
    fn a_picked_artist_counts_and_a_skipped_one_goes_below_zero() {
        let liking = Liking { against: 2.0, ..Liking::default() };
        let scores = artists([("skipped", &liking)].into_iter(), ["picked"].into_iter());
        assert!(scores["picked"] > 0.0 && scores["skipped"] < -1.0);
        assert!(lift(scores["picked"]) > 1.0 && lift(scores["skipped"]) < 1.0);
    }

    #[test]
    fn a_draw_repeats_with_its_seed_and_leaves_out_what_weighs_nothing() {
        let items = ["a", "b", "c", "d", "none"];
        let weight = |item: &&str| if *item == "none" { 0.0 } else { 1.0 };
        let first = draw(items, 7, |item| item, weight);
        assert_eq!(first, draw(items, 7, |item| item, weight));
        assert_eq!(first.len(), 4);
        assert!((0..20).any(|seed| draw(items, seed, |item| item, weight) != first));
    }

    #[test]
    fn lists_are_merged_limited_and_moved_apart() {
        let lists = [vec!["x", "both"], vec!["y", "both"]];
        assert_eq!(agree(&lists, |item| item, |item| if *item == "y" { 0.0 } else { 1.0 }), ["both", "x"]);
        assert_eq!(in_turn(vec![vec![1, 3, 4], vec![2]]), [1, 2, 3, 4]);
        assert_eq!(at_most(1, ["a", "a", "b", "", ""], |item| item), ["a", "b", "", ""]);
        assert_eq!(apart(vec!["a", "a", "b", "b"], |item| item), ["a", "b", "a", "b"]);
    }

    #[test]
    fn new_songs_are_welcome_when_they_are_heard() {
        let enjoyed: Vec<Listen> = (0..30).map(|i| listen(&i.to_string(), NOW - i, 200.0)).collect();
        let left: Vec<Listen> = (0..30).map(|i| listen(&i.to_string(), NOW - i, 5.0)).collect();
        assert!(openness(&enjoyed) > 0.8 && openness(&left) < 0.2 && openness(&[]) == 0.5);
    }
}
