//! Playback. The sound itself comes from the web view's audio element; everything that decides what
//! plays, and when, is here. One task owns it all: the interface only sends [Command]s.

use std::future::pending;
use std::pin::Pin;

use dioxus::document::{self, Eval};
use dioxus::prelude::*;
use futures_util::StreamExt;
use serde::{Deserialize, Serialize};

use crate::store;
use crate::youtube::{self, Picture, Song, Stream};

#[derive(Debug, Clone, Copy, PartialEq, Default, Serialize, Deserialize)]
pub enum Repeat {
    #[default]
    Off,
    All,
    One,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Status {
    Loading,
    Playing,
    Paused,
}

pub enum Command {
    /// These songs, from this one on.
    Play(Vec<Song>, usize),
    /// This song, then others that go with it.
    Radio(Song),
    Shuffled(Vec<Song>),
    Next(Song),
    Enqueue(Song),
    Jump(usize),
    Remove(usize),
    Toggle,
    Skip,
    Back,
    Shuffle,
    Repeat,
    /// To this second.
    Seek(f64),
    Volume(f64),
    /// How fast, 1.0 being normal. Only videos have it.
    Speed(f64),
    /// A setting of the sound was changed.
    Settings,
    Close,
    Heard(Event),
}

/// What the audio element reports: its name, the second it is at, and the length.
#[derive(Debug, Deserialize)]
pub struct Event(String, f64, f64);

/// What the interface shows. Only the player task writes it.
#[derive(Clone, Copy, PartialEq)]
pub struct Player {
    pub queue: Signal<Vec<Song>>,
    pub at: Signal<usize>,
    pub status: Signal<Status>,
    /// The second it is at, and how many there are (0 until known).
    pub time: Signal<(f64, f64)>,
    pub shuffle: Signal<bool>,
    pub repeat: Signal<Repeat>,
    pub volume: Signal<f64>,
    pub speed: Signal<f64>,
    /// The sizes the video that plays comes in, the largest first; empty for music.
    pub pictures: Signal<Vec<Picture>>,
    pub problem: Signal<Option<String>>,
    pub tell: Coroutine<Command>,
}

impl Player {
    pub fn song(&self) -> Option<Song> {
        self.queue.read().get((self.at)()).cloned()
    }

