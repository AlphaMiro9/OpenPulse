//! The interface, laid out like the Kotlin app's Windows version: sizes and colours are taken from it.

use dioxus::document;
use dioxus::prelude::*;

mod settings;
mod videos;

use crate::feed::{self, Artist, Feed, Mix};
use crate::icons;
use crate::player::{Command, Player, Repeat, Status, use_player};
use crate::store::{self, Playlist};
use crate::taste::MixKind;
use crate::videos::{List, Narrow, Video};
use crate::youtube::{self, Filter, Item, Kind, Page, Shelf, Song};
use settings::{Choice, Question};
use videos::{Tab, VideoMenu};

#[derive(Debug, Clone, PartialEq)]
enum View {
    Start,
    Music,
    Videos,
    Search,
    Library,
    Liked,
    Downloaded,
    MostPlayed,
    Own(i64),
    Mix(MixKind),
    /// Where favourite artists are picked.
    Artists,
    Settings,
    /// What the personal page builds on.
    Learned,
    /// A YouTube channel, by its id.
    Channel(String),
    Online { kind: Kind, id: String },
}

#[derive(Clone, PartialEq)]
enum Dialog {
    Create,
    Rename(Playlist),
    Delete(Playlist),
    Choose(Choice),
    Ask(Question),
}

/// The menu of one song, open at a point of the window.
#[derive(Debug, Clone, PartialEq)]
struct Menu {
    song: Song,
    x: f64,
    y: f64,
    /// Own playlist and place in it, where the song can be taken out.
    from: Option<(i64, usize)>,
}

#[derive(Clone, Copy, PartialEq)]
struct State {
    views: Signal<Vec<View>>,
    /// Counted up whenever the library changes, so what shows it reads it again.
    library: Signal<u32>,
    home: Signal<Option<Result<Vec<Shelf>, String>>>,
    /// The personal rows of the start page; None until they are worked out.
    feed: Signal<Option<Feed>>,
    /// Counted up to have them worked out again.
    feed_wanted: Signal<u32>,
    typed: Signal<String>,
    searched: Signal<String>,
    dialog: Signal<Option<Dialog>>,
    menu: Signal<Option<Menu>>,
    queue_open: Signal<bool>,
    notice: Signal<Option<String>>,
    /// Counted up whenever a setting changes, so what depends on one reads it again.
    settings: Signal<u32>,
    /// What is typed into the search of the settings.
    sought: Signal<String>,
    tab: Signal<Tab>,
    video_typed: Signal<String>,
    /// The lists of videos loaded so far.
    lists: Signal<Vec<(Tab, Result<List, String>)>>,
    /// The list the video that plays was started from, with more about each than the queue knows.
    playing_list: Signal<Vec<Video>>,
    video_menu: Signal<Option<VideoMenu>>,
    /// Whether the picture of a playing video is open, and whether it fills the screen.
    watching: Signal<bool>,
    full: Signal<bool>,
}

impl State {
    fn view(&self) -> View {
        self.views.read().last().cloned().unwrap_or(View::Start)
    }

    fn open(mut self, view: View) {
        if self.view() != view {
            self.views.write().push(view);
        }
    }

    /// A page of the sidebar starts a way of its own, so back leads to the start page from there.
    fn open_tab(mut self, view: View) {
        self.views.set(if view == View::Start { vec![view] } else { vec![View::Start, view] });
    }

    fn back(mut self) {
        if self.views.read().len() > 1 {
            self.views.write().pop();
        }
    }

    /// After a change to the library; `done` is whether it was written.
    fn changed(mut self, done: bool) {
        self.library += 1;
        if !done {
            self.say("Das liess sich nicht speichern");
        }
    }

    fn set(mut self, name: &str, value: &str) {
        if !store::set_setting(name, value) {
            self.say("Das liess sich nicht speichern");
        }
        self.settings += 1;
    }

    fn choose(mut self, title: &'static str, options: Vec<(String, String)>, chosen: &str, done: Callback<String>) {
        self.dialog.set(Some(Dialog::Choose(Choice { title, options, chosen: chosen.to_owned(), done })));
    }

    /// Does it only after a yes.
    fn ask(mut self, title: &'static str, text: &'static str, action: &'static str, done: Callback<()>) {
        self.dialog.set(Some(Dialog::Ask(Question { title, text, action, done })));
    }

    fn say(mut self, text: &str) {
        self.notice.set(Some(text.to_owned()));
    }
}

fn app() -> State {
    use_context()
}

fn player() -> Player {
    use_context()
}

