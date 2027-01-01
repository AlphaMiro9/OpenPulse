//! The videos part: lists, channels and the page a video is watched on.

use dioxus::core::spawn_forever;
use dioxus::desktop::window;

use super::settings::{Choice, SIZES, video_size};
use super::*;
use crate::videos::{self, Channel, ChannelPage, List, Narrow, Topic, Video};

/// What the videos page shows, and under which its list is kept.
#[derive(Debug, Clone, PartialEq)]
pub enum Tab {
    /// The newest of the channels followed.
    Feed,
    Explore(Topic),
    Search(String, Narrow),
    Channels,
    Later,
    Watched,
}

/// The menu of one video, open at a point of the window.
#[derive(Debug, Clone, PartialEq)]
pub struct VideoMenu {
    video: Video,
    list: Vec<Video>,
    x: f64,
    y: f64,
}

impl State {
    /// Plays the video and after it the rest of its list; `watch` opens its picture.
    fn play_video(mut self, video: &Video, list: &[Video], watch: bool) {
        let at = list.iter().position(|other| other.id == video.id);
        let songs = if at.is_some() { list.iter().map(Video::song).collect() } else { vec![video.song()] };
        self.playing_list.set(if at.is_some() { list.to_vec() } else { vec![video.clone()] });
        self.watching.set(watch);
        player().tell.send(Command::Play(songs, at.unwrap_or(0)));
    }

    fn follow(mut self, channel: &Channel, follow: bool) {
        self.changed(store::follow(channel, follow));
        self.lists.write().retain(|(tab, _)| *tab != Tab::Feed);
    }

    fn save_video(self, video: &Video, saved: bool) {
        self.changed(store::save_video(video, saved));
    }

    fn open_channel(self, id: &str) {
        if !id.is_empty() {
            let mut state = self;
            leave_watching(&mut state);
            self.open(View::Channel(id.to_owned()));
        }
    }
}

pub fn start_tab() -> Tab {
    if store::channels().is_empty() { Tab::Explore(Topic::Music) } else { Tab::Feed }
}

const ORDERS: [&str; 3] = ["Relevanz", "Neueste zuerst", "Meiste Aufrufe"];
const DATES: [&str; 6] = ["Jederzeit", "Letzte Stunde", "Heute", "Diese Woche", "Dieser Monat", "Dieses Jahr"];
const LENGTHS: [&str; 4] = ["Beliebig", "Unter 4 Minuten", "4–20 Minuten", "Über 20 Minuten"];

#[component]
pub fn Videos() -> Element {
    let mut state = app();
    let tab = (state.tab)();
    rsx! {
        if let Tab::Search(query, narrow) = tab.clone() {
            div { class: "chips",
                for (title, names, at) in [("Sortieren", &ORDERS[..], narrow.order), ("Hochgeladen", &DATES[..], narrow.date), ("Länge", &LENGTHS[..], narrow.length)] {
                    button {
                        key: "{title}",
                        class: if at > 0 { "chip square chosen" } else { "chip square glass" },
                        onclick: {
                            let query = query.clone();
                            move |_| {
                                let query = query.clone();
                                let options = names.iter().enumerate().map(|(at, name)| (at.to_string(), (*name).to_owned())).collect();
                                state.choose(title, options, &at.to_string(), Callback::new(move |picked: String| {
                                    let picked = picked.parse().unwrap_or(0);
                                    let mut narrow = narrow;
                                    match title {
                                        "Sortieren" => narrow.order = picked,
                                        "Hochgeladen" => narrow.date = picked,
                                        _ => narrow.length = picked,
                                    }
                                    state.tab.set(Tab::Search(query.clone(), narrow));
                                }));
                            }
                        },
                        if at > 0 { "{names[usize::from(at)]}" } else { "{title}" }
                        Icon { shape: icons::KEYBOARD_ARROW_DOWN, size: 18 }
                    }
                }
            }
        } else {
            div { class: "chips",
                for (name, target) in [
                    ("Abos", Tab::Feed),
                    ("Musik", Tab::Explore(Topic::Music)),
                    ("Gaming", Tab::Explore(Topic::Gaming)),
                    ("Podcasts", Tab::Explore(Topic::Podcasts)),
                    ("Kanäle", Tab::Channels),
                    ("Später ansehen", Tab::Later),
                    ("Verlauf", Tab::Watched),
                ] {
                    button {
                        key: "{name}",
                        class: match (tab == target, target == Tab::Channels) {
                            (true, false) => "chip square chosen",
                            (true, true) => "chip square chosen apart",
                            (false, false) => "chip square glass",
                            (false, true) => "chip square glass apart",
                        },
                        onclick: move |_| state.tab.set(target.clone()),
                        "{name}"
                    }
                }
            }
        }
        // Keyed by tab, so each one starts anew.
        for tab in [tab] {
            Shown { key: "{tab:?}", tab }
        }
    }
}

