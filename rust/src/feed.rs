//! The personal start page: worked out on this computer from what is heard, liked and skipped.
//! YouTube Music is only asked about single songs and artists, never told why.

use std::collections::{HashMap, HashSet};
use std::sync::{LazyLock, Mutex};
use std::time::{Duration, Instant};

use futures_util::future::{join, join3, join_all};
use serde::{Deserialize, Serialize};
use tokio::sync::Semaphore;

use crate::store;
use crate::taste::{self, Liking, MixKind};
use crate::youtube::{self, Item, Kind, Page, Song};

/// An artist the listener picked.
#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct Artist {
    pub id: String,
    pub name: String,
    pub thumb: String,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Mix {
    pub kind: MixKind,
    pub songs: Vec<Song>,
}

#[derive(Debug, Clone, PartialEq)]
pub enum Row {
    Quick(Vec<Song>),
    Mixes(Vec<Mix>),
    Similar { artist: Artist, items: Vec<Item> },
    New(Vec<Item>),
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct Feed {
    pub rows: Vec<Row>,
    /// For a suggested song, why it is there. Set where it is chosen, never made up afterwards.
    pub reasons: HashMap<String, String>,
}

pub fn picked() -> Vec<Artist> {
    store::setting("artists").and_then(|text| serde_json::from_str(&text).ok()).unwrap_or_default()
}

pub fn pick(artists: &[Artist]) -> bool {
    store::set_setting("artists", &serde_json::to_string(artists).unwrap_or_default())
}

/// Nothing is known yet and the listener was never asked. True once only.
pub fn should_ask() -> bool {
    if !store::is_on("personal") || store::setting("asked").is_some() || !Taste::read().is_empty() {
        return false;
    }
    store::set_setting("asked", "yes");
    true
}

/// What the page is worked out from, for the listener to look at. An artist is one of their songs.
#[derive(Debug, Clone, PartialEq, Default)]
pub struct Learned {
    pub artists: Vec<Song>,
    pub songs: Vec<Song>,
}

pub fn learned() -> Learned {
    let taste = Taste::read();
    let picked = picked();
    let history = store::history();
    let of = |id: &String| {
        let name = picked.iter().find(|artist| artist.id == *id).map(|artist| artist.name.clone());
        let name = name.or_else(|| history.songs.values().find(|song| song.artist_id == *id).map(|song| song.artist.clone()))?;
        // Enough of a song for the artist to be taken out and named again.
        Some(Song { id: id.clone(), title: name.clone(), artist: name, artist_id: id.clone(), ..Song::default() })
    };
    Learned {
        artists: taste.artists.iter().filter_map(of).take(50).collect(),
        songs: taste.songs.iter().take(100).map(|known| known.song.clone()).collect(),
    }
}

/// The mixes put together so far go too.
pub fn forget() {
    if let Ok(mut mixes) = MIXES.lock() {
        mixes.clear();
    }
}

// ===== What is known about the listener =====

struct Known {
    song: Song,
    liking: Liking,
}

struct Taste {
    now: i64,
    /// Liked songs, the best first.
    songs: Vec<Known>,
    /// Ids of liked artists, the best first.
    artists: Vec<String>,
    scores: HashMap<String, f64>,
    /// Ever heard or liked.
    met: HashSet<String>,
    /// Hidden by the listener or skipped again and again: songs and artists.
    avoided: HashSet<String>,
    /// Skipped today: nowhere on the page until tomorrow.
    resting: HashSet<String>,
    openness: f64,
    /// For each time it is now, how much more than usual a song is heard then.
    leanings: Vec<(MixKind, HashMap<String, f64>)>,
}

impl Taste {
    fn read() -> Self {
        let history = store::history();
        let now = history.now;
        let likings = taste::songs(&history.listens, &history.hearts, now);
        let artist_of = |id: &str| history.songs.get(id).map_or("", |song| song.artist_id.as_str());
        let picked = picked();
        let scores = taste::artists(likings.iter().map(|(id, liking)| (artist_of(id), liking)), picked.iter().map(|artist| artist.id.as_str()));
        let mut avoided = history.hidden;
        avoided.extend(likings.iter().filter(|(_, liking)| liking.unwanted()).map(|(id, _)| id.clone()));
        avoided.extend(scores.iter().filter(|(_, score)| **score <= -1.0).map(|(id, _)| id.clone()));
        let resting = likings.iter().filter(|(_, liking)| liking.rested(now) == 0.0).map(|(id, _)| id.clone()).collect();
        let mut songs: Vec<Known> = likings
            .iter()
            .filter(|(id, liking)| liking.value() > 0.0 && !avoided.contains(*id) && !avoided.contains(artist_of(id)))
            .filter_map(|(id, liking)| Some(Known { song: history.songs.get(id)?.clone(), liking: *liking }))
            .collect();
        songs.sort_by(|a, b| b.liking.value().total_cmp(&a.liking.value()).then_with(|| a.song.id.cmp(&b.song.id)));
        let mut artists: Vec<String> = scores.iter().filter(|(id, score)| **score > 0.0 && !avoided.contains(*id)).map(|(id, _)| id.clone()).collect();
        artists.sort_by(|a, b| scores[b].total_cmp(&scores[a]).then_with(|| a.cmp(b)));
        Taste {
            now,
            songs,
            artists,
            met: likings.into_keys().collect(),
            scores,
            avoided,
            resting,
            openness: taste::openness(&history.listens),
            leanings: MixKind::now(now).into_iter().map(|kind| (kind, taste::leanings(&history.listens, kind, now))).collect(),
        }
    }