    pub fn is_current(&self, id: &str) -> bool {
        self.queue.read().get((self.at)()).is_some_and(|song| song.id == id)
    }
}

/// What is left where it was when the app closes.
#[derive(Serialize, Deserialize)]
struct Resume {
    queue: Vec<Song>,
    at: usize,
    second: f64,
    length: f64,
}

const AUDIO: &str = r#"
const audio = window.openpulse = new Audio();
audio.preload = 'auto';
// A video is a muted picture that follows the sound. Where the picture has to load, the sound waits for it.
let held = false;
const follow = () => {
    const picture = document.getElementById('picture');
    const gone = !picture || !picture.getAttribute('src') || picture.error || document.hidden;
    if (held && (gone || (picture.readyState > 2 && !picture.seeking))) {
        held = false;
        audio.play().catch(() => {});
    }
    if (gone) return;
    const off = picture.currentTime - audio.currentTime;
    if (audio.paused) {
        if (!held) picture.pause();
        if (Math.abs(off) > 0.05 && !picture.seeking) picture.currentTime = audio.currentTime;
        return;
    }
    if (picture.paused) picture.play().catch(() => {});
    if (picture.seeking) return;
    if (picture.readyState < 3) {
        held = true;
        audio.pause();
    } else if (Math.abs(off) > 0.5) {
        picture.currentTime = audio.currentTime;
    } else {
        // Small steps nobody sees, instead of a jump.
        picture.playbackRate = audio.playbackRate * (Math.abs(off) < 0.03 ? 1 : 1 - off / 2);
    }
};
setInterval(follow, 200);
for (const event of ['play', 'pause', 'seeking', 'ratechange']) audio.addEventListener(event, follow);
// The controls over a video go once the mouse has been still for three seconds.
let still, place;
const wake = event => {
    // The web view also tells of a move when only the page under the mouse has changed.
    if (event.type === 'mousemove') {
        const now = event.screenX + ' ' + event.screenY;
        if (now === place) return;
        place = now;
    }
    const screen = document.querySelector('.screen');
    clearTimeout(still);
    if (!screen) return;
    screen.removeAttribute('data-idle');
    still = setTimeout(() => screen.setAttribute('data-idle', ''), 3000);
};
for (const event of ['mousemove', 'click', 'keydown', 'wheel']) window.addEventListener(event, wake, true);
audio.addEventListener('playing', wake);
const say = name => dioxus.send([name, audio.currentTime || 0, isFinite(audio.duration) ? audio.duration : 0]);
audio.ontimeupdate = () => say('time');
audio.onplaying = () => say('playing');
audio.onwaiting = () => say('waiting');
audio.onpause = () => { if (!audio.ended) say(held ? 'waiting' : 'paused'); };
audio.onended = () => say('ended');
audio.onerror = () => { if (audio.getAttribute('src')) say('error'); };
const keys = navigator.mediaSession;
keys.setActionHandler('play', () => say('toggle'));
keys.setActionHandler('pause', () => say('toggle'));
keys.setActionHandler('nexttrack', () => say('next'));
keys.setActionHandler('previoustrack', () => say('previous'));
await new Promise(() => {});
"#;

pub fn use_player() -> Player {
    let mut queue = use_signal(Vec::new);
    let mut at = use_signal(|| 0);
    let status = use_signal(|| Status::Paused);
    let mut time = use_signal(|| (0.0, 0.0));
    let kept = |name| store::is_on("modes").then(|| store::setting(name)).flatten();
    let shuffle = use_signal(|| kept("shuffle").is_some_and(|on| on == "true"));
    let repeat = use_signal(|| kept("repeat").and_then(|text| serde_json::from_str(&text).ok()).unwrap_or_default());
    let volume = use_signal(|| store::setting("volume").and_then(|text| text.parse().ok()).unwrap_or(1.0));
    let speed = use_signal(|| 1.0);
    let pictures = use_signal(Vec::new);
    let problem = use_signal(|| None);

    // Shown paused where it stopped; nothing is asked of YouTube until the user presses play.
    use_hook(|| {
        let left = store::setting("resume").and_then(|text| serde_json::from_str::<Resume>(&text).ok());
        if let Some(left) = left.filter(|left| left.at < left.queue.len()) {
            time.set((left.second, left.length));
            at.set(left.at);
            queue.set(left.queue);
        }
    });

    let tell = use_coroutine(move |commands: UnboundedReceiver<Command>| {
        Engine { queue, at, status, time, shuffle, repeat, volume, speed, pictures, problem, order: Vec::new(), loading: None, loaded: None, gain: 1.0, saved: 0.0, listening: None }.run(commands)
    });
    use_future(move || async move {
        let mut audio: Eval = document::eval(AUDIO);
        while let Ok(event) = audio.recv::<Event>().await {
            tell.send(Command::Heard(event));
        }
    });
    Player { queue, at, status, time, shuffle, repeat, volume, speed, pictures, problem, tell }
}

enum Arrived {
    Stream { id: String, attempt: usize, from: f64, answer: Option<Result<Stream, String>> },
    Radio { id: String, songs: Result<Vec<Song>, String> },
}

type Waiting = Pin<Box<dyn Future<Output = Arrived>>>;

struct Engine {
    queue: Signal<Vec<Song>>,
    at: Signal<usize>,
    status: Signal<Status>,
    time: Signal<(f64, f64)>,
    shuffle: Signal<bool>,
    repeat: Signal<Repeat>,
    volume: Signal<f64>,
    speed: Signal<f64>,
    pictures: Signal<Vec<Picture>>,
    problem: Signal<Option<String>>,
    /// The queue's songs as they were before shuffling.
    order: Vec<Song>,
    /// Asked of YouTube. A newer request takes its place, so skipping fast leaves only the last one.
    loading: Option<Waiting>,
    /// The song in the audio element, and which client its address came from.
    loaded: Option<(String, usize)>,
    gain: f64,
    /// The second last written to the library file.
    saved: f64,
    listening: Option<Listening>,
}

/// How much of the song that plays has really been heard, jumps left out.
struct Listening {
    song: Song,
    heard: f64,
    last: f64,
    row: Option<i64>,
}

impl Engine {
    async fn run(mut self, mut commands: UnboundedReceiver<Command>) {
        loop {
            let waiting = async {
                match self.loading.as_mut() {
                    Some(answer) => answer.await,
                    None => pending().await,
                }
            };
            tokio::select! {
                command = commands.next() => match command {
                    Some(command) => self.obey(command),
                    None => return,
                },
                arrived = waiting => {
                    self.loading = None;
                    self.arrived(arrived);
                }
            }
        }
    }