#[component]
fn Shown(tab: Tab) -> Element {
    match tab {
        Tab::Channels => rsx! { Channels {} },
        Tab::Later | Tab::Watched => rsx! { Kept { later: tab == Tab::Later } },
        tab => rsx! { Found { tab } },
    }
}

async fn load(tab: &Tab) -> Result<List, String> {
    match tab {
        Tab::Explore(topic) => videos::explore(*topic).await,
        Tab::Search(query, narrow) => videos::search(query, *narrow).await,
        _ => videos::newest(store::channels()).await,
    }
}

/// A list from YouTube. It is kept while the app runs, so coming back to it asks nothing again.
#[component]
fn Found(tab: Tab) -> Element {
    let mut state = app();
    let wanted = tab.clone();
    use_resource(move || {
        let tab = wanted.clone();
        let there = state.lists.read().iter().any(|(other, _)| *other == tab);
        async move {
            if !there {
                let list = load(&tab).await;
                state.lists.write().push((tab, list));
            }
        }
    });
    let lists = state.lists.read();
    let Some((_, list)) = lists.iter().find(|(other, _)| *other == tab) else { return rsx! { Loading {} } };
    let again = tab.clone();
    match list {
        Err(problem) => rsx! {
            Problem { text: problem.clone(), retry: move |_| state.lists.write().retain(|(other, _)| *other != again) }
        },
        Ok(list) if list.videos.is_empty() && list.more.is_none() => rsx! {
            Empty {
                icon: icons::PLAY_CIRCLE,
                text: match tab {
                    Tab::Feed => "Abonniere Kanäle, um hier ihre neuesten Videos zu sehen – ohne Konto, ohne Tracking.",
                    Tab::Search(..) => "Nichts gefunden",
                    _ => "Gerade nichts zu sehen.",
                },
            }
        },
        Ok(list) => rsx! {
            Grid { list: list.videos.clone() }
            if let Some(token) = list.more.clone() {
                More {
                    key: "{token}",
                    load: move |_| {
                        let (tab, token) = (tab.clone(), token.clone());
                        // Not stopped by leaving the page, which would lose the answer.
                        spawn_forever(async move {
                            let Tab::Search(_, narrow) = tab else { return };
                            let next = videos::search_more(&token, narrow).await;
                            if let Some((_, Ok(list))) = state.lists.write().iter_mut().find(|(other, _)| *other == tab) {
                                append(list, next);
                            }
                        });
                    },
                }
            }
        },
    }
}

fn append(list: &mut List, next: Result<List, String>) {
    let next = next.unwrap_or_default();
    list.more = next.more;
    for video in next.videos {
        if !list.videos.iter().any(|other| other.id == video.id) {
            list.videos.push(video);
        }
    }
}

/// The end of a list: once it is seen, the next part is loaded. Keyed by that part, so each asks once.
#[component]
fn More(load: EventHandler<()>) -> Element {
    let mut asked = use_signal(|| false);
    rsx! {
        div {
            class: "more",
            onvisible: move |event| {
                if !asked() && event.data().is_intersecting().unwrap_or(false) {
                    asked.set(true);
                    load.call(());
                }
            },
            div { class: "spinner", role: "status", aria_label: "Lädt" }
        }
    }
}