#[component]
pub fn App() -> Element {
    let playing = use_player();
    use_context_provider(|| playing);
    let mut state = use_context_provider(|| State {
        views: Signal::new(vec![View::Start]),
        library: Signal::new(0),
        home: Signal::new(None),
        feed: Signal::new(None),
        feed_wanted: Signal::new(0),
        typed: Signal::new(String::new()),
        searched: Signal::new(String::new()),
        dialog: Signal::new(None),
        menu: Signal::new(None),
        queue_open: Signal::new(false),
        notice: Signal::new(None),
        settings: Signal::new(0),
        sought: Signal::new(String::new()),
        tab: Signal::new(videos::start_tab()),
        video_typed: Signal::new(String::new()),
        lists: Signal::new(Vec::new()),
        playing_list: Signal::new(Vec::new()),
        video_menu: Signal::new(None),
        watching: Signal::new(false),
        full: Signal::new(false),
    });
    use_hook(settings::apply_zoom);
    use_future(move || async move { state.home.set(Some(youtube::home().await)) });
    // One selection as long as the app runs, another one the next time.
    let seed = use_hook(|| std::hash::BuildHasher::hash_one(&std::hash::RandomState::new(), 0));
    use_resource(move || async move {
        (state.feed_wanted)();
        let made = feed::load(seed).await;
        let nothing = made.rows.is_empty();
        state.feed.set(Some(made));
        if nothing && state.view() == View::Start && feed::should_ask() {
            state.open(View::Artists);
        }
    });
    // Another song plays: the one before may now be among the most played.
    use_effect(move || {
        (playing.at)();
        playing.queue.read();
        state.library += 1;
    });
    use_effect(move || {
        if let Some(problem) = (playing.problem)() {
            state.say(&problem);
        }
    });
    // A video counts as watched from its first picture on, not when it is only left over from last time.
    let mut noted = use_signal(String::new);
    use_effect(move || {
        if (playing.status)() != Status::Playing {
            return;
        }
        if let Some(song) = playing.song().filter(|song| song.video && song.id != *noted.peek()) {
            let known = state.playing_list.peek().iter().find(|video| video.id == song.id).cloned();
            store::watch(&known.or_else(|| store::video(&song.id)).unwrap_or_else(|| Video::of(&song)));
            noted.set(song.id);
            state.library += 1;
        }
    });
    // Music after a video has no picture, nor has an empty queue.
    use_effect(move || {
        if (state.watching)() && playing.song().is_none_or(|song| !song.video) {
            videos::leave_watching(&mut state);
        }
    });
    // A notice goes by itself; a newer one gets its full time.
    use_resource(move || async move {
        if (state.notice)().is_some() {
            tokio::time::sleep(std::time::Duration::from_secs(4)).await;
            state.notice.set(None);
        }
    });

    let view = state.view();
    let shown = playing.song().is_some();
    let watched = playing.song().filter(|song| song.video && (state.watching)());
    (state.settings)();
    let plain = store::setting("system_font").as_deref() == Some("on");
    rsx! {
        div {
            class: if plain { "window plain-font" } else { "window" },
            style: settings::accent_style(),
            tabindex: "-1",
            onkeydown: move |event| {
                let step = match event.key() {
                    Key::Character(key) if event.modifiers().ctrl() => match key.as_str() {
                        "+" | "=" => Some(1),
                        "-" => Some(-1),
                        "0" => Some(0),
                        _ => None,
                    },
                    _ => None,
                };
                if let Some(step) = step {
                    event.prevent_default();
                    return settings::step_zoom(state, step);
                }
                let open = state.dialog.peek().is_some() || state.video_menu.peek().is_some();
                let watching = (state.watching)() && playing.song().is_some_and(|song| song.video);
                if watching && !open && videos::watch_key(state, playing, &event.key()) {
                    return event.prevent_default();
                }
                match event.key() {
                    Key::Escape => {
                        state.video_menu.set(None);
                        state.menu.set(None);
                        state.dialog.set(None);
                        state.queue_open.set(false);
                    }
                    Key::Character(key) if key == " " => {
                        // Not also a click on the button that has the focus.
                        event.prevent_default();
                        playing.tell.send(Command::Toggle);
                    }
                    _ => {}
                }
            },
            Sidebar {}
            main { class: "panel content",
                TopBar {}
                // Keyed by page: another one starts at its top, with nothing of the last one left.
                // Only a loop heeds keys, hence one around a single page.
                for view in [view] {
                    div { class: "page", key: "{view:?}",
                        match view {
                            View::Start | View::Music => rsx! { Start {} },
                            View::Videos => rsx! { videos::Videos {} },
                            View::Channel(id) => rsx! { videos::ChannelView { id } },
                            View::Settings => rsx! { settings::Settings {} },
                            View::Learned => rsx! { settings::Learned {} },
                            View::Search => rsx! { Search {} },
                            View::Library => rsx! { Library {} },
                            View::Liked => rsx! { Collection { title: "Favoriten", icon: icons::FAVORITE, colour: "#d50000", plays: false } },
                            View::MostPlayed => rsx! { Collection { title: "Meistgespielt", icon: icons::TRENDING_UP, colour: "var(--primary)", plays: true } },
                            View::Downloaded => rsx! { Empty { icon: icons::DOWNLOAD_FOR_OFFLINE, text: "Herunterladen kommt in einem späteren Schritt" } },
                            View::Own(id) => rsx! { Own { id } },
                            View::Mix(kind) => rsx! { MixPage { kind } },
                            View::Artists => rsx! { Artists {} },
                            View::Online { kind, id } => rsx! { Online { kind, id } },
                        }
                    }
                }
            }
            if (state.queue_open)() && shown && watched.is_none() {
                Queue {}
            }
            if let Some(song) = watched.clone() {
                videos::Watch { song }
            } else if shown {
                Capsule {}
            }
            if let Some(menu) = (state.video_menu)() {
                videos::VideoMenuBox { menu }
            }
            if let Some(menu) = (state.menu)() {
                SongMenu { menu }
            }
            if let Some(dialog) = (state.dialog)() {
                match dialog {
                    Dialog::Choose(choice) => rsx! { settings::ChoiceBox { choice } },
                    Dialog::Ask(question) => rsx! { settings::QuestionBox { question } },
                    dialog => rsx! { DialogBox { dialog } },
                }
            }
            if let Some(text) = (state.notice)() {
                div { class: "notice glass", role: "status", "{text}" }
            }
        }
    }
}

#[component]
fn Icon(shape: (&'static str, &'static str), #[props(default = 24)] size: u32) -> Element {
    rsx! {
        svg { width: "{size}", height: "{size}", view_box: "0 0 {shape.0} {shape.0}", fill: "currentColor", "aria-hidden": "true",
            path { d: shape.1 }
        }
    }
}

// ===== Sidebar =====

#[component]
fn Sidebar() -> Element {
    let state = app();
    let mut width = use_signal(|| store::setting("sidebar").and_then(|text| text.parse().ok()).unwrap_or(280.0));
    // Where the edge was taken hold of: the pointer, and the width then.
    let mut held = use_signal(|| None::<(f64, f64)>);
    let mut searching = use_signal(|| false);
    let mut query = use_signal(String::new);
    let mut alphabetical = use_signal(|| false);

    let lists = use_memo(move || {
        (state.library)();
        store::playlists()
    });
    let counts = use_memo(move || {
        (state.library)();
        (store::likes().len(), store::most_played().len())
    });
    let wanted = query().to_lowercase();
    let mut shown: Vec<Playlist> = lists().into_iter().filter(|list| list.title.to_lowercase().contains(&wanted)).collect();
    if alphabetical() {
        shown.sort_by_key(|list| list.title.to_lowercase());
    }
    let pinned = [
        ("Favoriten", View::Liked, icons::FAVORITE, "#d50000", counts().0),
        ("Heruntergeladen", View::Downloaded, icons::DOWNLOAD_FOR_OFFLINE, "#00a0cb", 0),
        ("Meistgespielt", View::MostPlayed, icons::TRENDING_UP, "var(--primary)", counts().1),
    ];
    let view = state.view();

    rsx! {
        nav { class: "panel sidebar", style: "width: {width}px",
            for (label, target, icon) in [
                ("Start", View::Start, icons::HOME),
                ("Musik", View::Music, icons::MUSIC_NOTE),
                ("Videos", View::Videos, icons::PLAY_CIRCLE),
            ] {
                button {
                    key: "{label}",
                    class: if view == target { "tab glass chosen" } else { "tab" },
                    onclick: move |_| state.open_tab(target.clone()),
                    Icon { shape: icon }
                    "{label}"
                }
            }
            hr {}
            div { class: if view == View::Library { "library glass chosen" } else { "library" },
                if searching() {
                    div { class: "field small glass",
                        Icon { shape: icons::SEARCH, size: 18 }
                        input {
                            placeholder: "In deiner Bibliothek suchen",
                            value: "{query}",
                            onmounted: move |field| async move { _ = field.set_focus(true).await; },
                            onkeydown: move |event| event.stop_propagation(),
                            oninput: move |event| query.set(event.value()),
                        }
                        button {
                            class: "plain",
                            aria_label: "Suche schliessen",
                            onclick: move |_| {
                                searching.set(false);
                                query.set(String::new());
                            },
                            Icon { shape: icons::CLOSE, size: 20 }
                        }
                    }
                } else {
                    button { class: "title", onclick: move |_| state.open_tab(View::Library),
                        Icon { shape: icons::LIBRARY_MUSIC }
                        "Deine Bibliothek"
                    }
                    button { class: "round small glass", aria_label: "In deiner Bibliothek suchen", onclick: move |_| searching.set(true),
                        Icon { shape: icons::SEARCH, size: 22 }
                    }
                }
            }
            div { class: "filters",
                span { class: "chip small glass", "Playlists" }
                button {
                    class: "round small glass",
                    title: if alphabetical() { "Alphabetisch" } else { "Zuletzt hinzugefügt" },
                    aria_label: "Sortierung wechseln",
                    onclick: move |_| alphabetical.toggle(),
                    Icon { shape: icons::FORMAT_LIST_BULLETED, size: 22 }
                }
            }
            div { class: "lists",
                for (title, target, icon, colour, count) in pinned.into_iter().filter(|entry| entry.0.to_lowercase().contains(&wanted)) {
                    button { key: "{title}", class: "list", onclick: move |_| state.open(target.clone()),
                        span { class: "cover", style: "color: {colour}", Icon { shape: icon } }
                        span { class: "about",
                            b { "{title}" }
                            small { span { class: "pin", Icon { shape: icons::PUSH_PIN, size: 14 } } "Playlist · {songs(count)}" }
                        }
                    }
                }
                for list in shown {
                    button { key: "{list.id}", class: "list", onclick: move |_| state.open(View::Own(list.id)),
                        Cover { thumb: list.thumb.clone(), title: list.title.clone() }
                        span { class: "about",
                            b { "{list.title}" }
                            small { "Playlist · {songs(list.count)}" }
                        }
                    }
                }
            }
        }
        div {
            class: "edge",
            onmousedown: move |event| held.set(Some((event.client_coordinates().x, width()))),
            ondoubleclick: move |_| width.set(280.0),
        }
        if let Some((from, before)) = held() {
            // Over everything while dragging, so the pointer cannot leave the edge behind.
            div {
                class: "dragging",
                onmousemove: move |event| width.set((before + event.client_coordinates().x - from).clamp(220.0, 480.0)),
                onmouseup: move |_| {
                    held.set(None);
                    store::set_setting("sidebar", &width().to_string());
                },
            }
        }
    }
}

