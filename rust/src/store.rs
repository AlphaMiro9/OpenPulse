//! What the user keeps: liked songs, own playlists, plays, videos and the settings, in one SQLite file.

use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::{Mutex, MutexGuard, OnceLock};

use rusqlite::{Connection, OptionalExtension, Result, params};

use crate::taste::Listen;
use crate::videos::{Channel, Video};
use crate::youtube::Song;

#[derive(Debug, Clone, PartialEq)]
pub struct Playlist {
    pub id: i64,
    pub title: String,
    pub count: usize,
    /// The cover of its first song; empty while it has none.
    pub thumb: String,
}

/// Apart from the Kotlin app's folder, so neither app can touch the other's data.
pub fn folder() -> PathBuf {
    if let Some(folder) = std::env::var_os("OPENPULSE_DATA") {
        return folder.into();
    }
    std::env::home_dir().unwrap_or_default().join(".openpulse-rust")
}

fn db() -> MutexGuard<'static, Store> {
    static DB: OnceLock<Mutex<Store>> = OnceLock::new();
    DB.get_or_init(|| {
        let folder = folder();
        std::fs::create_dir_all(&folder).expect("the data folder");
        let file = Connection::open(folder.join("openpulse.db")).expect("the library file");
        Mutex::new(Store::new(file).expect("the library"))
    })
    .lock()
    .unwrap_or_else(|broken| broken.into_inner())
}

/// Reads answer with nothing rather than stop the app when the file cannot be read.
fn read<T: Default>(question: impl FnOnce(&Store) -> Result<T>) -> T {
    question(&db()).unwrap_or_else(|error| {
        eprintln!("library: {error}");
        T::default()
    })
}

fn write(change: impl FnOnce(&mut Store) -> Result<()>) -> bool {
    change(&mut db()).inspect_err(|error| eprintln!("library: {error}")).is_ok()
}

pub fn likes() -> Vec<Song> {
    read(Store::likes)
}

pub fn is_liked(id: &str) -> bool {
    read(|store| store.is_liked(id))
}

pub fn set_liked(song: &Song, liked: bool) -> bool {
    write(|store| store.set_liked(song, liked))
}

pub fn most_played() -> Vec<Song> {
    read(Store::most_played)
}

/// Everything the personal page is worked out from, of the last year.
#[derive(Default)]
pub struct History {
    /// The wall clock, in seconds.
    pub now: i64,
    pub listens: Vec<Listen>,
    pub hearts: Vec<(String, i64)>,
    pub songs: HashMap<String, Song>,
    pub hidden: HashSet<String>,
}

pub fn history() -> History {
    read(Store::history)
}

/// Writes down how long a song has been heard so far. `row` is what the last call for this playing
/// returned; `left` is whether the listener is done with it, so leaving early says something.
pub fn note_listen(row: Option<i64>, song: &Song, heard: f64, length: f64, left: bool) -> Option<i64> {
    if !is_on("listening") {
        return None;
    }
    let mut noted = row;
    write(|store| {
        noted = Some(store.note_listen(row, song, heard, length, left)?);
        Ok(())
    });
    noted
}

/// The year a wall-clock time lies in.
pub fn year_of(at: i64) -> i64 {
    read(|store| store.file.query_row("SELECT CAST(strftime('%Y', ?1, 'unixepoch') AS INTEGER)", [at], |row| row.get(0)))
}

/// A song or an artist that must not be suggested.
pub fn is_hidden(id: &str) -> bool {
    read(|store| store.file.query_row("SELECT EXISTS (SELECT 1 FROM hidden WHERE id = ?1)", [id], |row| row.get(0)))
}

/// `id` is the song's own or its artist's.
pub fn hide(id: &str, song: &Song) -> bool {
    write(|store| store.hide(id, song))
}

pub fn unhide(id: &str) -> bool {
    write(|store| store.file.execute("DELETE FROM hidden WHERE id = ?1", [id]).map(|_| ()))
}

/// What is not suggested: its id and its name.
pub fn hidden() -> Vec<(String, String)> {
    read(Store::hidden)
}

/// The suggestions start from nothing; hearts, playlists and what was heard stay.
pub fn forget_taste() -> bool {
    write(|store| store.forget_taste())
}

/// Every listen goes, and with them the songs that are in no list.
pub fn clear_listens() -> bool {
    write(|store| store.clear_listens())
}

pub fn watch_later() -> Vec<Video> {
    read(|store| store.videos("saved_at"))
}

