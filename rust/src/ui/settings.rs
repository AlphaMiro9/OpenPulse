//! The settings, and what the personal page has learned. Only what this app really has is listed.

use dioxus::core::spawn_forever;
use dioxus::desktop::window;

use super::*;

const COUNTRIES: &str = "AE AR AT AU AZ BA BD BE BG BH BO BR BY CA CH CL CO CR CY CZ DE DK DO DZ EC EE EG ES FI FR GB GE GH GR GT HK HN HR HU ID IE IL IN IQ IS IT JM JO JP KE KH KR KW KZ LA LB LI LK LT LU LV LY MA ME MK MT MX MY NG NI NL NO NP NZ OM PA PE PG PH PK PL PR PT PY QA RO RS RU SA SE SG SI SK SN SV TH TN TR TW TZ UA UG US UY VE VN YE ZA ZW";
const ZOOMS: [f64; 8] = [0.75, 0.9, 1.0, 1.1, 1.25, 1.5, 1.75, 2.0];
pub const SIZES: [u32; 7] = [2160, 1440, 1080, 720, 480, 360, 240];
const ACCENT: &str = "#8ecae6";

/// The largest picture wanted.
pub fn video_size() -> u32 {
    store::setting("video_size").and_then(|text| text.parse().ok()).unwrap_or(1080)
}

// ===== How large everything is =====

fn zoom() -> f64 {
    store::setting("zoom").and_then(|text| text.parse().ok()).filter(|zoom| ZOOMS.contains(zoom)).unwrap_or(1.0)
}

pub fn apply_zoom() {
    window().set_zoom_level(zoom());
}

fn set_zoom(state: State, zoom: f64) {
    state.set("zoom", &zoom.to_string());
    apply_zoom();
}

/// One step larger or smaller, or with 0 back to the usual size.
pub fn step_zoom(state: State, step: i32) {
    let at = ZOOMS.iter().position(|other| *other == zoom()).unwrap_or(2) as i32;
    let next = if step == 0 { 1.0 } else { ZOOMS[(at + step).clamp(0, ZOOMS.len() as i32 - 1) as usize] };
    set_zoom(state, next);
}

/// The chosen colour as the variables of the style sheet; nothing for the usual one.
pub fn accent_style() -> String {
    store::setting("accent").map_or_else(String::new, |colour| {
        format!(
            "--primary: oklch(from {colour} 0.82 min(c, 0.11) h); --on-primary: oklch(from {colour} 0.3 min(c, 0.07) h); --glow: oklch(from {colour} 0.245 min(c, 0.035) h)"
        )
    })
}

// ===== The page =====

/// A card of settings. Searched for by its own title, it shows all of them.
#[component]
fn Group(title: &'static str, children: Element) -> Element {
    let state = app();
    let found = fits(&state.sought.read(), title);
    rsx! {
        section { class: if found { "group whole" } else { "group" },
            small { "{title}" }
            div { {children} }
        }
    }
}

/// One setting: a switch with `on`, otherwise something to click.
#[component]
fn Line(
    title: String,
    text: String,
    #[props(default)] on: Option<bool>,
    #[props(default)] onclick: EventHandler<()>,
    #[props(default = VNode::empty())] children: Element,
) -> Element {
    let state = app();
    let sought = state.sought.read();
    let class = if fits(&sought, &title) || fits(&sought, &text) { "line-of" } else { "line-of off" };
    rsx! {
        div { class,
            button { role: if on.is_some() { "switch" }, aria_checked: on.map(|on| on.to_string()), onclick: move |_| onclick.call(()),
                span { class: "about",
                    b { "{title}" }
                    small { "{text}" }
                }
                if on.is_some() {
                    span { class: "switch" }
                }
            }
            {children}
        }
    }
}

fn fits(sought: &str, text: &str) -> bool {
    text.to_lowercase().contains(&sought.trim().to_lowercase())
}

/// A switch that is only written down; what heeds it reads it itself.
#[component]
fn Toggle(name: &'static str, title: &'static str, text: &'static str, #[props(default)] changed: EventHandler<()>) -> Element {
    let state = app();
    (state.settings)();
    let on = store::is_on(name);
    rsx! {
        Line { title, text, on, onclick: move |_| {
            state.set(name, if on { "off" } else { "on" });
            changed.call(());
        } }
    }
}

fn megabytes(size: u64) -> String {
    format!("{:.1} MB", size as f64 / 1_000_000.0).replace('.', ",")
}