/// The videos kept for later, or the ones watched.
#[component]
fn Kept(later: bool) -> Element {
    let state = app();
    let list = use_memo(move || {
        (state.library)();
        if later { store::watch_later() } else { store::watched() }
    });
    rsx! {
        div { class: "heading",
            h2 { if later { "Später ansehen" } else { "Verlauf" } }
            if !later && !list.read().is_empty() {
                button { class: "chip small glass", onclick: move |_| {
                    state.ask("Verlauf leeren", "Die Liste der angesehenen Videos wird leer. „Später ansehen“ bleibt.", "Leeren", Callback::new(move |()| state.changed(store::clear_watched())));
                }, "Verlauf leeren" }
            }
        }
        if list.read().is_empty() {
            Empty {
                icon: icons::PLAY_CIRCLE,
                text: if later { "Videos, die du für später speicherst, erscheinen hier." } else { "Hier erscheinen Videos, die du angesehen hast." },
            }
        }
        Grid { list: list() }
    }
}

#[component]
fn Channels() -> Element {
    let state = app();
    let list = use_memo(move || {
        (state.library)();
        store::channels()
    });
    rsx! {
        h2 { class: "name", "Kanäle" }
        if list.read().is_empty() {
            Empty { icon: icons::PERSON, text: "Du folgst noch keinen Kanälen." }
        }
        div { class: "rows",
            for channel in list() {
                button { key: "{channel.id}", class: "row", onclick: {
                    let id = channel.id.clone();
                    move |_| state.open_channel(&id)
                },
                    Face { channel: channel.clone(), size: 48 }
                    span { class: "about", b { "{channel.name}" } }
                }
            }
        }
    }
}

/// A channel's round picture, or its first letter on a colour of its own.
#[component]
fn Face(channel: Channel, size: u32) -> Element {
    const COLOURS: [&str; 8] = ["#e53935", "#8e24aa", "#3949ab", "#039be5", "#00897b", "#7cb342", "#fb8c00", "#6d4c41"];
    let style = format!("width: {size}px; height: {size}px; background: {}", COLOURS[(hash(&channel.name) & i32::MAX) as usize % COLOURS.len()]);
    rsx! {
        span { class: "face-of", style,
            if channel.face.is_empty() {
                "{channel.name.trim().chars().next().unwrap_or('?').to_uppercase()}"
            } else {
                img { src: "{channel.face}", alt: "", loading: "lazy", draggable: false }
            }
        }
    }
}

#[component]
fn Grid(list: ReadSignal<Vec<Video>>) -> Element {
    rsx! {
        div { class: "videos",
            for video in list() {
                VideoCard { key: "{video.id}", video, list }
            }
        }
    }
}

#[component]
fn Thumb(video: Video) -> Element {
    rsx! {
        span { class: "thumb",
            img { src: video.thumb(), alt: "", loading: "lazy", draggable: false }
            if video.length > 0 {
                small { "{videos::clock(video.length)}" }
            }
        }
    }
}

#[component]
fn VideoCard(video: Video, list: ReadSignal<Vec<Video>>) -> Element {
    let mut state = app();
    let (played, pointed, dotted, of) = (video.clone(), video.clone(), video.clone(), video.channel.id.clone());
    let facts = [video.channel.name.clone(), video.facts()].into_iter().filter(|fact| !fact.is_empty()).collect::<Vec<_>>().join(" · ");
    rsx! {
        div {
            class: "video",
            role: "button",
            tabindex: "0",
            onclick: move |_| state.play_video(&played, &list.peek(), true),
            oncontextmenu: move |event| {
                let point = event.client_coordinates();
                state.video_menu.set(Some(VideoMenu { video: pointed.clone(), list: list.peek().clone(), x: point.x + 240.0, y: point.y }));
            },
            Thumb { video: video.clone() }
            div {
                button {
                    aria_label: "{video.channel.name}",
                    disabled: of.is_empty(),
                    onclick: move |event| {
                        event.stop_propagation();
                        state.open_channel(&of);
                    },
                    Face { channel: video.channel.clone(), size: 36 }
                }
                span { class: "about",
                    b { title: "{video.title}", "{video.title}" }
                    small { "{facts}" }
                }
                button {
                    class: "plain",
                    aria_label: "Mehr zu {video.title}",
                    onclick: move |event| {
                        event.stop_propagation();
                        let point = event.client_coordinates();
                        state.video_menu.set(Some(VideoMenu { video: dotted.clone(), list: list.peek().clone(), x: point.x, y: point.y }));
                    },
                    Icon { shape: icons::MORE_VERT, size: 20 }
                }
            }
        }
    }
}