    fn is_empty(&self) -> bool {
        self.songs.is_empty() && self.artists.is_empty()
    }

    fn wants(&self, song: &Song) -> bool {
        !self.avoided.contains(&song.id) && !self.avoided.contains(&song.artist_id)
    }

    fn allows(&self, song: &Song) -> bool {
        self.wants(song) && !self.resting.contains(&song.id)
    }

    /// Songs the radios name that were never met in any version, what several name first.
    fn unknown(&self, radios: &[Vec<Song>]) -> Vec<Song> {
        let known: HashSet<(String, String)> = self.songs.iter().map(|known| version(&known.song)).collect();
        let songs = taste::agree(radios, |song| &song.id, |song| {
            if self.met.contains(&song.id) || !self.allows(song) || known.contains(&version(song)) {
                0.0
            } else {
                taste::lift(self.scores.get(&song.artist_id).copied().unwrap_or(0.0))
            }
        });
        once(songs)
    }

    fn why(&self, known: &Known) -> String {
        let moment = self.leanings.iter().find(|(_, songs)| songs.get(&known.song.id).is_some_and(|lean| *lean > 1.4));
        match (known.liking.heard_at, moment) {
            (Some(at), _) if known.liking.forgotten(self.now) => {
                format!("Früher geliebt, seit {} Wochen nicht gehört", (self.now - at) / (7 * 86400))
            }
            _ if known.liking.liking >= 3.0 => "Das hörst du oft".to_owned(),
            (_, Some((kind, _))) => at_time(*kind).to_owned(),
            _ => "Das hast du gern gehört".to_owned(),
        }
    }
}

fn at_time(kind: MixKind) -> &'static str {
    match kind {
        MixKind::Morning => "Das hörst du oft am Morgen",
        MixKind::Afternoon => "Das hörst du oft am Nachmittag",
        MixKind::Weekend => "Das hörst du oft am Wochenende",
        _ => "Das hörst du oft am Abend",
    }
}

/// Album version, single and video are different ids of the same song.
fn version(song: &Song) -> (String, String) {
    let title = song.title.split(" (").next().unwrap_or_default().trim().to_lowercase();
    (title, song.artist.to_lowercase())
}

/// Each song once, in whichever version comes first.
fn once(songs: Vec<Song>) -> Vec<Song> {
    let mut seen = HashSet::new();
    songs.into_iter().filter(|song| seen.insert(version(song))).collect()
}

fn artist_of(song: &Song) -> &str {
    &song.artist_id
}

// ===== The page =====