#[component]
pub fn Settings() -> Element {
    let mut state = app();
    let player = player();
    (state.settings)();
    let country = youtube::country();
    // The web view knows the countries' names.
    let names = use_resource(|| async {
        let code = format!("const names = new Intl.DisplayNames('de', {{type: 'region'}}); return '{COUNTRIES}'.split(' ').map(code => [code, names.of(code)]).sort((a, b) => a[1].localeCompare(b[1], 'de'))");
        document::eval(&code).join::<Vec<(String, String)>>().await.unwrap_or_default()
    });
    let countries = names.read().clone().unwrap_or_default();
    let country_name = countries.iter().find(|(code, _)| *code == country).map_or(country.clone(), |(_, name)| name.clone());
    let refresh = use_callback(move |()| {
        feed::forget();
        state.feed_wanted += 1;
    });
    let reload = use_callback(move |code: String| {
        state.set("country", &code);
        state.lists.write().clear();
        refresh.call(());
        spawn_forever(async move {
            state.home.set(None);
            state.home.set(Some(youtube::home().await));
        });
    });
    let low = store::setting("quality").as_deref() == Some("low");
    let (quality_low, quality_high) = ("Low - 66kps", "Medium - 129kps");
    let size = video_size();
    let zoomed = zoom();
    let step = ZOOMS.iter().position(|other| *other == zoomed).unwrap_or(2);
    let accent = store::setting("accent");
    let plain = store::setting("system_font").as_deref() == Some("on");
    let covers = store::folder().join("webview").join("EBWebView").join("Default").join("Cache");
    let library = store::folder().join("openpulse.db");

    rsx! {
        div { class: "settings",
            h1 { class: "name", "Einstellungen" }
            Group { title: "Oberfläche",
                Line { title: "Akzentfarbe", text: if accent.is_some() { "Eigene" } else { "Standard" },
                    div { class: "beside",
                        if accent.is_some() {
                            button { class: "chip small glass", onclick: move |_| {
                                store::unset("accent");
                                state.settings += 1;
                            }, "Standard" }
                        }
                        input {
                            r#type: "color",
                            aria_label: "Eigene Farbe",
                            value: accent.unwrap_or_else(|| ACCENT.to_owned()),
                            onchange: move |event| state.set("accent", &event.value()),
                        }
                    }
                }
                Line { title: "Systemschrift verwenden", text: "Texte in der Schrift deines Geräts statt in Poppins anzeigen", on: plain,
                    onclick: move |_| state.set("system_font", if plain { "off" } else { "on" }),
                }
                Line { title: "Anzeigegrösse", text: "Alles im Fenster grösser oder kleiner machen. Geht auch mit Strg + und Strg −.",
                    div { class: "below",
                        input {
                            class: "line",
                            r#type: "range",
                            aria_label: "Anzeigegrösse",
                            min: "0",
                            max: "{ZOOMS.len() - 1}",
                            style: "--part: {step as f64 / (ZOOMS.len() - 1) as f64 * 100.0}%",
                            value: "{step}",
                            onchange: move |event| {
                                if let Some(zoom) = event.value().parse::<usize>().ok().and_then(|step| ZOOMS.get(step)) {
                                    set_zoom(state, *zoom);
                                }
                            },
                        }
                        span { "{zoomed * 100.0:.0} %" }
                    }
                }
            }
            Group { title: "Inhalt",
                Line { title: "Inhaltsland", text: country_name, onclick: move |_| {
                    state.dialog.set(Some(Dialog::Choose(Choice { title: "Inhaltsland", options: countries.clone(), chosen: country.clone(), done: reload })));
                } }
                Line { title: "Qualität", text: if low { quality_low } else { quality_high }, onclick: move |_| {
                    state.choose(
                        "Qualität",
                        vec![("low".to_owned(), quality_low.to_owned()), ("high".to_owned(), quality_high.to_owned())],
                        if low { "low" } else { "high" },
                        Callback::new(move |quality: String| state.set("quality", &quality)),
                    );
                } }
                Line { title: "Videoqualität", text: "{size}p", onclick: move |_| {
                    state.choose(
                        "Videoqualität",
                        SIZES.iter().map(|size| (size.to_string(), format!("{size}p"))).collect(),
                        &size.to_string(),
                        Callback::new(move |size: String| state.set("video_size", &size)),
                    );
                } }
            }
            Group { title: "Audio",
                Toggle { name: "even", title: "Lautstärke normalisieren", text: "Alle Songs gleich laut abspielen", changed: move |_| player.tell.send(Command::Settings) }
            }
            Group { title: "Wiedergabe",
                Toggle { name: "modes", title: "Wiedergabestatus speichern", text: "Zufallswiedergabe und Wiederholung merken" }
            }
            Group { title: "Persönliche Vorschläge",
                Toggle {
                    name: "personal",
                    title: "Startseite nach deinem Geschmack",
                    text: "Wird nur auf diesem Gerät berechnet, aus dem, was du hörst, magst und überspringst. Die Analyse wird nie irgendwohin gesendet.",
                    changed: refresh,
                }
                Line { title: "Deine Lieblingskünstler", text: "Künstler wählen, auf denen deine Startseite aufbaut", onclick: move |_| state.open(View::Artists) }
                Line { title: "Was OpenPulse gelernt hat", text: "Ansehen und herausnehmen, was nicht passt", onclick: move |_| state.open(View::Learned) }
                Line { title: "Vorschläge zurücksetzen", text: "Lernt wieder von vorne. Likes, Playlists und Hörverlauf bleiben.", onclick: move |_| {
                    state.ask(
                        "Vorschläge zurücksetzen",
                        "OpenPulse vergisst alles, worauf die Vorschläge aufbauen, auch gewählte Künstler und ausgeblendete Songs. Likes, Playlists und dein Hörverlauf bleiben.",
                        "Zurücksetzen",
                        Callback::new(move |()| {
                            state.changed(store::forget_taste());
                            refresh.call(());
                        }),
                    );
                } }
            }
            Group { title: "Hörverlauf",
                Toggle { name: "listening", title: "Hörverlauf lokal aufzeichnen", text: "Speichert nur auf diesem Gerät, was du hörst und ansiehst. „Meistgespielt“ und die Vorschläge brauchen das" }
                Line { title: "Hörverlauf löschen", text: "Löscht, was du gehört hast, und entfernt Songs, die sonst nirgends in der App vorkommen", onclick: move |_| {
                    state.ask(
                        "Hörverlauf löschen",
                        "„Meistgespielt“ wird leer und die Vorschläge verlieren, was sie aus dem Hören gelernt haben. Das lässt sich nicht rückgängig machen. Favoriten und Playlists bleiben.",
                        "Löschen",
                        Callback::new(move |()| {
                            state.changed(store::clear_listens());
                            refresh.call(());
                        }),
                    );
                } }
            }
            Group { title: "Speicher",
                Line { title: "Cover-Cache", text: megabytes(store::size(&covers)), onclick: move |_| {
                    state.ask(
                        "Cover-Cache leeren",
                        "Die Bilder werden beim nächsten Ansehen neu geladen.",
                        "Leeren",
                        Callback::new(move |()| {
                            let done = window().webview.clear_all_browsing_data().is_ok();
                            state.say(if done { "Der Cover-Cache wird geleert" } else { "Das hat nicht geklappt" });
                        }),
                    );
                } }
                Line { title: "App-Datenbank", text: "{megabytes(store::size(&library))} · Favoriten, Playlists und Verlauf" }
            }
            Group { title: "Über uns",
                Line { title: "OpenPulse Rust", text: concat!("Version ", env!("CARGO_PKG_VERSION"), " · eine frühe Fassung für Windows") }
                Line { title: "OpenPulse auf GitHub", text: "Quellcode, Updates und Downloads", onclick: move |_| open_link("https://github.com/AlphaMiro9/OpenPulse") }
                Line { title: "Fehler melden", text: "Fehler gefunden oder eine Idee? Schreib uns auf GitHub", onclick: move |_| open_link("https://github.com/AlphaMiro9/OpenPulse/issues") }
                Line { title: "Basiert auf", text: "SimpMusic (Musik-Teil, von maxrave-dev), FreeTube (Vorbild für den Video-Teil) und den Bibliotheken Dioxus, Tokio, reqwest, Serde und SQLite. Danke an ihre Entwickler! OpenPulse steht unter der GPL-3.0." }
            }
        }
    }
}