    fn obey(&mut self, command: Command) {
        match command {
            Command::Play(songs, index) => self.start(songs, index),
            Command::Radio(song) => {
                self.start(vec![song], 0);
            }
            Command::Shuffled(songs) => {
                let index = random_below(songs.len());
                self.shuffle.set(true);
                store::set_setting("shuffle", "true");
                self.start(songs, index);
            }
            Command::Next(song) => {
                let next = (self.at.cloned() + 1).min(self.queue.len());
                self.queue.write().insert(next, song.clone());
                self.order.push(song);
                self.save();
            }
            Command::Enqueue(song) => {
                self.queue.write().push(song.clone());
                self.order.push(song);
                self.save();
            }
            Command::Jump(index) => self.go(index),
            Command::Remove(index) => self.remove(index),
            Command::Toggle => self.toggle(),
            Command::Skip => self.skip(false),
            Command::Back => self.back(),
            Command::Shuffle => self.set_shuffle(!self.shuffle.cloned()),
            Command::Repeat => {
                let next = match self.repeat.cloned() {
                    Repeat::Off => Repeat::All,
                    Repeat::All => Repeat::One,
                    Repeat::One => Repeat::Off,
                };
                self.repeat.set(next);
                store::set_setting("repeat", &serde_json::to_string(&next).unwrap_or_default());
            }
            Command::Seek(second) => {
                let length = self.time.cloned().1;
                self.time.set((second, length));
                if self.loaded.is_some() {
                    js(&format!("window.openpulse.currentTime = {second}"));
                }
                self.save();
            }
            Command::Volume(volume) => {
                self.volume.set(volume.clamp(0.0, 1.0));
                self.apply_volume();
                store::set_setting("volume", &self.volume.cloned().to_string());
            }
            Command::Speed(speed) => {
                self.speed.set(speed);
                self.apply_speed();
            }
            Command::Settings => self.apply_volume(),
            Command::Close => {
                self.stop();
                self.queue.write().clear();
                self.at.set(0);
                self.save();
            }
            Command::Heard(event) => self.heard(event),
        }
    }

    fn start(&mut self, songs: Vec<Song>, index: usize) {
        if index >= songs.len() {
            return;
        }
        self.leave();
        self.order = songs.clone();
        self.queue.set(songs);
        self.at.set(index);
        if self.shuffle.cloned() {
            self.mix();
        }
        self.load(0, 0.0);
    }

    fn go(&mut self, index: usize) {
        if index < self.queue.len() {
            self.leave();
            self.at.set(index);
            self.load(0, 0.0);
        }
    }

    fn load(&mut self, attempt: usize, from: f64) {
        let Some(song) = self.current() else { return };
        js("window.openpulse.pause(); window.openpulse.removeAttribute('src')");
        self.loaded = None;
        self.pictures.set(Vec::new());
        if !song.video {
            self.speed.set(1.0);
        }
        self.problem.set(None);
        self.status.set(Status::Loading);
        self.time.set((from, seconds(&song.length)));
        self.announce(&song);
        self.save();
        self.loading = Some(Box::pin(async move {
            let answer = youtube::stream(&song.id, attempt).await;
            Arrived::Stream { id: song.id, attempt, from, answer }
        }));
    }