fn songs(count: usize) -> String {
    if count == 1 { "1 Song".to_owned() } else { format!("{count} Songs") }
}

/// A cover, or the two colours the Kotlin app gives a playlist of this name.
#[component]
fn Cover(thumb: String, title: String) -> Element {
    if thumb.is_empty() {
        let (from, to) = colours(&title);
        return rsx! { span { class: "cover", style: "background: linear-gradient(135deg, {from}, {to})" } };
    }
    rsx! { img { class: "cover", src: thumb, alt: "", loading: "lazy", draggable: false } }
}

fn colours(title: &str) -> (String, String) {
    let hash = hash(title);
    let hue = |byte: i32| f64::from(byte & 0xff) / 255.0 * 360.0;
    (hsv(hue(hash), 0.7, 0.9), hsv(hue(hash >> 8), 0.7, 0.85))
}

/// Java's string hash, so both apps come to the same colours.
fn hash(text: &str) -> i32 {
    text.encode_utf16().fold(0, |hash, unit| hash.wrapping_mul(31).wrapping_add(unit.into()))
}

fn hsv(hue: f64, saturation: f64, value: f64) -> String {
    let light = value * (1.0 - saturation / 2.0);
    let strength = (value - light) / light.min(1.0 - light);
    format!("hsl({hue:.1} {:.1}% {:.1}%)", strength * 100.0, light * 100.0)
}

// ===== Top row =====

#[component]
fn TopBar() -> Element {
    let mut state = app();
    let view = state.view();
    let on_search = view == View::Search;
    // One field, for what the page is about.
    let videos = matches!(view, View::Videos | View::Channel(_));
    let (hint, mut typed) = match view {
        View::Settings => ("Einstellungen durchsuchen", state.sought),
        _ if videos => ("YouTube-Videos suchen", state.video_typed),
        _ => ("Was möchtest du hören oder sehen?", state.typed),
    };
    let searching_music = !videos && view != View::Settings;
    let mut search = move || {
        let text = typed.cloned().trim().to_owned();
        if text.is_empty() {
        } else if videos {
            let narrow = match &*state.tab.peek() {
                Tab::Search(_, narrow) => *narrow,
                _ => Narrow::default(),
            };
            state.tab.set(Tab::Search(text, narrow));
            state.open(View::Videos);
        } else if searching_music {
            state.searched.set(text);
            state.open(View::Search);
        }
    };
    let searched = videos && matches!(*state.tab.read(), Tab::Search(..)) && state.view() == View::Videos;
    rsx! {
        header {
            button {
                class: "round glass",
                aria_label: "Zurück",
                disabled: state.views.read().len() < 2,
                onclick: move |_| {
                    if searched {
                        // First back from what was found to the lists.
                        state.video_typed.set(String::new());
                        state.tab.set(videos::start_tab());
                    } else {
                        state.back();
                    }
                },
                Icon { shape: icons::ARROW_BACK_IOS_NEW, size: 18 }
            }
            div { class: "field glass",
                Icon { shape: icons::SEARCH, size: 22 }
                input {
                    placeholder: hint,
                    value: "{typed}",
                    oninput: move |event| typed.set(event.value()),
                    onfocus: move |_| {
                        if searching_music && !on_search {
                            state.open(View::Search);
                        }
                    },
                    onkeydown: move |event| {
                        // Not for the window: a space here is a space.
                        event.stop_propagation();
                        if event.key() == Key::Enter {
                            search();
                        }
                    },
                }
                if !typed.read().is_empty() {
                    button { class: "plain", aria_label: "Leeren", onclick: move |_| typed.set(String::new()),
                        Icon { shape: icons::CLOSE, size: 20 }
                    }
                }
            }
            if videos {
                button { class: "round glass", aria_label: "Neu laden", title: "Neu laden", onclick: move |_| {
                    let tab = state.tab.cloned();
                    state.lists.write().retain(|(other, _)| *other != tab);
                },
                    Icon { shape: icons::REFRESH }
                }
            }
            div { class: "pair glass",
                button { aria_label: "Neue Playlist", title: "Neue Playlist", onclick: move |_| state.dialog.set(Some(Dialog::Create)),
                    Icon { shape: icons::ADD }
                }
                button { aria_label: "Einstellungen", title: "Einstellungen", onclick: move |_| {
                    state.sought.set(String::new());
                    state.open(View::Settings);
                },
                    Icon { shape: icons::SETTINGS }
                }
            }
        }
    }
}

// ===== Pages =====