pub fn watched() -> Vec<Video> {
    read(|store| store.videos("watched_at"))
}

pub fn video(id: &str) -> Option<Video> {
    read(|store| store.video(id))
}

pub fn is_saved(id: &str) -> bool {
    read(|store| store.file.query_row("SELECT EXISTS (SELECT 1 FROM video WHERE id = ?1 AND saved_at IS NOT NULL)", [id], |row| row.get(0)))
}

pub fn save_video(video: &Video, saved: bool) -> bool {
    write(|store| store.mark_video(video, "saved_at", saved))
}

pub fn watch(video: &Video) -> bool {
    is_on("listening") && write(|store| store.mark_video(video, "watched_at", true))
}

pub fn clear_watched() -> bool {
    write(|store| store.file.execute_batch("UPDATE video SET watched_at = NULL; DELETE FROM video WHERE saved_at IS NULL"))
}

pub fn channels() -> Vec<Channel> {
    read(Store::channels)
}

pub fn follow(channel: &Channel, follow: bool) -> bool {
    write(|store| store.follow(channel, follow))
}

pub fn playlists() -> Vec<Playlist> {
    read(Store::playlists)
}

pub fn playlist_songs(id: i64) -> Vec<Song> {
    read(|store| store.playlist_songs(id))
}

pub fn create_playlist(title: &str) -> bool {
    write(|store| store.create_playlist(title).map(|_| ()))
}

pub fn rename_playlist(id: i64, title: &str) -> bool {
    write(|store| store.rename_playlist(id, title))
}

pub fn delete_playlist(id: i64) -> bool {
    write(|store| store.delete_playlist(id))
}

pub fn add_to_playlist(id: i64, song: &Song) -> bool {
    write(|store| store.add_to_playlist(id, song))
}

/// Takes out the song at `index`, and only that copy of it.
pub fn remove_from_playlist(id: i64, index: usize) -> bool {
    write(|store| store.remove_from_playlist(id, index))
}

pub fn setting(name: &str) -> Option<String> {
    read(|store| store.setting(name))
}

pub fn set_setting(name: &str, value: &str) -> bool {
    write(|store| store.set_setting(name, value))
}

/// A switch of the settings; all of them are on until turned off.
pub fn is_on(name: &str) -> bool {
    setting(name).as_deref() != Some("off")
}

/// The size of a file, or of all files in a folder, in bytes.
pub fn size(path: &std::path::Path) -> u64 {
    let Ok(about) = path.metadata() else { return 0 };
    if !about.is_dir() {
        return about.len();
    }
    path.read_dir().into_iter().flatten().flatten().map(|entry| size(&entry.path())).sum()
}

/// Back to what it is without the user's choice.
pub fn unset(name: &str) -> bool {
    write(|store| store.file.execute("DELETE FROM setting WHERE name = ?1", [name]).map(|_| ()))
}

struct Store {
    file: Connection,
}

impl Store {
    fn new(file: Connection) -> Result<Self> {
        file.execute_batch(
            "PRAGMA journal_mode = WAL;
             PRAGMA foreign_keys = ON;
             CREATE TABLE IF NOT EXISTS song (
                 id TEXT PRIMARY KEY, title TEXT NOT NULL, artist TEXT NOT NULL,
                 thumb TEXT NOT NULL, length TEXT NOT NULL, artist_id TEXT NOT NULL,
                 liked_at INTEGER
             );
             CREATE TABLE IF NOT EXISTS listen (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 song TEXT NOT NULL REFERENCES song(id), at INTEGER NOT NULL,
                 heard REAL NOT NULL, length REAL NOT NULL, done INTEGER NOT NULL
             );
             CREATE INDEX IF NOT EXISTS listen_song ON listen(song);
             CREATE TABLE IF NOT EXISTS hidden (id TEXT PRIMARY KEY);
             CREATE TABLE IF NOT EXISTS playlist (
                 id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL
             );
             CREATE TABLE IF NOT EXISTS playlist_song (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 playlist INTEGER NOT NULL REFERENCES playlist(id) ON DELETE CASCADE,
                 song TEXT NOT NULL REFERENCES song(id)
             );
             CREATE INDEX IF NOT EXISTS playlist_song_playlist ON playlist_song(playlist);
             CREATE TABLE IF NOT EXISTS video (
                 id TEXT PRIMARY KEY, title TEXT NOT NULL, channel TEXT NOT NULL,
                 channel_id TEXT NOT NULL, face TEXT NOT NULL, length INTEGER NOT NULL,
                 views INTEGER, at INTEGER, saved_at INTEGER, watched_at INTEGER
             );
             CREATE TABLE IF NOT EXISTS channel (
                 id TEXT PRIMARY KEY, name TEXT NOT NULL, face TEXT NOT NULL
             );
             CREATE TABLE IF NOT EXISTS setting (name TEXT PRIMARY KEY, value TEXT NOT NULL);",
        )?;
        Ok(Self { file })
    }