#[component]
pub fn VideoMenuBox(menu: VideoMenu) -> Element {
    let mut state = app();
    let saved = store::is_saved(&menu.video.id);
    let channel = menu.video.channel.clone();
    let video = use_signal(|| menu.video.clone());
    let mut close = move || state.video_menu.set(None);
    rsx! {
        div { class: "behind", onclick: move |_| close() }
        div {
            class: "menu glass",
            style: "left: max(8px, min({menu.x}px - 240px, 100vw - 268px)); top: max(8px, min({menu.y}px, 100vh - 260px))",
            button {
                onclick: move |_| {
                    state.play_video(&video(), &menu.list, false);
                    close();
                },
                Icon { shape: icons::HEADPHONES }
                "Nur Audio hören"
            }
            button {
                onclick: move |_| {
                    state.save_video(&video(), !saved);
                    close();
                },
                Icon { shape: if saved { icons::CHECK } else { icons::PLAYLIST_ADD } }
                if saved { "Aus „Später ansehen“ entfernen" } else { "Zu „Später ansehen“ hinzufügen" }
            }
            if !channel.id.is_empty() {
                button {
                    onclick: move |_| {
                        state.open_channel(&channel.id);
                        close();
                    },
                    Icon { shape: icons::PERSON }
                    "{channel.name}"
                }
            }
        }
    }
}

// ===== A channel =====

#[component]
fn Follow(channel: Channel) -> Element {
    let state = app();
    let followed = {
        (state.library)();
        store::channels().iter().any(|other| other.id == channel.id)
    };
    rsx! {
        button { class: if followed { "follow on" } else { "follow" }, onclick: move |_| state.follow(&channel, !followed),
            if followed { "Abonniert" } else { "Abonnieren" }
        }
    }
}