/// The rows, best first; none while nothing is known. The same `seed` gives the same selection.
pub async fn load(seed: u64) -> Feed {
    let taste = Taste::read();
    if taste.is_empty() || !store::is_on("personal") {
        return Feed::default();
    }
    // The strongest ones, in a different selection each time instead of the same row forever.
    let mut alike = taste::draw(taste.artists.iter().take(12), seed, |id| id, |id| taste.scores[*id]);
    alike.truncate(3);
    let (quick, mixes, (similar, new)) = join3(
        quick(&taste, seed),
        mixes(&taste),
        join(join_all(alike.into_iter().map(|id| similar(id, &taste))), new_releases(&taste)),
    )
    .await;
    let mut feed = Feed::default();
    let mut similar = similar.into_iter().flatten();
    let rows = [quick, mixes, similar.next(), new].into_iter().flatten().chain(similar);
    for (row, reasons) in rows {
        feed.rows.push(row);
        for (song, reason) in reasons {
            feed.reasons.entry(song).or_insert(reason);
        }
    }
    feed
}

type Reasons = HashMap<String, String>;

async fn quick(taste: &Taste, seed: u64) -> Option<(Row, Reasons)> {
    let id = |known: &&Known| known.song.id.clone();
    let drawn = taste::draw(taste.songs.iter().take(40), seed, |known| &known.song.id, |known| known.liking.value() * known.liking.rested(taste.now));
    // One or two that were loved once and dropped out of sight.
    let forgotten = taste.songs.iter().filter(|known| known.liking.forgotten(taste.now));
    let mut forgotten = taste::draw(forgotten, seed, |known| &known.song.id, |known| known.liking.lasting);
    forgotten.truncate(2);
    // Fewer known songs the more the listener enjoys new ones.
    let share = (14.0 - 8.0 * taste.openness).round() as usize;
    let mut seen = HashSet::new();
    let familiar: Vec<&Known> =
        drawn.iter().take(share - forgotten.len()).chain(&forgotten).copied().filter(|known| seen.insert(id(known))).collect();

    // Seeds of different artists, so one favourite does not decide the whole row.
    let mut seeds: Vec<Song> = taste::at_most(1, drawn, |known| artist_of(&known.song)).into_iter().take(5).map(|known| known.song.clone()).collect();
    // Little heard yet, or artists only just picked: their own best songs stand in as seeds.
    let from_artists: Vec<Vec<Song>> = if seeds.len() < 5 {
        let pages = join_all(taste.artists.iter().take(10).map(|id| artist(id))).await;
        pages.into_iter().flatten().map(|page| page.songs).collect()
    } else {
        Vec::new()
    };
    let more = from_artists.iter().filter_map(|songs| songs.first().cloned());
    seeds.extend(more.filter(|song| seen.insert(song.id.clone())).collect::<Vec<_>>());
    seeds.truncate(5);
    let radios = radios(&seeds).await;

    let mut lists = from_artists.clone();
    lists.extend(radios.iter().cloned());
    let fresh = taste.unknown(&lists);
    let mut reasons: Reasons = familiar.iter().map(|known| (id(known), taste.why(known))).collect();
    for song in from_artists.iter().flatten() {
        reasons.entry(song.id.clone()).or_insert_with(|| format!("Einer der besten Songs von {}", song.artist));
    }
    explain(&mut reasons, &seeds, &radios);

    let mixed = once(taste::in_turn(vec![familiar.iter().map(|known| known.song.clone()).collect(), fresh]));
    let mut songs = taste::at_most(3, mixed, artist_of);
    songs.truncate(24);
    (!songs.is_empty()).then_some((Row::Quick(songs), reasons))
}

/// A new song is there because of the first radio that names it.
fn explain(reasons: &mut Reasons, seeds: &[Song], radios: &[Vec<Song>]) {
    for (seed, radio) in seeds.iter().zip(radios) {
        for song in radio {
            reasons.entry(song.id.clone()).or_insert_with(|| format!("Passt zu „{}“", seed.title));
        }
    }
}