    /// Makes sure the song has a row. A row that is there keeps its heart, and gains what it lacked.
    fn keep(&self, song: &Song) -> Result<()> {
        self.file.execute(
            "INSERT INTO song (id, title, artist, thumb, length, artist_id) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
             ON CONFLICT (id) DO UPDATE SET
                 length = CASE WHEN song.length = '' THEN excluded.length ELSE song.length END,
                 artist_id = CASE WHEN song.artist_id = '' THEN excluded.artist_id ELSE song.artist_id END",
            params![song.id, song.title, song.artist, song.thumb, song.length, song.artist_id],
        )?;
        Ok(())
    }

    fn songs(&self, rest: &str, values: impl rusqlite::Params) -> Result<Vec<Song>> {
        self.file
            .prepare(&format!("SELECT song.id, song.title, artist, thumb, song.length, artist_id FROM song {rest}"))?
            .query_map(values, |row| {
                Ok(Song {
                    id: row.get(0)?,
                    title: row.get(1)?,
                    artist: row.get(2)?,
                    thumb: row.get(3)?,
                    length: row.get(4)?,
                    artist_id: row.get(5)?,
                    video: false,
                })
            })?
            .collect()
    }

    fn likes(&self) -> Result<Vec<Song>> {
        self.songs("WHERE liked_at IS NOT NULL ORDER BY liked_at DESC", [])
    }

    fn is_liked(&self, id: &str) -> Result<bool> {
        self.file
            .query_row("SELECT 1 FROM song WHERE id = ?1 AND liked_at IS NOT NULL", [id], |_| Ok(()))
            .optional()
            .map(|found| found.is_some())
    }

    fn set_liked(&self, song: &Song, liked: bool) -> Result<()> {
        self.keep(song)?;
        // Two hearts in one second still keep their order.
        self.file.execute(
            "UPDATE song SET liked_at = CASE WHEN ?2 THEN (SELECT MAX(?3, COALESCE(MAX(liked_at), 0) + 1) FROM song) END WHERE id = ?1",
            params![song.id, liked, self.now()?],
        )?;
        Ok(())
    }

    /// The wall clock: what the user's own clock shows, as seconds.
    fn now(&self) -> Result<i64> {
        self.file.query_row("SELECT CAST(strftime('%s', 'now', 'localtime') AS INTEGER)", [], |row| row.get(0))
    }

    /// A play counts from half a minute on, or from half of a short song.
    fn most_played(&self) -> Result<Vec<Song>> {
        self.songs(
            "JOIN (SELECT song, COUNT(*) AS plays FROM listen WHERE heard >= MIN(30, length / 2) GROUP BY song) ON song = song.id
             ORDER BY plays DESC, song.title LIMIT 50",
            [],
        )
    }

    fn note_listen(&self, row: Option<i64>, song: &Song, heard: f64, length: f64, left: bool) -> Result<i64> {
        if let Some(row) = row {
            self.file.execute("UPDATE listen SET heard = ?2, length = ?3, done = ?4 WHERE id = ?1", params![row, heard, length, left])?;
            return Ok(row);
        }
        self.keep(song)?;
        self.file.execute(
            "INSERT INTO listen (song, at, heard, length, done) VALUES (?1, ?2, ?3, ?4, ?5)",
            params![song.id, self.now()? - heard as i64, heard, length, left],
        )?;
        Ok(self.file.last_insert_rowid())
    }