#[component]
pub fn ChannelView(id: String) -> Element {
    let mut page = use_signal(|| None::<Result<ChannelPage, String>>);
    let mut list = use_signal(|| None::<Result<List, String>>);
    // The token of the order chosen; empty for the one the page comes with.
    let mut order = use_signal(String::new);
    let mut query = use_signal(String::new);
    let mut loader = use_resource(move || {
        let id = id.clone();
        async move {
            page.set(None);
            page.set(Some(videos::channel(&id).await));
        }
    });
    use_resource(move || async move {
        let (order, query) = (order(), query.read().trim().to_owned());
        let (channel, first) = match &*page.read() {
            Some(Ok(page)) => (page.channel.clone(), page.list.clone()),
            _ => return,
        };
        if query.is_empty() && order.is_empty() {
            return list.set(Some(Ok(first)));
        }
        list.set(None);
        list.set(Some(if query.is_empty() {
            videos::channel_more(&order, &channel).await
        } else {
            // Not with every letter.
            tokio::time::sleep(std::time::Duration::from_millis(450)).await;
            videos::channel_search(&channel, &query).await
        }));
    });
    let shown = use_memo(move || match &*list.read() {
        Some(Ok(list)) => list.videos.clone(),
        _ => Vec::new(),
    });
    let page = page.read();
    let found = match &*page {
        None => return rsx! { Loading {} },
        Some(Err(problem)) => return rsx! { Problem { text: problem.clone(), retry: move |_| loader.restart() } },
        Some(Ok(found)) => found,
    };
    let channel = found.channel.clone();
    let now = order();
    rsx! {
        div { class: "banner",
            if !found.banner.is_empty() {
                img { src: "{found.banner}", alt: "" }
            }
        }
        div { class: "channel",
            Face { channel: channel.clone(), size: 72 }
            div { class: "about",
                h1 { "{channel.name}" }
                small { "{found.followers}" }
            }
            Follow { channel: channel.clone() }
        }
        if !found.about.is_empty() {
            p { class: "hint short", "{found.about}" }
        }
        div { class: "field glass narrow",
            Icon { shape: icons::SEARCH, size: 22 }
            input {
                placeholder: "In diesem Kanal suchen",
                value: "{query}",
                onkeydown: move |event| event.stop_propagation(),
                oninput: move |event| query.set(event.value()),
            }
            if !query.read().is_empty() {
                button { class: "plain", aria_label: "Leeren", onclick: move |_| query.set(String::new()), Icon { shape: icons::CLOSE, size: 20 } }
            }
        }
        // YouTube sorts what it finds by itself, so there is nothing to choose while searching.
        if query.read().trim().is_empty() {
            div { class: "chips",
                for (at, (name, token)) in found.orders.iter().cloned().enumerate() {
                    button {
                        key: "{name}",
                        class: if now == token || (at == 0 && now.is_empty()) { "chip square chosen" } else { "chip square glass" },
                        onclick: move |_| order.set(if at == 0 { String::new() } else { token.clone() }),
                        "{name}"
                    }
                }
            }
        }
        match &*list.read() {
            None => rsx! { Loading {} },
            Some(Err(problem)) => rsx! { Empty { icon: icons::PLAY_CIRCLE, text: problem.clone() } },
            Some(Ok(part)) if part.videos.is_empty() && part.more.is_none() => rsx! { Empty { icon: icons::PLAY_CIRCLE, text: "Keine Videos gefunden." } },
            Some(Ok(part)) => rsx! {
                Grid { list: shown }
                if let Some(token) = part.more.clone() {
                    More { key: "{token}", load: move |_| {
                        let (token, channel) = (token.clone(), channel.clone());
                        spawn(async move {
                            let next = videos::channel_more(&token, &channel).await;
                            // Another order or search may have come in between.
                            if let Some(Ok(list)) = &mut *list.write()
                                && list.more.as_ref() == Some(&token)
                            {
                                append(list, next);
                            }
                        });
                    } }
                }
            },
        }
    }
}

// ===== Watching =====

/// Back from the picture to the page below; the sound plays on.
pub fn leave_watching(state: &mut State) {
    set_full(state, false);
    state.watching.set(false);
}

pub fn set_full(state: &mut State, full: bool) {
    if (state.full)() != full {
        state.full.set(full);
        window().set_fullscreen(full);
    }
}

/// The keys of the watch page. True when the key was one of them.
pub fn watch_key(mut state: State, player: Player, key: &Key) -> bool {
    let (second, length) = (player.time)();
    let volume = (player.volume)();
    match key {
        Key::ArrowLeft => player.tell.send(Command::Seek((second - 5.0).max(0.0))),
        Key::ArrowRight => player.tell.send(Command::Seek((second + 5.0).min(length))),
        Key::ArrowUp => player.tell.send(Command::Volume(volume + 0.05)),
        Key::ArrowDown => player.tell.send(Command::Volume(volume - 0.05)),
        Key::Escape if (state.full)() => set_full(&mut state, false),
        Key::Escape => leave_watching(&mut state),
        Key::Character(letter) if letter == "f" => {
            let full = !(state.full)();
            set_full(&mut state, full);
        }
        _ => return false,
    }
    true
}