/// In the user's own browser.
fn open_link(address: &str) {
    _ = webbrowser::open(address);
}

// ===== What was learned =====

#[component]
pub fn Learned() -> Element {
    let mut state = app();
    let learned = use_memo(move || {
        (state.library)();
        (feed::learned(), store::hidden())
    });
    let (known, hidden) = learned();
    let mut change = move |done: bool| {
        state.changed(done);
        state.feed_wanted += 1;
    };
    rsx! {
        h1 { class: "name", "Was OpenPulse gelernt hat" }
        p { class: "hint",
            if known.artists.is_empty() && known.songs.is_empty() {
                "Noch nichts. Hör etwas Musik oder wähle deine Lieblingskünstler."
            } else {
                "Darauf baut deine Startseite auf, das Stärkste zuerst. Mit dem Kreuz nimmst du etwas aus den Vorschlägen."
            }
        }
        for (title, round, entries) in [("Künstler", true, known.artists), ("Songs", false, known.songs)] {
            if !entries.is_empty() {
                h2 { class: "name", "{title}" }
                div { class: "rows",
                    for (song, name, about, id) in entries.into_iter().map(|song| if round {
                        (song.clone(), song.artist, String::new(), song.artist_id)
                    } else {
                        (song.clone(), song.title, song.artist, song.id)
                    }) {
                        div { key: "{id}", class: "row still",
                            if round {
                                span { class: "cover round", "{name.chars().next().unwrap_or('?')}" }
                            } else {
                                Cover { thumb: song.thumb.clone(), title: name.clone() }
                            }
                            span { class: "about", b { "{name}" } if !about.is_empty() { small { "{about}" } } }
                            button { class: "plain", aria_label: "{name} nicht vorschlagen", title: "Nicht vorschlagen", onclick: move |_| change(store::hide(&id, &song)),
                                Icon { shape: icons::CLOSE, size: 20 }
                            }
                        }
                    }
                }
            }
        }
        if !hidden.is_empty() {
            h2 { class: "name", "Nicht vorgeschlagen" }
            div { class: "rows",
                for (id, name) in hidden {
                    div { key: "{id}", class: "row still",
                        span { class: "about", b { "{name}" } }
                        button { class: "chip small glass", onclick: move |_| change(store::unhide(&id)), "Zurückholen" }
                    }
                }
            }
        }
    }
}

