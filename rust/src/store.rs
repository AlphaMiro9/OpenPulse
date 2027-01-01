//! What the user keeps: liked songs, own playlists, plays and a few settings, in one SQLite file.

use std::path::PathBuf;
use std::sync::{Mutex, MutexGuard, OnceLock};

use rusqlite::{Connection, OptionalExtension, Result, params};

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

pub fn add_play(song: &Song) -> bool {
    write(|store| store.add_play(song))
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
                 thumb TEXT NOT NULL, length TEXT NOT NULL,
                 liked_at INTEGER, plays INTEGER NOT NULL DEFAULT 0
             );
             CREATE TABLE IF NOT EXISTS playlist (
                 id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL
             );
             CREATE TABLE IF NOT EXISTS playlist_song (
                 id INTEGER PRIMARY KEY AUTOINCREMENT,
                 playlist INTEGER NOT NULL REFERENCES playlist(id) ON DELETE CASCADE,
                 song TEXT NOT NULL REFERENCES song(id)
             );
             CREATE INDEX IF NOT EXISTS playlist_song_playlist ON playlist_song(playlist);
             CREATE TABLE IF NOT EXISTS setting (name TEXT PRIMARY KEY, value TEXT NOT NULL);",
        )?;
        Ok(Self { file })
    }

    /// Makes sure the song has a row. A row that is there keeps its likes and plays.
    fn keep(&self, song: &Song) -> Result<()> {
        self.file.execute(
            "INSERT INTO song (id, title, artist, thumb, length) VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT (id) DO UPDATE SET length = excluded.length WHERE song.length = ''",
            params![song.id, song.title, song.artist, song.thumb, song.length],
        )?;
        Ok(())
    }

    fn songs(&self, rest: &str, values: impl rusqlite::Params) -> Result<Vec<Song>> {
        self.file
            .prepare(&format!("SELECT song.id, song.title, artist, thumb, length FROM song {rest}"))?
            .query_map(values, |row| {
                Ok(Song {
                    id: row.get(0)?,
                    title: row.get(1)?,
                    artist: row.get(2)?,
                    thumb: row.get(3)?,
                    length: row.get(4)?,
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
        // Counted up rather than timed: two hearts in one second keep their order.
        self.file.execute(
            "UPDATE song SET liked_at = CASE WHEN ?2 THEN (SELECT COALESCE(MAX(liked_at), 0) + 1 FROM song) END WHERE id = ?1",
            params![song.id, liked],
        )?;
        Ok(())
    }

    fn most_played(&self) -> Result<Vec<Song>> {
        self.songs("WHERE plays > 0 ORDER BY plays DESC, song.title LIMIT 50", [])
    }

    fn add_play(&self, song: &Song) -> Result<()> {
        self.keep(song)?;
        self.file.execute("UPDATE song SET plays = plays + 1 WHERE id = ?1", [&song.id])?;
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
        store.add_play(&song("a")).unwrap();
        store.add_play(&song("b")).unwrap();
        store.add_play(&song("b")).unwrap();
        assert_eq!(ids(store.most_played().unwrap()), ["b", "a"]);
        assert!(store.is_liked("a").unwrap());
    }
}