#[component]
pub fn Watch(song: Song) -> Element {
    let mut state = app();
    let player = player();
    let list = (state.playing_list)();
    let video = list.iter().find(|video| video.id == song.id).cloned().or_else(|| store::video(&song.id)).unwrap_or_else(|| Video::of(&song));
    let at = (player.at)();
    let next: Vec<(usize, Video)> = player
        .queue
        .read()
        .iter()
        .enumerate()
        .skip(at + 1)
        .take(50)
        .map(|(index, song)| (index, list.iter().find(|video| video.id == song.id).cloned().unwrap_or_else(|| Video::of(song))))
        .collect();
    let saved = {
        (state.library)();
        store::is_saved(&video.id)
    };
    let (kept, channel) = (video.clone(), video.channel.clone());
    let of = channel.id.clone();
    let mut full = move |on| set_full(&mut state, on);
    rsx! {
        div {
            class: if (state.full)() { "watch full" } else { "watch" },
            tabindex: "-1",
            onmounted: move |page| async move { _ = page.set_focus(true).await; },
            main {
                Screen { video: video.clone(), last: at + 1 >= player.queue.read().len() }
                h1 { "{video.title}" }
                small { "{video.facts()}" }
                div { class: "channel",
                    button { class: "row", disabled: of.is_empty(), onclick: move |_| state.open_channel(&of),
                        Face { channel: channel.clone(), size: 36 }
                        span { class: "about", b { "{channel.name}" } }
                    }
                    if !channel.id.is_empty() {
                        Follow { channel }
                    }
                }
                div { class: "actions",
                    button { class: "pill", onclick: move |_| leave_watching(&mut state), Icon { shape: icons::HEADPHONES, size: 18 } "Nur Audio hören" }
                    button { class: "pill", onclick: move |_| state.save_video(&kept, !saved),
                        Icon { shape: if saved { icons::CHECK } else { icons::PLAYLIST_ADD }, size: 18 }
                        if saved { "Gespeichert" } else { "Später ansehen" }
                    }
                    button { class: "pill", onclick: move |_| full(true), Icon { shape: icons::FULLSCREEN, size: 18 } "Vollbild" }
                }
            }
            if !next.is_empty() {
                aside {
                    h2 { "Als Nächstes" }
                    for (index, video) in next {
                        button { key: "{index}-{video.id}", class: "next", onclick: move |_| player.tell.send(Command::Jump(index)),
                            Thumb { video: video.clone() }
                            span { class: "about",
                                b { "{video.title}" }
                                small { "{video.channel.name}" }
                                small { "{video.facts()}" }
                            }
                        }
                    }
                }
            }
        }
    }
}

const SPEEDS: [(&str, &str); 7] = [("0.5", "0,5×"), ("0.75", "0,75×"), ("1", "Normal"), ("1.25", "1,25×"), ("1.5", "1,5×"), ("1.75", "1,75×"), ("2", "2×")];