    fn history(&self) -> Result<History> {
        let now = self.now()?;
        // Nothing from before the suggestions were last reset.
        let reset = self.setting("taste_from")?.and_then(|text| text.parse().ok()).unwrap_or(0);
        // Closing the app in the middle of a song is no verdict on it, so that one counts only from half on.
        let listens = self
            .file
            .prepare("SELECT song, at, heard, length FROM listen WHERE at > ?1 AND (done OR heard * 2 >= length)")?
            .query_map([reset.max(now - 365 * 86400)], |row| {
                Ok(Listen { song: row.get(0)?, at: row.get(1)?, heard: row.get(2)?, length: row.get(3)? })
            })?
            .collect::<Result<_>>()?;
        let hearts = self
            .file
            .prepare("SELECT id, liked_at FROM song WHERE liked_at > ?1")?
            .query_map([reset], |row| Ok((row.get(0)?, row.get(1)?)))?
            .collect::<Result<_>>()?;
        let hidden = self.file.prepare("SELECT id FROM hidden")?.query_map([], |row| row.get(0))?.collect::<Result<_>>()?;
        let songs = self.songs("", [])?.into_iter().map(|song| (song.id.clone(), song)).collect();
        Ok(History { now, listens, hearts, songs, hidden })
    }

    fn hide(&self, id: &str, song: &Song) -> Result<()> {
        // Its row is where the name comes from later.
        self.keep(song)?;
        self.file.execute("INSERT OR IGNORE INTO hidden VALUES (?1)", [id])?;
        Ok(())
    }

    fn hidden(&self) -> Result<Vec<(String, String)>> {
        self.file
            .prepare(
                "SELECT id, COALESCE((SELECT title FROM song WHERE song.id = hidden.id),
                                     (SELECT artist FROM song WHERE artist_id = hidden.id LIMIT 1), 'Unbekannt')
                 FROM hidden ORDER BY hidden.rowid DESC",
            )?
            .query_map([], |row| Ok((row.get(0)?, row.get(1)?)))?
            .collect()
    }

    fn forget_taste(&mut self) -> Result<()> {
        let now = self.now()?;
        let change = self.file.transaction()?;
        change.execute_batch("DELETE FROM hidden; DELETE FROM setting WHERE name IN ('artists', 'new_mix')")?;
        change.execute("INSERT OR REPLACE INTO setting VALUES ('taste_from', ?1)", [now.to_string()])?;
        change.commit()
    }

    fn clear_listens(&mut self) -> Result<()> {
        let change = self.file.transaction()?;
        change.execute_batch(
            "DELETE FROM listen;
             DELETE FROM song WHERE liked_at IS NULL
                 AND id NOT IN (SELECT song FROM playlist_song)
                 AND id NOT IN (SELECT id FROM hidden)
                 AND artist_id NOT IN (SELECT id FROM hidden);",
        )?;
        change.commit()
    }

    /// The videos with a time in this column, the latest first.
    fn videos(&self, column: &str) -> Result<Vec<Video>> {
        self.file
            .prepare(&format!("SELECT {VIDEO} FROM video WHERE {column} IS NOT NULL ORDER BY {column} DESC LIMIT 500"))?
            .query_map([], read_video)?
            .collect()
    }

    fn video(&self, id: &str) -> Result<Option<Video>> {
        self.file.query_row(&format!("SELECT {VIDEO} FROM video WHERE id = ?1"), [id], read_video).optional()
    }

    fn mark_video(&self, video: &Video, column: &str, on: bool) -> Result<()> {
        self.file.execute(
            "INSERT INTO video (id, title, channel, channel_id, face, length, views, at) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)
             ON CONFLICT (id) DO UPDATE SET views = COALESCE(excluded.views, views), length = MAX(excluded.length, length)",
            params![video.id, video.title, video.channel.name, video.channel.id, video.channel.face, video.length, video.views, video.at],
        )?;
        // Two in one second still keep their order.
        self.file.execute(
            &format!("UPDATE video SET {column} = CASE WHEN ?2 THEN (SELECT MAX(?3, COALESCE(MAX({column}), 0) + 1) FROM video) END WHERE id = ?1"),
            params![video.id, on, self.now()?],
        )?;
        self.file.execute("DELETE FROM video WHERE saved_at IS NULL AND watched_at IS NULL", [])?;
        Ok(())
    }

    fn channels(&self) -> Result<Vec<Channel>> {
        self.file
            .prepare("SELECT id, name, face FROM channel ORDER BY name COLLATE NOCASE")?
            .query_map([], |row| Ok(Channel { id: row.get(0)?, name: row.get(1)?, face: row.get(2)? }))?
            .collect()
    }

    fn follow(&self, channel: &Channel, follow: bool) -> Result<()> {
        if follow {
            self.file.execute("INSERT OR REPLACE INTO channel VALUES (?1, ?2, ?3)", [&channel.id, &channel.name, &channel.face])?;
        } else {
            self.file.execute("DELETE FROM channel WHERE id = ?1", [&channel.id])?;
        }
        Ok(())
    }

    fn playlists(&self) -> Result<Vec<Playlist>> {
        self.file
            .prepare(
                "SELECT id, title,
                        (SELECT COUNT(*) FROM playlist_song WHERE playlist = playlist.id),
                        COALESCE((SELECT thumb FROM playlist_song JOIN song ON song.id = song
                                  WHERE playlist = playlist.id ORDER BY playlist_song.id LIMIT 1), '')
                 FROM playlist ORDER BY id DESC",
            )?
            .query_map([], |row| {
                Ok(Playlist {
                    id: row.get(0)?,
                    title: row.get(1)?,
                    count: row.get::<_, i64>(2)? as usize,
                    thumb: row.get(3)?,
                })
            })?
            .collect()
    }

    fn playlist_songs(&self, id: i64) -> Result<Vec<Song>> {
        self.songs("JOIN playlist_song ON song.id = song WHERE playlist = ?1 ORDER BY playlist_song.id", [id])
    }

    fn create_playlist(&self, title: &str) -> Result<i64> {
        self.file.execute("INSERT INTO playlist (title) VALUES (?1)", [title])?;
        Ok(self.file.last_insert_rowid())
    }

    fn rename_playlist(&self, id: i64, title: &str) -> Result<()> {
        self.file.execute("UPDATE playlist SET title = ?2 WHERE id = ?1", params![id, title])?;
        Ok(())
    }

    fn delete_playlist(&self, id: i64) -> Result<()> {
        self.file.execute("DELETE FROM playlist WHERE id = ?1", [id])?;
        Ok(())
    }

    fn add_to_playlist(&self, id: i64, song: &Song) -> Result<()> {
        self.keep(song)?;
        self.file
            .execute("INSERT INTO playlist_song (playlist, song) VALUES (?1, ?2)", params![id, song.id])?;
        Ok(())
    }

    fn remove_from_playlist(&self, id: i64, index: usize) -> Result<()> {
        self.file.execute(
            "DELETE FROM playlist_song WHERE id =
                 (SELECT id FROM playlist_song WHERE playlist = ?1 ORDER BY id LIMIT 1 OFFSET ?2)",
            params![id, index as i64],
        )?;
        Ok(())
    }

    fn setting(&self, name: &str) -> Result<Option<String>> {
        self.file
            .query_row("SELECT value FROM setting WHERE name = ?1", [name], |row| row.get(0))
            .optional()
    }

    fn set_setting(&self, name: &str, value: &str) -> Result<()> {
        self.file.execute(
            "INSERT INTO setting (name, value) VALUES (?1, ?2) ON CONFLICT (name) DO UPDATE SET value = excluded.value",
            [name, value],
        )?;
        Ok(())
    }
}