    fn arrived(&mut self, arrived: Arrived) {
        match arrived {
            Arrived::Stream { id, attempt, from, answer } => match answer {
                Some(Ok(stream)) => {
                    self.gain = stream.gain;
                    self.loaded = Some((id.clone(), attempt));
                    self.apply_volume();
                    self.apply_speed();
                    if self.current().is_some_and(|song| song.video) {
                        self.pictures.set(stream.pictures);
                    }
                    let url = serde_json::to_string(&stream.url).unwrap_or_default();
                    js(&format!("const a = window.openpulse; a.src = {url}; a.currentTime = {from}; a.play().catch(() => {{}})"));
                    // A song played alone goes on with others like it.
                    if self.queue.len() == 1 && self.current().is_some_and(|song| !song.video) {
                        self.loading = Some(Box::pin(async move {
                            let songs = youtube::radio(&id).await;
                            Arrived::Radio { id, songs }
                        }));
                    }
                }
                Some(Err(reason)) => {
                    // The other client may still be given the song.
                    if attempt == 0 { self.load(1, from) } else { self.fail(reason) }
                }
                None => self.fail("Dieses Lied lässt sich nicht abspielen".to_owned()),
            },
            Arrived::Radio { id, songs } => {
                if self.queue.len() != 1 || self.current().is_none_or(|song| song.id != id) {
                    return;
                }
                let songs: Vec<Song> = songs.unwrap_or_default().into_iter().filter(|song| song.id != id).collect();
                self.order.extend(songs.iter().cloned());
                self.queue.write().extend(songs);
                self.save();
            }
        }
    }

    fn fail(&mut self, reason: String) {
        self.status.set(Status::Paused);
        self.problem.set(Some(reason));
    }

    fn heard(&mut self, Event(name, second, length): Event) {
        match name.as_str() {
            "next" => return self.skip(false),
            "previous" => return self.back(),
            "toggle" => return self.toggle(),
            _ => {}
        }
        // Left over from the song before.
        let Some((id, attempt)) = self.loaded.clone() else { return };
        match name.as_str() {
            "time" => {
                let known = if length > 0.0 { length } else { self.time.cloned().1 };
                self.time.set((second, known));
                if let Some(listening) = &mut self.listening {
                    let step = second - listening.last;
                    if (0.0..2.0).contains(&step) {
                        listening.heard += step;
                    }
                    listening.last = second;
                }
                if (second - self.saved).abs() >= 10.0 {
                    self.save();
                }
            }
            "playing" => {
                if self.listening.is_none()
                    && let Some(song) = self.current().filter(|song| !song.video)
                {
                    self.listening = Some(Listening { song, heard: 0.0, last: second, row: None });
                }
                self.status.set(Status::Playing);
            }
            "waiting" => self.status.set(Status::Loading),
            "paused" => {
                self.status.set(Status::Paused);
                self.save();
            }
            "ended" => {
                // It ran out, so however little was heard after a jump, it was not skipped.
                self.note(false);
                self.listening = None;
                self.skip(true);
            }
            "error" => {
                eprintln!("player: {id} stopped at {second} s, client {attempt}");
                if attempt == 0 {
                    self.load(1, second);
                } else {
                    self.loaded = None;
                    self.fail("Dieses Lied lässt sich gerade nicht abspielen".to_owned());
                }
            }
            _ => {}
        }
    }

    fn toggle(&mut self) {
        match (self.status.cloned(), &self.loaded) {
            (Status::Playing, _) => js("window.openpulse.pause()"),
            (_, Some(_)) => js("window.openpulse.play().catch(() => {})"),
            (Status::Loading, None) => {
                self.loading = None;
                self.status.set(Status::Paused);
            }
            (_, None) => self.load(0, self.time.cloned().0),
        }
    }

    /// To the next song; `ended` when the song ran out rather than being skipped.
    fn skip(&mut self, ended: bool) {
        let repeat = self.repeat.cloned();
        if ended && repeat == Repeat::One {
            return js("window.openpulse.currentTime = 0; window.openpulse.play().catch(() => {})");
        }
        let next = self.at.cloned() + 1;
        if next < self.queue.len() {
            self.go(next);
        } else if repeat == Repeat::All {
            self.go(0);
        } else if ended {
            self.stop();
        }
    }

    fn back(&mut self) {
        let at = self.at.cloned();
        if self.time.cloned().0 > 5.0 || at == 0 {
            self.obey(Command::Seek(0.0));
        } else {
            self.go(at - 1);
        }
    }