async fn similar(id: &str, taste: &Taste) -> Option<(Row, Reasons)> {
    let page = artist(id).await?;
    let alike: Vec<Item> = items(&page, Kind::Artist).filter(|(other, _)| !taste.avoided.contains(*other)).map(|(_, item)| item.clone()).collect();
    let album_of = async |item: &Item| {
        let Item::Page { id, .. } = item else { return None };
        let page = artist(id).await?;
        let (_, album) = items(&page, Kind::Album).next()?;
        Some(named(album, &page.title))
    };
    let (songs, albums) = join(
        async {
            match page.songs.first() {
                Some(best) => radio(&best.id).await.unwrap_or_default(),
                None => Vec::new(),
            }
        },
        join_all(alike.iter().take(3).map(album_of)),
    )
    .await;
    let mut songs = taste::at_most(2, once(songs).into_iter().filter(|song| taste.allows(song) && song.artist_id != id && !song.artist.contains(&page.title)), artist_of);
    songs.truncate(10);
    let reasons = songs.iter().map(|song| (song.id.clone(), format!("Ähnlich wie {}", page.title))).collect();
    let items = taste::in_turn(vec![
        songs.into_iter().map(Item::Song).collect(),
        alike.into_iter().take(6).collect(),
        albums.into_iter().flatten().collect(),
    ]);
    let artist = Artist { id: id.to_owned(), name: page.title.clone(), thumb: page.thumb.clone() };
    (items.len() >= 4).then_some((Row::Similar { artist, items }, reasons))
}

/// The pages of one kind an artist's page leads to.
fn items(page: &Page, wanted: Kind) -> impl Iterator<Item = (&str, &Item)> {
    page.shelves.iter().flat_map(|shelf| &shelf.items).filter_map(move |item| match item {
        Item::Page { kind, id, .. } if *kind == wanted => Some((id.as_str(), item)),
        _ => None,
    })
}

/// An album as an artist's page shows it, with the artist's name, which is missing there.
fn named(album: &Item, artist: &str) -> Item {
    let mut album = album.clone();
    if let Item::Page { subtitle, .. } = &mut album {
        *subtitle = match year(subtitle) {
            Some(year) => format!("{artist} • {year}"),
            None => artist.to_owned(),
        };
    }
    album
}

fn year(text: &str) -> Option<i64> {
    text.split(|c: char| !c.is_ascii_digit()).filter(|part| part.len() == 4).filter_map(|part| part.parse().ok()).find(|year| (1900..2100).contains(year))
}

async fn new_releases(taste: &Taste) -> Option<(Row, Reasons)> {
    // Early in the year last year's releases are still the new ones.
    let from = store::year_of(taste.now - 59 * 86400);
    let pages = join_all(taste.artists.iter().take(10).map(|id| artist(id))).await;
    let releases = pages
        .iter()
        .flatten()
        .map(|page| {
            let mut found: Vec<(i64, &Item)> = items(page, Kind::Album)
                .filter_map(|(_, item)| match item {
                    Item::Page { subtitle, .. } => Some((year(subtitle)?, item)),
                    Item::Song(_) => None,
                })
                .filter(|(year, _)| *year >= from)
                .collect();
            found.sort_by_key(|(year, _)| -year);
            found.into_iter().take(3).map(|(_, item)| named(item, &page.title)).collect()
        })
        .collect();
    let mut seen = HashSet::new();
    let mut items = taste::in_turn::<Item>(releases);
    items.retain(|item| matches!(item, Item::Page { id, .. } if seen.insert(id.clone())));
    items.truncate(20);
    (!items.is_empty()).then_some((Row::New(items), Reasons::new()))
}

// ===== Mixes =====

/// The mixes put together so far: the same all day, or all week, so what was on the card opens.
static MIXES: LazyLock<Mutex<HashMap<(MixKind, i64), (Vec<Song>, Reasons)>>> = LazyLock::new(Mutex::default);

#[derive(Serialize, Deserialize)]
struct Weekly {
    week: i64,
    songs: Vec<Song>,
    reasons: Reasons,
}

async fn mixes(taste: &Taste) -> Option<(Row, Reasons)> {
    let day = taste.now.div_euclid(86400);
    let week = day - taste::weekday(taste.now);
    let mut kinds: Vec<(MixKind, i64)> = MixKind::now(taste.now).into_iter().map(|kind| (kind, day)).collect();
    kinds.extend([(MixKind::New, week), (MixKind::Rediscover, week)]);
    let found = join_all(kinds.into_iter().map(|key| async move {
        let kept = MIXES.lock().ok()?.get(&key).cloned();
        let made = match kept {
            Some(mix) => mix,
            None => {
                let seed = taste::hash(&key);
                let made = match key.0 {
                    MixKind::Rediscover => rediscover(taste, seed),
                    MixKind::New => new_for_you(taste, seed, week).await,
                    kind => at_this_time(taste, seed, kind).await,
                }?;
                MIXES.lock().ok()?.insert(key, made.clone());
                made
            }
        };
        // Hidden or skipped again and again since then.
        let songs: Vec<Song> = made.0.into_iter().filter(|song| taste.wants(song)).collect();
        (!songs.is_empty()).then_some((Mix { kind: key.0, songs }, made.1))
    }))
    .await;
    let (mixes, reasons): (Vec<Mix>, Vec<Reasons>) = found.into_iter().flatten().unzip();
    (!mixes.is_empty()).then(|| (Row::Mixes(mixes), reasons.into_iter().flatten().collect()))
}