const VIDEO: &str = "id, title, channel, channel_id, face, length, views, at";

fn read_video(row: &rusqlite::Row) -> Result<Video> {
    Ok(Video {
        id: row.get(0)?,
        title: row.get(1)?,
        channel: Channel { name: row.get(2)?, id: row.get(3)?, face: row.get(4)? },
        length: row.get(5)?,
        views: row.get(6)?,
        at: row.get(7)?,
        live: false,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn store() -> Store {
        Store::new(Connection::open_in_memory().unwrap()).unwrap()
    }

    fn song(id: &str) -> Song {
        Song { id: id.into(), title: id.to_uppercase(), ..Song::default() }
    }

    fn ids(songs: Vec<Song>) -> Vec<String> {
        songs.into_iter().map(|song| song.id).collect()
    }

    #[test]
    fn the_newest_heart_comes_first_and_can_be_taken_back() {
        let store = store();
        for id in ["a", "b", "c"] {
            store.set_liked(&song(id), true).unwrap();
        }
        store.set_liked(&song("b"), false).unwrap();
        assert_eq!(ids(store.likes().unwrap()), ["c", "a"]);
        assert!(!store.is_liked("b").unwrap());
    }

    #[test]
    fn a_song_can_be_in_a_playlist_twice_and_one_copy_goes_alone() {
        let store = store();
        let list = store.create_playlist("Mix").unwrap();
        for id in ["a", "b", "a"] {
            store.add_to_playlist(list, &song(id)).unwrap();
        }
        store.remove_from_playlist(list, 0).unwrap();
        assert_eq!(ids(store.playlist_songs(list).unwrap()), ["b", "a"]);
        assert_eq!(store.playlists().unwrap()[0].count, 2);
    }

    #[test]
    fn deleting_a_playlist_keeps_its_songs_hearts() {
        let store = store();
        let list = store.create_playlist("Mix").unwrap();
        store.add_to_playlist(list, &song("a")).unwrap();
        store.set_liked(&song("a"), true).unwrap();
        store.delete_playlist(list).unwrap();
        assert!(store.playlists().unwrap().is_empty());
        assert_eq!(ids(store.likes().unwrap()), ["a"]);
    }

    #[test]
    fn plays_are_counted_and_playing_does_not_touch_the_heart() {
        let store = store();
        store.set_liked(&song("a"), true).unwrap();
        for (id, heard) in [("a", 200.0), ("b", 200.0), ("b", 31.0), ("c", 5.0)] {
            store.note_listen(None, &song(id), heard, 200.0, true).unwrap();
        }
        assert_eq!(ids(store.most_played().unwrap()), ["b", "a"]);
        assert!(store.is_liked("a").unwrap());
    }

    #[test]
    fn a_reset_forgets_the_taste_and_keeps_the_library() {
        let mut store = store();
        store.set_liked(&song("a"), true).unwrap();
        store.note_listen(None, &song("a"), 200.0, 200.0, true).unwrap();
        store.hide("b", &song("b")).unwrap();
        assert_eq!(store.hidden().unwrap(), [("b".to_owned(), "B".to_owned())]);
        store.forget_taste().unwrap();
        let history = store.history().unwrap();
        assert!(history.listens.is_empty() && history.hidden.is_empty());
        assert_eq!(ids(store.likes().unwrap()), ["a"]);
        assert_eq!(ids(store.most_played().unwrap()), ["a"]);
    }

    #[test]
    fn clearing_what_was_heard_keeps_hearts_playlists_and_hidden_names() {
        let mut store = store();
        let list = store.create_playlist("Mix").unwrap();
        store.add_to_playlist(list, &song("a")).unwrap();
        store.set_liked(&song("b"), true).unwrap();
        store.hide("c", &song("c")).unwrap();
        for id in ["a", "b", "c", "d"] {
            store.note_listen(None, &song(id), 200.0, 200.0, true).unwrap();
        }
        store.clear_listens().unwrap();
        assert!(store.most_played().unwrap().is_empty());
        let mut left: Vec<String> = store.history().unwrap().songs.into_keys().collect();
        left.sort();
        assert_eq!(left, ["a", "b", "c"]);
    }

    #[test]
    fn a_video_is_kept_while_it_is_saved_or_watched() {
        let store = store();
        let video = |id: &str| Video { id: id.into(), ..Video::default() };
        store.mark_video(&video("a"), "saved_at", true).unwrap();
        store.mark_video(&video("a"), "watched_at", true).unwrap();
        store.mark_video(&video("b"), "watched_at", true).unwrap();
        store.mark_video(&video("a"), "watched_at", true).unwrap();
        let ids = |column| store.videos(column).unwrap().into_iter().map(|video| video.id).collect::<Vec<_>>();
        assert_eq!(ids("watched_at"), ["a", "b"]);
        store.mark_video(&video("a"), "saved_at", false).unwrap();
        assert!(ids("saved_at").is_empty());
        assert_eq!(ids("watched_at"), ["a", "b"]);
        store.mark_video(&video("a"), "watched_at", false).unwrap();
        assert!(store.video("a").unwrap().is_none());
    }

    #[test]
    fn one_playing_is_one_row_and_closing_the_app_is_no_skip() {
        let store = store();
        let row = store.note_listen(None, &song("a"), 10.0, 200.0, false).unwrap();
        assert!(store.history().unwrap().listens.is_empty());
        assert_eq!(store.note_listen(Some(row), &song("a"), 20.0, 200.0, true).unwrap(), row);
        let history = store.history().unwrap();
        assert_eq!(history.listens.len(), 1);
        assert_eq!(history.listens[0].heard, 20.0);
        assert!(history.songs.contains_key("a"));
    }

    #[test]
    fn a_song_gains_the_artist_it_lacked() {
        let store = store();
        store.set_liked(&song("a"), true).unwrap();
        store.keep(&Song { artist_id: "UC1".into(), ..song("a") }).unwrap();
        assert_eq!(store.likes().unwrap()[0].artist_id, "UC1");
    }
}