// ===== Dialogs =====

/// One of several to pick.
#[derive(Clone, PartialEq)]
pub struct Choice {
    pub title: &'static str,
    /// What is stored, and what is shown.
    pub options: Vec<(String, String)>,
    pub chosen: String,
    pub done: Callback<String>,
}

#[component]
pub fn ChoiceBox(choice: Choice) -> Element {
    let mut state = app();
    rsx! {
        div { class: "behind dim", onclick: move |_| state.dialog.set(None) }
        div { class: "dialog glass", role: "dialog", aria_label: "{choice.title}",
            h2 { "{choice.title}" }
            div { class: "options", role: "radiogroup",
                for (value, name) in choice.options {
                    button {
                        key: "{value}",
                        class: if value == choice.chosen { "chosen" },
                        role: "radio",
                        onmounted: {
                            let chosen = value == choice.chosen;
                            move |option: MountedEvent| async move {
                                if chosen {
                                    _ = option.scroll_to(ScrollBehavior::Instant).await;
                                }
                            }
                        },
                        aria_checked: if value == choice.chosen { "true" } else { "false" },
                        onclick: move |_| {
                            state.dialog.set(None);
                            choice.done.call(value.clone());
                        },
                        i {}
                        "{name}"
                    }
                }
            }
            div { class: "buttons",
                button { class: "text", onclick: move |_| state.dialog.set(None), "Abbrechen" }
            }
        }
    }
}

/// Something that wants a yes first.
#[derive(Clone, PartialEq)]
pub struct Question {
    pub title: &'static str,
    pub text: &'static str,
    pub action: &'static str,
    pub done: Callback<()>,
}

#[component]
pub fn QuestionBox(question: Question) -> Element {
    let mut state = app();
    rsx! {
        div { class: "behind dim", onclick: move |_| state.dialog.set(None) }
        div { class: "dialog glass", role: "dialog", aria_label: "{question.title}",
            h2 { "{question.title}" }
            p { "{question.text}" }
            div { class: "buttons",
                button { class: "text", onclick: move |_| state.dialog.set(None), "Abbrechen" }
                button {
                    class: "start",
                    onclick: move |_| {
                        state.dialog.set(None);
                        question.done.call(());
                    },
                    "{question.action}"
                }
            }
        }
    }
}