#[component]
fn Start() -> Element {
    let mut state = app();
    // What was heard since the last visit counts already.
    use_hook(|| state.feed_wanted += 1);
    let home = state.home.read();
    let feed = state.feed.read();
    // The page opens with the personal rows in place, instead of moving down when they come.
    let (Some(home), Some(feed)) = (&*home, &*feed) else { return rsx! { Loading {} } };
    rsx! {
        for (index, row) in feed.rows.iter().enumerate() {
            FeedRow { key: "feed-{index}", row: row.clone() }
        }
        if feed.rows.is_empty() && store::is_on("personal") {
            button { class: "invite glass", onclick: move |_| state.open(View::Artists),
                Icon { shape: icons::FAVORITE }
                span { class: "about",
                    b { "Startseite nach deinem Geschmack" }
                    small { "Wähle ein paar Lieblingskünstler, oder hör einfach Musik" }
                }
                Icon { shape: icons::ARROW_FORWARD_IOS, size: 18 }
            }
        }
        match home {
            Ok(shelves) => rsx! {
                for (index, shelf) in shelves.iter().enumerate() {
                    Row { key: "home-{index}", shelf: shelf.clone() }
                }
            },
            Err(problem) => rsx! {
                Problem {
                    text: problem.clone(),
                    retry: move |_| async move {
                        state.home.set(None);
                        state.home.set(Some(youtube::home().await));
                        state.feed_wanted += 1;
                    },
                }
            },
        }
    }
}

#[component]
fn FeedRow(row: feed::Row) -> Element {
    let state = app();
    let player = player();
    match row {
        feed::Row::Quick(songs) => {
            let all = songs.clone();
            rsx! {
                section { class: "shelf",
                    div { class: "heading",
                        h2 { "Schnellauswahl für dich" }
                        button { class: "chip small glass", onclick: move |_| state.open(View::Artists), "Lieblingskünstler" }
                        button { class: "chip small glass", onclick: move |_| player.tell.send(Command::Play(all.clone(), 0)), "Alle abspielen" }
                    }
                    div { class: "quick",
                        for song in songs {
                            SongRow { key: "{song.id}", song: song.clone(), play: move |_| player.tell.send(Command::Radio(song.clone())) }
                        }
                    }
                }
            }
        }
        feed::Row::Mixes(mixes) => rsx! {
            section { class: "shelf",
                h2 { "Deine Mixe" }
                div { class: "cards",
                    for mix in mixes {
                        button { key: "{mix.kind:?}", class: "card mix", onclick: move |_| state.open(View::Mix(mix.kind)),
                            MixCover { mix: mix.clone() }
                            small { "{mix_about(mix.kind).1}" }
                        }
                    }
                }
            }
        },
        feed::Row::Similar { artist, items } => rsx! {
            section { class: "shelf",
                button { class: "heading", onclick: move |_| state.open(View::Online { kind: Kind::Artist, id: artist.id.clone() }),
                    img { class: "cover round", src: "{artist.thumb}", alt: "" }
                    span {
                        small { "Ähnlich wie" }
                        h2 { "{artist.name}" }
                    }
                }
                div { class: "cards",
                    for (index, item) in items.into_iter().enumerate() {
                        Card { key: "{index}", item }
                    }
                }
            }
        },
        feed::Row::New(items) => rsx! {
            Row { shelf: Shelf { over: String::new(), title: "Neues deiner Künstler".to_owned(), items } }
        },
    }
}

/// Name, what it is, and colour of a mix.
fn mix_about(kind: MixKind) -> (&'static str, &'static str, &'static str) {
    let now = "Was du um diese Zeit magst";
    match kind {
        MixKind::Morning => ("Morgen-Mix", now, "#e8743b"),
        MixKind::Afternoon => ("Nachmittags-Mix", now, "#1583a8"),
        MixKind::Evening => ("Abend-Mix", now, "#4b3aa8"),
        MixKind::Weekend => ("Wochenend-Mix", now, "#c2307a"),
        MixKind::Rediscover => ("Wiederentdecken", "Früher geliebt, lange nicht gehört", "#8a5a2b"),
        MixKind::New => ("Neu für dich", "Noch nie gehört, jede Woche neu", "#1b8a5a"),
    }
}

/// Four covers glowing through the colour of the mix, its name on the darkest part.
#[component]
fn MixCover(mix: Mix) -> Element {
    let (title, _, colour) = mix_about(mix.kind);
    let mut covers: Vec<String> = Vec::new();
    for song in &mix.songs {
        if covers.len() < 4 && !song.thumb.is_empty() && !covers.contains(&song.thumb) {
            covers.push(song.thumb.clone());
        }
    }
    if covers.len() < 4 {
        covers.truncate(1);
    }
    let class = if covers.len() == 4 { "collage four" } else { "collage" };
    rsx! {
        span { class, style: "--mix: {colour}",
            for cover in covers {
                img { key: "{cover}", src: "{cover}", alt: "", draggable: false }
            }
            strong { "{title}" }
        }
    }
}

#[component]
fn MixPage(kind: MixKind) -> Element {
    let state = app();
    let player = player();
    let mix = use_memo(move || {
        let feed = state.feed.read();
        feed.iter().flat_map(|feed| &feed.rows).find_map(|row| match row {
            feed::Row::Mixes(mixes) => mixes.iter().find(|mix| mix.kind == kind).cloned(),
            _ => None,
        })
    });
    let list = use_memo(move || mix().map(|mix| mix.songs).unwrap_or_default());
    let Some(mix) = mix() else {
        return rsx! { Empty { icon: icons::QUEUE_MUSIC, text: "Dieser Mix ist gerade nicht da" } };
    };
    let (title, about, _) = mix_about(kind);
    rsx! {
        Head { title, subtitle: "{about} · {songs(mix.songs.len())}", songs: list, cover: rsx! { MixCover { mix } } }
        div { class: "rows",
            for (index, song) in list().into_iter().enumerate() {
                SongRow { key: "{index}-{song.id}", song, play: move |_| player.tell.send(Command::Play(list(), index)) }
            }
        }
    }
}