async fn at_this_time(taste: &Taste, seed: u64, kind: MixKind) -> Option<(Vec<Song>, Reasons)> {
    let leaning = |known: &Known| {
        let songs = taste.leanings.iter().find(|(other, _)| *other == kind);
        songs.and_then(|(_, songs)| songs.get(&known.song.id)).copied().unwrap_or(1.0)
    };
    let drawn = taste::draw(taste.songs.iter().take(120), seed, |known| &known.song.id, |known| {
        known.liking.value() * leaning(known).powf(1.5) * known.liking.rested(taste.now)
    });
    let mut known = taste::at_most(3, drawn, |known| artist_of(&known.song));
    known.truncate(24);
    if known.len() < 5 {
        return None;
    }
    let seeds: Vec<Song> = taste::at_most(1, known.iter(), |known| artist_of(&known.song)).into_iter().take(4).map(|known| known.song.clone()).collect();
    let radios = radios(&seeds).await;
    let mut fresh = taste::at_most(2, taste.unknown(&radios), artist_of);
    fresh.truncate(16);
    let mut reasons: Reasons = known
        .iter()
        .map(|known| (known.song.id.clone(), if leaning(known) > 1.2 { at_time(kind).to_owned() } else { taste.why(known) }))
        .collect();
    explain(&mut reasons, &seeds, &radios);
    // Three songs in five are known ones, so the mix feels like home and still brings something new.
    let known: Vec<Song> = known.into_iter().map(|known| known.song.clone()).collect();
    let mut songs = Vec::new();
    let (mut known, mut fresh) = (known.chunks(3), fresh.chunks(2));
    loop {
        let (some, more) = (known.next(), fresh.next());
        if some.is_none() && more.is_none() {
            break;
        }
        songs.extend(some.into_iter().chain(more).flatten().cloned());
    }
    Some((taste::apart(once(songs), artist_of), reasons))
}

fn rediscover(taste: &Taste, seed: u64) -> Option<(Vec<Song>, Reasons)> {
    let forgotten = taste.songs.iter().filter(|known| known.liking.forgotten(taste.now));
    let drawn = taste::draw(forgotten, seed, |known| &known.song.id, |known| known.liking.lasting);
    let mut known = taste::at_most(3, drawn, |known| artist_of(&known.song));
    known.truncate(30);
    if known.len() < 6 {
        return None;
    }
    let reasons = known.iter().map(|known| (known.song.id.clone(), taste.why(known))).collect();
    let songs = once(known.into_iter().map(|known| known.song.clone()).collect());
    Some((taste::apart(songs, artist_of), reasons))
}

async fn new_for_you(taste: &Taste, seed: u64, week: i64) -> Option<(Vec<Song>, Reasons)> {
    let stored = store::setting("new_mix").and_then(|text| serde_json::from_str::<Weekly>(&text).ok());
    if let Some(stored) = stored.filter(|stored| stored.week == week) {
        return Some((stored.songs, stored.reasons));
    }
    let drawn = taste::draw(taste.songs.iter().take(40), seed, |known| &known.song.id, |known| known.liking.value());
    let seeds: Vec<Song> = taste::at_most(1, drawn, |known| artist_of(&known.song)).into_iter().take(8).map(|known| known.song.clone()).collect();
    let radios = radios(&seeds).await;
    // Too few answers, offline for one: asked again next time instead of a thin mix all week.
    if radios.iter().filter(|radio| !radio.is_empty()).count() * 2 < seeds.len() {
        return None;
    }
    let mut songs = taste::at_most(2, taste.unknown(&radios), artist_of);
    songs.truncate(30);
    if songs.len() < 10 {
        return None;
    }
    let mut reasons = Reasons::new();
    explain(&mut reasons, &seeds, &radios);
    reasons.retain(|id, _| songs.iter().any(|song| song.id == *id));
    let mix = Weekly { week, songs: taste::apart(songs, artist_of), reasons };
    store::set_setting("new_mix", &serde_json::to_string(&mix).unwrap_or_default());
    Some((mix.songs, mix.reasons))
}