    fn remove(&mut self, index: usize) {
        if index >= self.queue.len() {
            return;
        }
        let at = self.at.cloned();
        let gone = self.queue.write().remove(index);
        if let Some(place) = self.order.iter().position(|song| song.id == gone.id) {
            self.order.remove(place);
        }
        if index < at {
            self.at.set(at - 1);
        } else if index == at {
            self.leave();
            self.stop();
            if at < self.queue.len() { self.load(0, 0.0) } else { self.at.set(at.saturating_sub(1)) }
        }
        self.save();
    }

    fn set_shuffle(&mut self, on: bool) {
        self.shuffle.set(on);
        store::set_setting("shuffle", &on.to_string());
        if on {
            self.order = self.queue.cloned();
            self.mix();
        } else if let Some(song) = self.current()
            && !self.order.is_empty()
        {
            let at = self.order.iter().position(|other| other.id == song.id).unwrap_or(0);
            self.queue.set(self.order.clone());
            self.at.set(at);
        }
        self.save();
    }

    /// The song that plays first, the others in any order.
    fn mix(&mut self) {
        let mut songs = self.queue.cloned();
        let at = self.at.cloned();
        if at >= songs.len() {
            return;
        }
        songs.swap(0, at);
        for last in (2..songs.len()).rev() {
            songs.swap(last, 1 + random_below(last));
        }
        self.queue.set(songs);
        self.at.set(0);
    }

    /// The listener is done with this song, so how much of it was heard says something about it.
    fn leave(&mut self) {
        self.note(true);
        self.listening = None;
    }

    fn note(&mut self, left: bool) {
        let length = self.time.cloned().1;
        if let Some(listening) = self.listening.as_mut().filter(|listening| listening.heard >= 1.0) {
            listening.row = store::note_listen(listening.row, &listening.song, listening.heard, length, left);
        }
    }

    fn stop(&mut self) {
        self.note(false);
        self.listening = None;
        self.loading = None;
        self.loaded = None;
        self.pictures.set(Vec::new());
        js("window.openpulse.pause(); window.openpulse.removeAttribute('src')");
        self.status.set(Status::Paused);
        self.time.set((0.0, self.time.cloned().1));
    }

    fn current(&self) -> Option<Song> {
        self.queue.peek().get(self.at.cloned()).cloned()
    }

    fn apply_volume(&self) {
        let gain = if store::is_on("even") { self.gain } else { 1.0 };
        js(&format!("window.openpulse.volume = {}", self.volume.cloned() * gain));
    }

    fn apply_speed(&self) {
        // The default one too: a new address puts the other back to it.
        js(&format!("window.openpulse.defaultPlaybackRate = window.openpulse.playbackRate = {}", self.speed.cloned()));
    }

    /// For Windows' own media controls.
    fn announce(&self, song: &Song) {
        let about = serde_json::json!({"title": song.title, "artist": song.artist, "artwork": [{"src": song.thumb}]});
        js(&format!("navigator.mediaSession.metadata = new MediaMetadata({about})"));
    }

    fn save(&mut self) {
        self.note(false);
        let (second, length) = self.time.cloned();
        self.saved = second;
        let left = Resume { queue: self.queue.cloned(), at: self.at.cloned(), second, length };
        store::set_setting("resume", &serde_json::to_string(&left).unwrap_or_default());
    }
}

fn js(code: &str) {
    document::eval(code);
}

/// "3:45" in seconds, 0 for anything else.
pub fn seconds(length: &str) -> f64 {
    length
        .split(':')
        .try_fold(0u32, |sum, part| Some(sum * 60 + part.parse::<u32>().ok()?))
        .unwrap_or(0)
        .into()
}

fn random_below(end: usize) -> usize {
    use std::hash::{BuildHasher, RandomState};
    if end == 0 { 0 } else { RandomState::new().hash_one(end) as usize % end }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lengths_are_read_as_youtube_writes_them() {
        assert_eq!(seconds("3:45"), 225.0);
        assert_eq!(seconds("1:02:03"), 3723.0);
        assert_eq!(seconds(""), 0.0);
        assert_eq!(seconds("LIVE"), 0.0);
    }

    #[test]
    fn random_stays_below_its_end() {
        assert!((0..1000).all(|_| random_below(3) < 3));
        assert_eq!(random_below(0), 0);
    }
}