/// The picture with its controls over it. They go after three still seconds (the player's script sees to it).
#[component]
fn Screen(video: Video, last: bool) -> Element {
    let mut state = app();
    let player = player();
    (state.settings)();
    let pictures = (player.pictures)();
    let wanted = video_size();
    let picture = pictures.iter().find(|picture| picture.size <= wanted).or(pictures.last()).cloned();
    let (second, length) = (player.time)();
    // Where the bar is held, while it is.
    let mut held = use_signal(|| None::<f64>);
    let part = held().unwrap_or(if length > 0.0 { (second / length * 100.0).clamp(0.0, 100.0) } else { 0.0 });
    let shown = held().map_or(second, |part| part / 100.0 * length);
    let (status, volume, speed) = ((player.status)(), (player.volume)(), (player.speed)());
    let speed_name = SPEEDS.iter().find(|(value, _)| value.parse() == Ok(speed)).map_or("Normal", |(_, name)| name);
    let label = picture.as_ref().map_or(String::new(), |picture| picture.label.clone());
    let chosen = picture.as_ref().map_or(0, |picture| picture.size);
    let mut toggle_full = move || {
        let full = !(state.full)();
        set_full(&mut state, full);
    };
    rsx! {
        div {
            class: if status == Status::Paused { "screen still" } else { "screen" },
            style: "--poster: url({video.thumb()})",
            onwheel: move |event| {
                // Over the picture the wheel is the volume, as in the Kotlin app.
                event.prevent_default();
                event.stop_propagation();
                let down = event.delta().strip_units().y > 0.0;
                player.tell.send(Command::Volume(volume + if down { -0.05 } else { 0.05 }));
            },
            if let Some(picture) = picture {
                video { id: "picture", src: "{picture.url}", muted: true, preload: "auto", playsinline: true }
            }
            div { class: "over", onclick: move |_| player.tell.send(Command::Toggle), ondoubleclick: move |_| toggle_full() }
            if status == Status::Loading {
                div { class: "spinner", role: "status", aria_label: "Lädt" }
            }
            div { class: "top",
                button { class: "plain", aria_label: "Schliessen", title: "Schliessen", onclick: move |_| leave_watching(&mut state), Icon { shape: icons::KEYBOARD_ARROW_DOWN, size: 28 } }
                button {
                    class: "plain",
                    aria_label: "Videoqualität",
                    title: "Videoqualität {label}",
                    onclick: move |_| {
                        let there: Vec<(String, String)> = if pictures.is_empty() {
                            SIZES.iter().map(|size| (size.to_string(), format!("{size}p"))).collect()
                        } else {
                            pictures.iter().map(|picture| (picture.size.to_string(), picture.label.clone())).collect()
                        };
                        let done = Callback::new(move |size: String| state.set("video_size", &size));
                        state.dialog.set(Some(Dialog::Choose(Choice { title: "Videoqualität", options: there, chosen: chosen.to_string(), done })));
                    },
                    Icon { shape: icons::SETTINGS }
                }
            }
            div { class: "centre",
                button { class: "plain", aria_label: "Vorheriges Video", onclick: move |_| player.tell.send(Command::Back), Icon { shape: icons::SKIP_PREVIOUS, size: 32 } }
                button { class: "plain", aria_label: "5 Sekunden zurück", onclick: move |_| player.tell.send(Command::Seek((second - 5.0).max(0.0))), Icon { shape: icons::REPLAY5, size: 30 } }
                button { class: "play-big", aria_label: if status == Status::Paused { "Abspielen" } else { "Pause" }, onclick: move |_| player.tell.send(Command::Toggle),
                    Icon { shape: if status == Status::Paused { icons::PLAY_ARROW } else { icons::PAUSE }, size: 40 }
                }
                button { class: "plain", aria_label: "5 Sekunden vor", onclick: move |_| player.tell.send(Command::Seek((second + 5.0).min(length))), Icon { shape: icons::FORWARD5, size: 30 } }
                button { class: "plain", aria_label: "Nächstes Video", disabled: last, onclick: move |_| player.tell.send(Command::Skip), Icon { shape: icons::SKIP_NEXT, size: 32 } }
            }
            div { class: "bottom",
                Volume {}
                span { class: "length", "{clock(shown)} / {clock(length)}" }
                i {}
                button {
                    class: "text",
                    aria_label: "Geschwindigkeit",
                    title: "Geschwindigkeit",
                    onclick: move |_| {
                        let options = SPEEDS.iter().map(|(value, name)| ((*value).to_owned(), (*name).to_owned())).collect();
                        state.choose("Geschwindigkeit", options, &speed.to_string(), Callback::new(move |speed: String| {
                            player.tell.send(Command::Speed(speed.parse().unwrap_or(1.0)));
                        }));
                    },
                    "{speed_name}"
                }
                button { class: "plain", aria_label: "Vollbild", title: "Vollbild", onclick: move |_| toggle_full(), Icon { shape: icons::FULLSCREEN } }
            }
            input {
                class: "line red",
                r#type: "range",
                aria_label: "Stelle im Video",
                min: "0",
                max: "100",
                step: "0.05",
                style: "--part: {part}%",
                value: "{part}",
                oninput: move |event| held.set(event.value().parse().ok()),
                onchange: move |event| {
                    held.set(None);
                    if let Ok(part) = event.value().parse::<f64>() {
                        player.tell.send(Command::Seek(part / 100.0 * length));
                    }
                },
            }
        }
    }
}