#[component]
fn Artists() -> Element {
    let state = app();
    let mut picked = use_signal(feed::picked);
    let shown = use_signal(feed::picked);
    let mut query = use_signal(String::new);
    let charts = use_resource(move || async move {
        let top: Vec<Artist> = youtube::top_artists().await.iter().filter_map(Artist::of).collect();
        add_artists(shown, None, top);
    });
    let found = use_resource(move || async move {
        let query = query.read().trim().to_owned();
        if query.is_empty() {
            return None;
        }
        // Not with every letter.
        tokio::time::sleep(std::time::Duration::from_millis(350)).await;
        let items = youtube::search(&query, Filter::Artists).await.unwrap_or_default();
        Some(items.iter().filter_map(Artist::of).collect::<Vec<_>>())
    });
    let searching = !query.read().trim().is_empty();
    let list = if searching { found.read().clone().flatten() } else { Some(shown()) };
    let waiting = if searching { *found.state().read() == UseResourceState::Pending } else { charts.read().is_none() };
    rsx! {
        div { class: "picker",
            h1 { "Deine Lieblingskünstler" }
            p { "Wähle ein paar Künstler, die du magst. Daraus baut OpenPulse deine Startseite. Deine Auswahl bleibt auf diesem Gerät." }
            div { class: "field glass",
                Icon { shape: icons::SEARCH, size: 22 }
                input {
                    placeholder: "Künstler suchen",
                    value: "{query}",
                    onkeydown: move |event| event.stop_propagation(),
                    oninput: move |event| query.set(event.value()),
                }
                if searching {
                    button { class: "plain", aria_label: "Leeren", onclick: move |_| query.set(String::new()), Icon { shape: icons::CLOSE, size: 20 } }
                }
            }
            div { class: "faces",
                for (name, face, artist, chosen) in list.clone().unwrap_or_default().into_iter().map(|artist| {
                    let chosen = picked.read().iter().any(|other| other.id == artist.id);
                    (artist.name.clone(), artist.thumb.clone(), artist, chosen)
                }) {
                    button {
                        key: "{artist.id}",
                        class: if chosen { "face chosen" } else { "face" },
                        aria_pressed: chosen,
                        onclick: move |_| {
                            let id = artist.id.clone();
                            if chosen {
                                picked.write().retain(|other| other.id != id);
                                return;
                            }
                            picked.write().push(artist.clone());
                            // Stays in the grid once the search is cleared, with similar ones right after it.
                            add_artists(shown, None, vec![artist.clone()]);
                            spawn(async move {
                                let alike = feed::like(&id).await;
                                add_artists(shown, Some(&id), alike);
                            });
                        },
                        span { img { src: "{face}", alt: "", loading: "lazy", draggable: false } i { Icon { shape: icons::CHECK } } }
                        b { "{name}" }
                    }
                }
            }
            if waiting {
                div { class: "spinner", role: "status", aria_label: "Lädt" }
            } else if list.is_none_or(|list| list.is_empty()) {
                p { "Keine Künstler gefunden" }
            }
        }
        div { class: "done",
            button {
                class: "start",
                onclick: move |_| {
                    state.changed(feed::pick(&picked.read()));
                    state.open_tab(View::Start);
                },
                if picked.read().is_empty() { "Überspringen" } else { "Fertig ({picked.read().len()} gewählt)" }
            }
        }
    }
}

/// Puts artists that are not shown yet at the end, or right after one of them.
fn add_artists(mut shown: Signal<Vec<Artist>>, after: Option<&str>, more: Vec<Artist>) {
    let mut shown = shown.write();
    let mut at = after.and_then(|id| shown.iter().position(|artist| artist.id == id)).map_or(shown.len(), |at| at + 1);
    for artist in more {
        if !shown.iter().any(|other| other.id == artist.id) {
            shown.insert(at, artist);
            at += 1;
        }
    }
}

#[component]
fn Row(shelf: Shelf) -> Element {
    rsx! {
        section { class: "shelf",
            if !shelf.over.is_empty() {
                small { "{shelf.over}" }
            }
            h2 { "{shelf.title}" }
            div { class: "cards",
                for (index, item) in shelf.items.into_iter().enumerate() {
                    Card { key: "{index}", item }
                }
            }
        }
    }
}

#[component]
fn Card(item: Item) -> Element {
    let mut state = app();
    let player = player();
    let (title, subtitle, thumb, round) = match &item {
        Item::Song(song) => (song.title.clone(), song.artist.clone(), song.thumb.clone(), false),
        Item::Page { kind, title, subtitle, thumb, .. } => (title.clone(), subtitle.clone(), thumb.clone(), *kind == Kind::Artist),
    };
    let is_song = matches!(item, Item::Song(_));
    let about = item.clone();
    rsx! {
        button {
            class: if round { "card artist" } else { "card" },
            onclick: move |_| match item.clone() {
                Item::Song(song) => player.tell.send(Command::Radio(song)),
                Item::Page { kind, id, .. } => state.open(View::Online { kind, id }),
            },
            oncontextmenu: move |event| {
                if let Item::Song(song) = &about {
                    let point = event.client_coordinates();
                    state.menu.set(Some(Menu { song: song.clone(), x: point.x + 240.0, y: point.y, from: None }));
                }
            },
            span { class: "art",
                img { src: thumb, alt: "", loading: "lazy", draggable: false }
                if is_song {
                    span { class: "play", Icon { shape: icons::PLAY_ARROW, size: 28 } }
                }
            }
            b { "{title}" }
            small { "{subtitle}" }
        }
    }
}

#[component]
fn Search() -> Element {
    let state = app();
    let player = player();
    let mut filter = use_signal(|| Filter::Songs);
    let found = use_resource(move || async move {
        let query = (state.searched)();
        if query.is_empty() {
            return None;
        }
        Some(youtube::search(&query, filter()).await)
    });
    if state.searched.read().is_empty() {
        return rsx! { Empty { icon: icons::SEARCH, text: "Suche nach Songs, Alben, Künstlern und Playlists" } };
    }
    // While the next answer is on its way the last one must not pass for it.
    let pending = *found.state().read() == UseResourceState::Pending;
    rsx! {
        div { class: "chips",
            for (kind, label) in Filter::ALL {
                button {
                    key: "{label}",
                    class: if filter() == kind { "chip chosen" } else { "chip glass" },
                    onclick: move |_| filter.set(kind),
                    "{label}"
                }
            }
        }
        match &*found.read() {
            _ if pending => rsx! { Loading {} },
            Some(Some(Ok(items))) if items.is_empty() => rsx! { Empty { icon: icons::SEARCH, text: "Nichts gefunden" } },
            Some(Some(Ok(items))) => rsx! {
                div { class: "rows",
                    for (index, item) in items.iter().cloned().enumerate() {
                        match item {
                            Item::Song(song) => rsx! {
                                SongRow { key: "{index}", song: song.clone(), play: move |_| player.tell.send(Command::Radio(song.clone())) }
                            },
                            Item::Page { kind, id, title, subtitle, thumb } => rsx! {
                                button { key: "{index}", class: "row", onclick: move |_| state.open(View::Online { kind, id: id.clone() }),
                                    img { class: if kind == Kind::Artist { "cover round" } else { "cover" }, src: thumb, alt: "", loading: "lazy" }
                                    span { class: "about", b { "{title}" } small { "{subtitle}" } }
                                }
                            },
                        }
                    }
                }
            },
            Some(Some(Err(problem))) => {
                let mut found = found;
                rsx! { Problem { text: problem.clone(), retry: move |_| found.restart() } }
            }
            _ => rsx! { Loading {} },
        }
    }
}