// ===== YouTube Music, asked about one song or one artist at a time =====

/// Answers kept for a while, so going back to the start page asks nothing again.
type Kept<T> = LazyLock<Mutex<HashMap<String, (Instant, T)>>>;

static RADIOS: Kept<Vec<Song>> = LazyLock::new(Mutex::default);
static ARTISTS: Kept<Page> = LazyLock::new(Mutex::default);

/// A few requests at a time, so opening the start page does not hit YouTube with thirty at once.
static REQUESTS: Semaphore = Semaphore::const_new(8);

async fn ask<T: Clone>(kept: &Kept<T>, id: &str, request: impl Future<Output = Result<T, String>>) -> Option<T> {
    let look = || {
        let kept = kept.lock().ok()?;
        let (at, answer) = kept.get(id)?;
        (at.elapsed() < Duration::from_secs(6 * 3600)).then(|| answer.clone())
    };
    if let Some(answer) = look() {
        return Some(answer);
    }
    let _turn = REQUESTS.acquire().await.ok()?;
    // Two rows often want the same artist; the second finds the answer of the first.
    if let Some(answer) = look() {
        return Some(answer);
    }
    let answer = tokio::time::timeout(Duration::from_secs(6), request).await.ok()?;
    let answer = answer.inspect_err(|error| eprintln!("feed: {error}")).ok()?;
    kept.lock().ok()?.insert(id.to_owned(), (Instant::now(), answer.clone()));
    Some(answer)
}

async fn radio(id: &str) -> Option<Vec<Song>> {
    ask(&RADIOS, id, youtube::radio(id)).await
}

/// For each seed what goes with it, without the seed itself; empty where no answer came.
async fn radios(seeds: &[Song]) -> Vec<Vec<Song>> {
    join_all(seeds.iter().map(|seed| async {
        let mut songs = radio(&seed.id).await.unwrap_or_default();
        songs.retain(|song| song.id != seed.id);
        songs
    }))
    .await
}

pub async fn artist(id: &str) -> Option<Page> {
    ask(&ARTISTS, id, youtube::page(id)).await
}

/// Artists like this one, to pick from.
pub async fn like(id: &str) -> Vec<Artist> {
    let Some(page) = artist(id).await else { return Vec::new() };
    items(&page, Kind::Artist).filter_map(|(_, item)| Artist::of(item)).take(6).collect()
}

impl Artist {
    pub fn of(item: &Item) -> Option<Artist> {
        match item {
            Item::Page { kind: Kind::Artist, id, title, thumb, .. } => Some(Artist { id: id.clone(), name: title.clone(), thumb: thumb.clone() }),
            _ => None,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn song(title: &str, artist: &str) -> Song {
        Song { id: format!("{title}-{artist}"), title: title.into(), artist: artist.into(), ..Song::default() }
    }

    #[test]
    fn a_song_is_there_once_whatever_its_version() {
        let songs = once(vec![song("Yellow", "Coldplay"), song("yellow (Live)", "Coldplay"), song("Yellow", "Jemand")]);
        assert_eq!(songs.len(), 2);
        assert_eq!(songs[0].title, "Yellow");
    }

    #[test]
    fn the_year_is_found_in_what_youtube_writes() {
        assert_eq!(year("Album • 2024"), Some(2024));
        assert_eq!(year("Single"), None);
        assert_eq!(year("12345 Aufrufe"), None);
    }

    #[test]
    fn an_album_gets_its_artists_name() {
        let album = Item::Page { kind: Kind::Album, id: "a".into(), title: "T".into(), subtitle: "Album • 2026".into(), thumb: String::new() };
        assert!(matches!(named(&album, "Coldplay"), Item::Page { subtitle, .. } if subtitle == "Coldplay • 2026"));
    }
}