#[component]
fn SongRow(song: Song, play: EventHandler<()>, #[props(default)] from: Option<(i64, usize)>) -> Element {
    let mut state = app();
    let current = player().is_current(&song.id);
    let (about, pointed) = (song.clone(), song.clone());
    rsx! {
        div {
            class: if current { "row current" } else { "row" },
            role: "button",
            onclick: move |_| play.call(()),
            oncontextmenu: move |event| {
                let point = event.client_coordinates();
                state.menu.set(Some(Menu { song: pointed.clone(), x: point.x + 240.0, y: point.y, from }));
            },
            Cover { thumb: song.thumb.clone(), title: song.title.clone() }
            span { class: "about",
                b { "{song.title}" }
                small { "{song.artist}" }
            }
            if current {
                Icon { shape: icons::VOLUME_UP, size: 18 }
            }
            span { class: "length", "{song.length}" }
            button {
                class: "plain",
                aria_label: "Mehr zu {song.title}",
                onclick: move |event| {
                    event.stop_propagation();
                    let point = event.client_coordinates();
                    state.menu.set(Some(Menu { song: about.clone(), x: point.x, y: point.y, from }));
                },
                Icon { shape: icons::MORE_VERT }
            }
        }
    }
}

/// The picture, name and play buttons a list of songs starts with.
#[component]
fn Head(title: String, subtitle: String, songs: ReadSignal<Vec<Song>>, cover: Element, #[props(default = VNode::empty())] more: Element) -> Element {
    let player = player();
    let none = songs.read().is_empty();
    rsx! {
        div { class: "head",
            {cover}
            div {
                h1 { "{title}" }
                p { "{subtitle}" }
                div { class: "actions",
                    button { class: "round big glass", aria_label: "Zufällig abspielen", disabled: none, onclick: move |_| player.tell.send(Command::Shuffled(songs())),
                        Icon { shape: icons::SHUFFLE, size: 22 }
                    }
                    button { class: "start", disabled: none, onclick: move |_| player.tell.send(Command::Play(songs(), 0)),
                        Icon { shape: icons::PLAY_ARROW, size: 22 }
                        "Abspielen"
                    }
                    {more}
                }
            }
        }
    }
}

/// The liked songs, or with `plays` the most played ones.
#[component]
fn Collection(title: &'static str, icon: (&'static str, &'static str), colour: &'static str, plays: bool) -> Element {
    let state = app();
    let player = player();
    let list = use_memo(move || {
        (state.library)();
        if plays { store::most_played() } else { store::likes() }
    });
    rsx! {
        Head {
            title,
            subtitle: "Playlist · {songs(list.read().len())}",
            songs: list,
            cover: rsx! { span { class: "cover", style: "color: {colour}", Icon { shape: icon, size: 96 } } },
        }
        if list.read().is_empty() {
            Empty { icon, text: "Hier ist noch nichts" }
        }
        div { class: "rows",
            for (index, song) in list().into_iter().enumerate() {
                SongRow { key: "{index}-{song.id}", song, play: move |_| player.tell.send(Command::Play(list(), index)) }
            }
        }
    }
}

#[component]
fn Own(id: i64) -> Element {
    let mut state = app();
    let player = player();
    let list = use_memo(move || {
        (state.library)();
        store::playlist_songs(id)
    });
    let about = use_memo(move || {
        (state.library)();
        store::playlists().into_iter().find(|list| list.id == id)
    });
    let Some(playlist) = about() else {
        return rsx! { Empty { icon: icons::QUEUE_MUSIC, text: "Diese Playlist gibt es nicht mehr" } };
    };
    let (renamed, deleted) = (playlist.clone(), playlist.clone());
    rsx! {
        Head {
            title: playlist.title.clone(),
            subtitle: "Playlist · {songs(playlist.count)}",
            songs: list,
            cover: rsx! { Cover { thumb: playlist.thumb, title: playlist.title } },
            more: rsx! {
                button { class: "round big glass", aria_label: "Umbenennen", title: "Umbenennen", onclick: move |_| state.dialog.set(Some(Dialog::Rename(renamed.clone()))),
                    Icon { shape: icons::EDIT, size: 22 }
                }
                button { class: "round big glass", aria_label: "Löschen", title: "Löschen", onclick: move |_| state.dialog.set(Some(Dialog::Delete(deleted.clone()))),
                    Icon { shape: icons::DELETE, size: 22 }
                }
            },
        }
        if list.read().is_empty() {
            Empty { icon: icons::PLAYLIST_ADD, text: "Füge Songs über das Menü mit den drei Punkten hinzu" }
        }
        div { class: "rows",
            for (index, song) in list().into_iter().enumerate() {
                SongRow { key: "{index}-{song.id}", song, from: (id, index), play: move |_| player.tell.send(Command::Play(list(), index)) }
            }
        }
    }
}

#[component]
fn Online(kind: Kind, id: String) -> Element {
    let player = player();
    let mut page = use_signal(|| None::<Result<Page, String>>);
    let mut loader = use_resource(move || {
        let id = id.clone();
        async move {
            page.set(None);
            page.set(Some(youtube::page(&id).await));
            // Long playlists come in parts; the page is there from the first one on.
            loop {
                let token = page.peek().as_ref().and_then(|page| page.as_ref().ok()?.more.clone());
                let Some(token) = token else { break };
                let (songs, more) = youtube::page_more(&token).await.unwrap_or_default();
                if let Some(Ok(page)) = &mut *page.write() {
                    page.more = if songs.is_empty() { None } else { more };
                    page.songs.extend(songs);
                }
            }
        }
    });
    let songs = use_memo(move || match &*page.read() {
        Some(Ok(page)) => page.songs.clone(),
        _ => Vec::new(),
    });
    match &*page.read() {
        None => rsx! { Loading {} },
        Some(Err(problem)) => rsx! { Problem { text: problem.clone(), retry: move |_| loader.restart() } },
        Some(Ok(found)) => {
            let round = if kind == Kind::Artist { "cover round" } else { "cover" };
            rsx! {
                Head {
                    title: found.title.clone(),
                    subtitle: found.subtitle.clone(),
                    songs,
                    cover: rsx! { img { class: round, src: found.thumb.clone(), alt: "" } },
                }
                div { class: "rows",
                    for (index, song) in found.songs.iter().cloned().enumerate() {
                        SongRow { key: "{index}", song, play: move |_| player.tell.send(Command::Play(songs(), index)) }
                    }
                }
                for (index, shelf) in found.shelves.iter().enumerate() {
                    Row { key: "{index}", shelf: shelf.clone() }
                }
            }
        }
    }
}

#[component]
fn Library() -> Element {
    let mut state = app();
    let lists = use_memo(move || {
        (state.library)();
        store::playlists()
    });
    rsx! {
        h1 { class: "name", "Deine Bibliothek" }
        div { class: "grid",
            button { class: "card", onclick: move |_| state.dialog.set(Some(Dialog::Create)),
                span { class: "art new", Icon { shape: icons::ADD, size: 48 } }
                b { "Neue Playlist" }
            }
            for list in lists() {
                button { key: "{list.id}", class: "card", onclick: move |_| state.open(View::Own(list.id)),
                    span { class: "art", Cover { thumb: list.thumb.clone(), title: list.title.clone() } }
                    b { "{list.title}" }
                    small { "{songs(list.count)}" }
                }
            }
        }
    }
}

#[component]
fn Loading() -> Element {
    rsx! { div { class: "middle", div { class: "spinner", role: "status", aria_label: "Lädt" } } }
}

#[component]
fn Empty(icon: (&'static str, &'static str), #[props(into)] text: String) -> Element {
    rsx! { div { class: "middle", Icon { shape: icon, size: 48 } p { "{text}" } } }
}

#[component]
fn Problem(text: String, retry: EventHandler<MouseEvent>) -> Element {
    rsx! {
        div { class: "middle",
            p { "{text}" }
            button { class: "start", onclick: move |event| retry.call(event), "Nochmals versuchen" }
        }
    }
}

// ===== Player =====

#[component]
fn Capsule() -> Element {
    let mut state = app();
    let player = player();
    let Some(song) = player.song() else { return rsx! {} };
    let (second, length) = (player.time)();
    let part = if length > 0.0 { (second / length * 100.0).clamp(0.0, 100.0) } else { 0.0 };
    let liked = {
        (state.library)();
        store::is_liked(&song.id)
    };
    let repeat = (player.repeat)();
    let hearted = song.clone();
    rsx! {
        footer { class: "capsule glass",
            div { class: "transport",
                button { class: if (player.shuffle)() { "plain on" } else { "plain" }, aria_label: "Zufallswiedergabe", onclick: move |_| player.tell.send(Command::Shuffle),
                    Icon { shape: icons::SHUFFLE, size: 20 }
                }
                button { class: "plain", aria_label: "Vorheriger Song", onclick: move |_| player.tell.send(Command::Back),
                    Icon { shape: icons::SKIP_PREVIOUS }
                }
                button { class: "plain", aria_label: if (player.status)() == Status::Paused { "Abspielen" } else { "Pause" }, onclick: move |_| player.tell.send(Command::Toggle),
                    Icon { shape: if (player.status)() == Status::Paused { icons::PLAY_ARROW } else { icons::PAUSE }, size: 32 }
                }
                button { class: "plain", aria_label: "Nächster Song", onclick: move |_| player.tell.send(Command::Skip),
                    Icon { shape: icons::SKIP_NEXT }
                }
                button { class: if repeat == Repeat::Off { "plain" } else { "plain on" }, aria_label: "Wiederholen", onclick: move |_| player.tell.send(Command::Repeat),
                    Icon { shape: if repeat == Repeat::One { icons::REPEAT_ONE } else { icons::REPEAT }, size: 20 }
                }
            }
            i {}
            div { class: "track",
                div { class: "what",
                    Cover { thumb: song.thumb.clone(), title: song.title.clone() }
                    span { class: "about",
                        b { "{song.title}" }
                        small { "{song.artist}" }
                    }
                }
                div { class: "times",
                    span { "{clock(second)}" }
                    span { "−{clock(length - second)}" }
                }
                input {
                    class: if (player.status)() == Status::Loading { "line loading" } else { "line" },
                    r#type: "range",
                    aria_label: "Stelle im Song",
                    min: "0",
                    max: "100",
                    step: "0.1",
                    style: "--part: {part}%",
                    value: "{part}",
                    onchange: move |event| {
                        if let Ok(part) = event.value().parse::<f64>() {
                            player.tell.send(Command::Seek(part / 100.0 * length));
                        }
                    },
                }
            }
            i {}
            div { class: "extras",
                button {
                    class: if liked { "plain liked" } else { "plain" },
                    aria_label: if liked { "Aus Favoriten entfernen" } else { "Zu Favoriten" },
                    onclick: move |_| state.changed(store::set_liked(&hearted, !liked)),
                    Icon { shape: if liked { icons::FAVORITE } else { icons::FAVORITE_BORDER } }
                }
                if song.video {
                    button { class: "plain", aria_label: "Video zeigen", title: "Video zeigen", onclick: move |_| state.watching.set(true),
                        Icon { shape: icons::PLAY_CIRCLE }
                    }
                }
                button { class: if (state.queue_open)() { "plain on" } else { "plain" }, aria_label: "Warteschlange", onclick: move |_| state.queue_open.toggle(),
                    Icon { shape: icons::QUEUE_MUSIC }
                }
                Volume {}
                button { class: "plain", aria_label: "Wiedergabe schliessen", onclick: move |_| player.tell.send(Command::Close),
                    Icon { shape: icons::CLOSE }
                }
            }
        }
    }
}

#[component]
fn Volume() -> Element {
    let player = player();
    let mut before_mute = use_signal(|| 1.0);
    let volume = (player.volume)();
    rsx! {
        div { class: "volume",
            button { class: "plain", aria_label: if volume > 0.0 { "Ton aus" } else { "Ton ein" }, 
                onclick: move |_| {
                    if volume > 0.0 {
                        before_mute.set(volume);
                    }
                    player.tell.send(Command::Volume(if volume > 0.0 { 0.0 } else { before_mute() }));
                },
                Icon { shape: if volume == 0.0 { icons::VOLUME_OFF } else if volume < 0.5 { icons::VOLUME_DOWN } else { icons::VOLUME_UP } }
            }
            input {
                class: "line",
                r#type: "range",
                aria_label: "Lautstärke",
                min: "0",
                max: "100",
                style: "--part: {volume * 100.0}%",
                value: "{volume * 100.0}",
                oninput: move |event| {
                    if let Ok(volume) = event.value().parse::<f64>() {
                        player.tell.send(Command::Volume(volume / 100.0));
                    }
                },
            }
        }
    }
}

fn clock(seconds: f64) -> String {
    let all = seconds.max(0.0) as u64;
    let (hours, minutes, rest) = (all / 3600, all / 60 % 60, all % 60);
    if hours > 0 { format!("{hours}:{minutes:02}:{rest:02}") } else { format!("{minutes}:{rest:02}") }
}

#[component]
fn Queue() -> Element {
    let mut state = app();
    let player = player();
    rsx! {
        aside { class: "queue glass",
            div { class: "title",
                h2 { "Warteschlange" }
                button { class: "plain", aria_label: "Schliessen", onclick: move |_| state.queue_open.set(false), Icon { shape: icons::CLOSE } }
            }
            div { class: "rows",
                for (index, song) in (player.queue)().into_iter().enumerate() {
                    div {
                        key: "{index}-{song.id}",
                        class: if index == (player.at)() { "row current" } else { "row" },
                        role: "button",
                        onclick: move |_| player.tell.send(Command::Jump(index)),
                        Cover { thumb: song.thumb, title: song.title.clone() }
                        span { class: "about", b { "{song.title}" } small { "{song.artist}" } }
                        button {
                            class: "plain",
                            aria_label: "Aus der Warteschlange nehmen",
                            onclick: move |event| {
                                event.stop_propagation();
                                player.tell.send(Command::Remove(index));
                            },
                            Icon { shape: icons::CLOSE, size: 18 }
                        }
                    }
                }
            }
        }
    }
}

// ===== Menu and dialogs =====

#[component]
fn SongMenu(menu: Menu) -> Element {
    let mut state = app();
    let player = player();
    let mut choosing = use_signal(|| false);
    let liked = store::is_liked(&menu.song.id);
    let hideable = [(menu.song.id.clone(), "Diesen Song"), (menu.song.artist_id.clone(), "Diesen Künstler")]
        .into_iter()
        .filter(|(id, _)| !id.is_empty())
        .map(|(id, what)| (store::is_hidden(&id), id, what));
    let why = state.feed.read().as_ref().and_then(|feed| feed.reasons.get(&menu.song.id).cloned());
    let song = use_signal(|| menu.song.clone());
    let mut close = move || state.menu.set(None);
    rsx! {
        div { class: "behind", onclick: move |_| close() }
        // Kept inside the window, above the player.
        div {
            class: "menu glass",
            style: "left: max(8px, min({menu.x}px - 240px, 100vw - 268px)); top: max(8px, min({menu.y}px, 100vh - 456px))",
            if choosing() {
                button {
                    onclick: move |_| {
                        close();
                        state.dialog.set(Some(Dialog::Create));
                    },
                    Icon { shape: icons::ADD }
                    "Neue Playlist"
                }
                for list in store::playlists() {
                    button {
                        key: "{list.id}",
                        onclick: move |_| {
                            state.changed(store::add_to_playlist(list.id, &song()));
                            close();
                        },
                        Icon { shape: icons::PLAYLIST_ADD }
                        "{list.title}"
                    }
                }
            } else {
                button {
                    onclick: move |_| {
                        state.changed(store::set_liked(&song(), !liked));
                        close();
                    },
                    Icon { shape: if liked { icons::FAVORITE } else { icons::FAVORITE_BORDER } }
                    if liked { "Aus Favoriten entfernen" } else { "Gefällt mir" }
                }
                button { onclick: move |_| choosing.set(true),
                    Icon { shape: icons::PLAYLIST_ADD }
                    "Zu Playlist hinzufügen"
                }
                button {
                    onclick: move |_| {
                        player.tell.send(Command::Next(song()));
                        close();
                    },
                    Icon { shape: icons::PLAY_CIRCLE }
                    "Als Nächstes abspielen"
                }
                button {
                    onclick: move |_| {
                        player.tell.send(Command::Enqueue(song()));
                        close();
                    },
                    Icon { shape: icons::QUEUE_MUSIC }
                    "Zur Warteschlange hinzufügen"
                }
                if let Some((playlist, index)) = menu.from {
                    button {
                        onclick: move |_| {
                            state.changed(store::remove_from_playlist(playlist, index));
                            close();
                        },
                        Icon { shape: icons::DELETE }
                        "Aus Playlist entfernen"
                    }
                }
                for (hidden, id, what) in hideable {
                    button {
                        key: "{what}",
                        onclick: move |_| {
                            state.changed(if hidden { store::unhide(&id) } else { store::hide(&id, &song()) });
                            state.feed_wanted += 1;
                            state.say(if hidden { "Wird wieder vorgeschlagen" } else { "Wird nicht mehr vorgeschlagen" });
                            close();
                        },
                        Icon { shape: if hidden { icons::CHECK } else { icons::CLOSE } }
                        if hidden { "{what} wieder vorschlagen" } else { "{what} nicht vorschlagen" }
                    }
                }
                if let Some(why) = why {
                    p { small { "Warum sehe ich das?" } "{why}" }
                }
            }
        }
    }
}

#[component]
fn DialogBox(dialog: Dialog) -> Element {
    let mut state = app();
    let mut name = use_signal(|| match &dialog {
        Dialog::Rename(list) => list.title.clone(),
        _ => String::new(),
    });
    let asks_name = !matches!(dialog, Dialog::Delete(_));
    let (title, action) = match &dialog {
        Dialog::Create => ("Neue Playlist".to_owned(), "Erstellen"),
        Dialog::Rename(_) => ("Playlist umbenennen".to_owned(), "Speichern"),
        Dialog::Delete(list) => (format!("„{}“ löschen?", list.title), "Löschen"),
        Dialog::Choose(_) | Dialog::Ask(_) => return rsx! {},
    };
    let finish = use_callback(move |()| {
        let title = name.read().trim().to_owned();
        if asks_name && title.is_empty() {
            return;
        }
        let done = match &dialog {
            Dialog::Create => store::create_playlist(&title),
            Dialog::Rename(list) => store::rename_playlist(list.id, &title),
            Dialog::Delete(list) => {
                let (gone, done) = (View::Own(list.id), store::delete_playlist(list.id));
                if done {
                    state.views.write().retain(|view| *view != gone);
                }
                done
            }
            Dialog::Choose(_) | Dialog::Ask(_) => return,
        };
        state.changed(done);
        state.dialog.set(None);
    });
    rsx! {
        div { class: "behind dim", onclick: move |_| state.dialog.set(None) }
        div { class: "dialog glass", role: "dialog", aria_label: "{title}",
            h2 { "{title}" }
            if asks_name {
                input {
                    placeholder: "Name",
                    value: "{name}",
                    maxlength: "100",
                    onmounted: move |field| async move { _ = field.set_focus(true).await; },
                    oninput: move |event| name.set(event.value()),
                    onkeydown: move |event| {
                        match event.key() {
                            Key::Enter => finish.call(()),
                            // Escape still closes the dialog.
                            Key::Escape => return,
                            _ => {}
                        }
                        event.stop_propagation();
                    },
                }
            } else {
                p { "Die Songs selbst und deine Favoriten bleiben." }
            }
            div { class: "buttons",
                button { class: "text", onclick: move |_| state.dialog.set(None), "Abbrechen" }
                button { class: "start", disabled: asks_name && name.read().trim().is_empty(), onclick: move |_| finish.call(()), "{action}" }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_playlist_name_gets_the_colours_of_the_kotlin_app() {
        // "ab".hashCode() is 3105: low byte 33, next byte 12.
        assert_eq!(colours("ab"), (hsv(33.0 / 255.0 * 360.0, 0.7, 0.9), hsv(12.0 / 255.0 * 360.0, 0.7, 0.85)));
        // Pure red, fully saturated, is the same in both colour models.
        assert_eq!(hsv(0.0, 1.0, 1.0), "hsl(0.0 100.0% 50.0%)");
    }

    #[test]
    fn times_are_written_like_youtubes() {
        assert_eq!(clock(65.9), "1:05");
        assert_eq!(clock(3723.0), "1:02:03");
        assert_eq!(clock(-1.0), "0:00");
    }
}
