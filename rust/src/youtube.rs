//! YouTube and YouTube Music, without an account: start page, search, playlists, radio and streams.

use std::sync::OnceLock;
use std::time::Duration;

use reqwest::Client;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use tokio::sync::OnceCell;

const MUSIC: &str = "https://music.youtube.com/youtubei/v1";
const YOUTUBE: &str = "https://www.youtube.com/youtubei/v1";
const BROWSER: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36";

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize, Default)]
pub struct Song {
    pub id: String,
    pub title: String,
    pub artist: String,
    pub thumb: String,
    /// "3:45", as YouTube writes it; empty when unknown.
    pub length: String,
    /// The main artist's page; empty when unknown.
    #[serde(default)]
    pub artist_id: String,
    /// From the videos part: it has a picture, and is no music to learn from.
    #[serde(default)]
    pub video: bool,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Kind {
    Playlist,
    Album,
    Artist,
}

#[derive(Debug, Clone, PartialEq)]
pub enum Item {
    Song(Song),
    /// Something with a page of its own.
    Page {
        kind: Kind,
        id: String,
        title: String,
        subtitle: String,
        thumb: String,
    },
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct Shelf {
    /// The small line above the title.
    pub over: String,
    pub title: String,
    pub items: Vec<Item>,
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct Page {
    pub title: String,
    pub subtitle: String,
    pub thumb: String,
    pub songs: Vec<Song>,
    pub shelves: Vec<Shelf>,
    /// Token of the rest, for lists longer than one answer.
    pub more: Option<String>,
}

#[derive(Debug, Clone, PartialEq)]
pub struct Stream {
    pub url: String,
    /// 1.0, or less for a song mastered louder than YouTube plays it.
    pub gain: f64,
    /// The moving pictures, one for each size, the largest first.
    pub pictures: Vec<Picture>,
}

/// A picture without sound.
#[derive(Debug, Clone, PartialEq)]
pub struct Picture {
    /// "1080p60", as YouTube calls it.
    pub label: String,
    /// The number in it.
    pub size: u32,
    pub url: String,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Filter {
    Songs,
    Albums,
    Artists,
    Playlists,
}

impl Filter {
    pub const ALL: [(Filter, &str); 4] = [
        (Filter::Songs, "Songs"),
        (Filter::Albums, "Alben"),
        (Filter::Artists, "Künstler"),
        (Filter::Playlists, "Playlists"),
    ];

    fn params(self) -> &'static str {
        match self {
            Filter::Songs => "EgWKAQIIAWoMEA4QChADEAQQCRAF",
            Filter::Albums => "EgWKAQIYAWoMEA4QChADEAQQCRAF",
            Filter::Artists => "EgWKAQIgAWoMEA4QChADEAQQCRAF",
            Filter::Playlists => "EgeKAQQoADgBagwQDhAKEAMQBBAJEAU%3D",
        }
    }
}

// ===== Requests =====

/// The country whose start page and charts are shown.
pub fn country() -> String {
    crate::store::setting("country").unwrap_or_else(|| "CH".to_owned())
}

pub fn http() -> &'static Client {
    static CLIENT: OnceLock<Client> = OnceLock::new();
    CLIENT.get_or_init(|| {
        Client::builder()
            .timeout(Duration::from_secs(20))
            .build()
            .expect("the system's TLS")
    })
}

/// The anonymous visitor id every request carries, asked for once.
async fn visitor() -> Result<&'static str, String> {
    static VISITOR: OnceCell<String> = OnceCell::const_new();
    VISITOR
        .get_or_try_init(|| async {
            let body = json!({"context": {"client": web("WEB", "2.20261210.01.00")}});
            let answer = send(&format!("{YOUTUBE}/visitor_id"), BROWSER, None, &body).await?;
            answer["responseContext"]["visitorData"]
                .as_str()
                .map(str::to_owned)
                .ok_or_else(|| "YouTube gab keine Antwort".to_owned())
        })
        .await
        .map(String::as_str)
}

fn web(name: &str, version: &str) -> Value {
    json!({"clientName": name, "clientVersion": version, "hl": "de", "gl": country()})
}

async fn send(url: &str, agent: &str, visitor: Option<&str>, body: &Value) -> Result<Value, String> {
    let mut request = http()
        .post(url)
        .query(&[("prettyPrint", "false")])
        .header("User-Agent", agent)
        .json(body);
    if let Some(id) = visitor {
        request = request.header("X-Goog-Visitor-Id", id);
    }
    if url.starts_with(MUSIC) {
        request = request.header("Origin", "https://music.youtube.com");
    }
    let answer = request.send().await.map_err(offline)?;
    if !answer.status().is_success() {
        return Err(format!("YouTube antwortet mit Fehler {}", answer.status().as_u16()));
    }
    answer.json().await.map_err(offline)
}

fn offline(error: reqwest::Error) -> String {
    if error.is_connect() || error.is_timeout() {
        "Keine Verbindung zu YouTube".to_owned()
    } else {
        "YouTube hat unverständlich geantwortet".to_owned()
    }
}

async fn music(path: &str, mut body: Value) -> Result<Value, String> {
    let visitor = visitor().await?;
    let mut client = web("WEB_REMIX", "1.20260304.03.00");
    client["visitorData"] = visitor.into();
    body["context"] = json!({"client": client});
    send(&format!("{MUSIC}/{path}"), BROWSER, Some(visitor), &body).await
}

/// A request to youtube.com itself, for the videos part.
pub async fn youtube(path: &str, mut body: Value) -> Result<Value, String> {
    let visitor = visitor().await?;
    let mut client = web("WEB", "2.20261210.01.00");
    client["visitorData"] = visitor.into();
    body["context"] = json!({"client": client});
    send(&format!("{YOUTUBE}/{path}"), BROWSER, Some(visitor), &body).await
}

// ===== What the app asks for =====

pub async fn home() -> Result<Vec<Shelf>, String> {
    let first = music("browse", json!({"browseId": "FEmusic_home"})).await?;
    let mut shelves = shelves(&first);
    // The first answer holds three shelves; the next one fills the page.
    if let Some(token) = continuation(&first)
        && let Ok(rest) = music("browse", json!({"continuation": token})).await
    {
        shelves.extend(self::shelves(&rest));
    }
    Ok(shelves)
}

pub async fn search(query: &str, filter: Filter) -> Result<Vec<Item>, String> {
    let answer = music("search", json!({"query": query, "params": filter.params()})).await?;
    Ok(all(&answer, "musicResponsiveListItemRenderer")
        .into_iter()
        .filter_map(row)
        .collect())
}

/// A playlist, an album or an artist.
pub async fn page(id: &str) -> Result<Page, String> {
    let answer = music("browse", json!({"browseId": id})).await?;
    let header = ["musicResponsiveHeaderRenderer", "musicImmersiveHeaderRenderer", "musicVisualHeaderRenderer", "musicDetailHeaderRenderer"]
        .iter()
        .find_map(|name| first(&answer, name))
        .unwrap_or(&Value::Null);
    let thumb = image(header);
    let by = text(&header["straplineTextOne"]);
    let mut songs: Vec<Song> = ["musicPlaylistShelfRenderer", "musicShelfRenderer"]
        .iter()
        .flat_map(|name| all(&answer, name))
        .flat_map(|shelf| all(shelf, "musicResponsiveListItemRenderer"))
        .filter_map(song_row)
        .collect();
    // An album's rows leave out what its header already says.
    for song in &mut songs {
        if song.thumb.is_empty() {
            song.thumb = thumb.clone();
        }
        if song.artist.is_empty() {
            song.artist = by.clone();
            song.artist_id = artist_id(&header["straplineTextOne"]);
        }
    }
    Ok(Page {
        title: text(&header["title"]),
        subtitle: [by, text(&header["subtitle"]), text(&header["secondSubtitle"])]
            .into_iter()
            .filter(|part| !part.is_empty())
            .collect::<Vec<_>>()
            .join(" • "),
        thumb,
        songs,
        shelves: shelves(&answer),
        more: first(&answer, "musicPlaylistShelfRenderer").and_then(continuation),
    })
}

/// The next part of a long playlist, and the token of the part after it.
pub async fn page_more(token: &str) -> Result<(Vec<Song>, Option<String>), String> {
    let answer = music("browse", json!({"continuation": token})).await?;
    let songs = all(&answer, "musicResponsiveListItemRenderer")
        .into_iter()
        .filter_map(song_row)
        .collect();
    Ok((songs, continuation(&answer)))
}

/// Songs that go with this one; the first is the song itself.
pub async fn radio(id: &str) -> Result<Vec<Song>, String> {
    let body = json!({"videoId": id, "playlistId": format!("RDAMVM{id}"), "isAudioOnly": true});
    let answer = music("next", body).await?;
    Ok(all(&answer, "playlistPanelVideoRenderer")
        .into_iter()
        .filter_map(|row| {
            Some(Song {
                id: row["videoId"].as_str()?.to_owned(),
                title: text(&row["title"]),
                artist: before_dot(&text(&row["longBylineText"])),
                thumb: image(row),
                length: text(&row["lengthText"]),
                artist_id: artist_id(&row["longBylineText"]),
                video: false,
            })
        })
        .collect())
}

/// The artists heard most, here first and then in the whole world.
pub async fn top_artists() -> Vec<Item> {
    let mut found: Vec<Item> = Vec::new();
    for country in [country().as_str(), "ZZ"] {
        let body = json!({"browseId": "FEmusic_charts", "formData": {"selectedValues": [country]}});
        let Ok(answer) = music("browse", body).await else { continue };
        for item in shelves(&answer).into_iter().flat_map(|shelf| shelf.items) {
            if matches!(item, Item::Page { kind: Kind::Artist, .. }) && !found.contains(&item) {
                found.push(item);
            }
        }
    }
    found
}

/// The music videos most watched in the country.
pub async fn video_charts() -> Result<Vec<Song>, String> {
    let answer = music("browse", json!({"browseId": "FEmusic_charts", "formData": {"selectedValues": [country()]}})).await?;
    // The last of its lists is the longest.
    let lists = shelves(&answer).into_iter().flat_map(|shelf| shelf.items).filter_map(|item| match item {
        Item::Page { kind: Kind::Playlist, id, .. } => Some(id),
        _ => None,
    });
    let list = lists.last().ok_or("Für dieses Land gibt es keine Charts")?;
    Ok(page(&list).await?.songs)
}

/// Clients that are given ready-to-play addresses, the best first.
const PLAYERS: [Player; 2] = [
    Player {
        name: "VISIONOS",
        number: "101",
        version: "0.1",
        model: "RealityDevice14,1",
        system: "visionOS",
        system_version: "1.3.21O771",
        agent: "com.google.visionos.youtube/0.1(RealityDevice14,1; U; CPU visionOS 1_3_21O771 like Mac OS X; US)",
    },
    Player {
        name: "IOS_PRODUCER",
        number: "92",
        version: "0.147.945",
        model: "iPhone16,2",
        system: "iPhone",
        system_version: "18.3.2.22D82",
        agent: "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
    },
];

struct Player {
    name: &'static str,
    number: &'static str,
    version: &'static str,
    model: &'static str,
    system: &'static str,
    system_version: &'static str,
    agent: &'static str,
}

/// The sound of a song. `attempt` 0 asks the best client, 1 the next one; None when there is no other.
pub async fn stream(id: &str, attempt: usize) -> Option<Result<Stream, String>> {
    let player = PLAYERS.get(attempt)?;
    Some(ask(player, id).await)
}

async fn ask(player: &Player, id: &str) -> Result<Stream, String> {
    let visitor = visitor().await?;
    let body = json!({
        "context": {"client": {
            "clientName": player.name, "clientVersion": player.version,
            "deviceMake": "Apple", "deviceModel": player.model,
            "osName": player.system, "osVersion": player.system_version,
            "hl": "de", "gl": country(), "visitorData": visitor,
        }},
        "videoId": id, "contentCheckOk": true, "racyCheckOk": true,
    });
    let answer: Value = http()
        .post(format!("{YOUTUBE}/player"))
        .query(&[("prettyPrint", "false")])
        .header("User-Agent", player.agent)
        .header("X-Goog-Visitor-Id", visitor)
        .header("X-YouTube-Client-Name", player.number)
        .header("X-YouTube-Client-Version", player.version)
        .json(&body)
        .send()
        .await
        .map_err(offline)?
        .json()
        .await
        .map_err(offline)?;
    let status = &answer["playabilityStatus"];
    if status["status"] != "OK" {
        let reason = status["reason"].as_str().unwrap_or("Dieses Lied lässt sich nicht abspielen");
        return Err(reason.to_owned());
    }
    sound(&answer, crate::store::setting("quality").as_deref() == Some("low")).ok_or_else(|| "YouTube gab keinen Ton für dieses Lied".to_owned())
}

/// The best sound of a player answer, in the original language where there are several.
fn sound(answer: &Value, low: bool) -> Option<Stream> {
    let best = answer["streamingData"]["adaptiveFormats"]
        .as_array()?
        .iter()
        .filter(|format| format["mimeType"].as_str().is_some_and(|kind| kind.starts_with("audio/")) && format["url"].is_string())
        .max_by_key(|format| {
            let original = format["audioTrack"]["audioIsDefault"].as_bool().unwrap_or(true);
            let bitrate = format["bitrate"].as_i64().unwrap_or(0);
            // With little data wanted, the best of the small ones, and of large ones the smallest.
            let small = bitrate < 90_000;
            (original, !low || small, if low && !small { -bitrate } else { bitrate })
        })?;
    let loudness = best["loudnessDb"].as_f64().unwrap_or(0.0).max(0.0);
    Some(Stream {
        url: best["url"].as_str()?.to_owned(),
        gain: 10f64.powf(-loudness / 20.0),
        pictures: pictures(answer),
    })
}

fn pictures(answer: &Value) -> Vec<Picture> {
    let mut found: Vec<(bool, Picture)> = Vec::new();
    for format in answer["streamingData"]["adaptiveFormats"].as_array().into_iter().flatten() {
        let (Some(kind), Some(url), Some(label)) = (format["mimeType"].as_str(), format["url"].as_str(), format["qualityLabel"].as_str()) else { continue };
        let Some(size) = label.split('p').next().and_then(|size| size.parse().ok()) else { continue };
        // Every computer has hardware for the one; beyond 1080p there is only the other.
        let easy = kind.contains("avc1");
        if !easy && !kind.contains("vp9") {
            continue;
        }
        let picture = Picture { label: label.to_owned(), size, url: url.to_owned() };
        match found.iter_mut().find(|(_, other)| other.size == size) {
            Some(other) if easy && !other.0 => *other = (easy, picture),
            Some(_) => {}
            None => found.push((easy, picture)),
        }
    }
    found.sort_by_key(|(_, picture)| std::cmp::Reverse(picture.size));
    found.into_iter().map(|(_, picture)| picture).collect()
}

// ===== Reading the answers =====

/// Every value stored under `name`, at any depth, in the order of the page.
pub fn all<'a>(value: &'a Value, name: &str) -> Vec<&'a Value> {
    fn walk<'a>(value: &'a Value, name: &str, found: &mut Vec<&'a Value>) {
        match value {
            Value::Object(fields) => {
                for (key, inner) in fields {
                    if key == name { found.push(inner) } else { walk(inner, name, found) }
                }
            }
            Value::Array(items) => items.iter().for_each(|item| walk(item, name, found)),
            _ => {}
        }
    }
    let mut found = Vec::new();
    walk(value, name, &mut found);
    found
}

pub fn first<'a>(value: &'a Value, name: &str) -> Option<&'a Value> {
    all(value, name).into_iter().next()
}

/// The text of a `runs` list.
pub fn text(value: &Value) -> String {
    value["runs"]
        .as_array()
        .map(|runs| runs.iter().filter_map(|run| run["text"].as_str()).collect())
        .unwrap_or_default()
}

/// The first artist a `runs` list links to.
fn artist_id(value: &Value) -> String {
    let links = value["runs"].as_array().into_iter().flatten();
    links
        .filter_map(|run| run["navigationEndpoint"]["browseEndpoint"]["browseId"].as_str())
        .find(|id| id.starts_with("UC"))
        .unwrap_or_default()
        .to_owned()
}

fn before_dot(text: &str) -> String {
    text.split(" • ").next().unwrap_or_default().to_owned()
}

/// The largest cover, in a size that stays sharp on large cards.
pub fn image(value: &Value) -> String {
    all(value, "thumbnails")
        .first()
        .and_then(|list| list.as_array()?.last()?["url"].as_str())
        .map(sharp)
        .unwrap_or_default()
}

fn sharp(url: &str) -> String {
    match url.rfind("=w") {
        Some(at) if url.contains("googleusercontent.com") || url.contains("ggpht.com") => format!("{}=w544-h544-l90-rj", &url[..at]),
        _ => url.to_owned(),
    }
}

fn continuation(value: &Value) -> Option<String> {
    first(value, "nextContinuationData")
        .and_then(|next| next["continuation"].as_str())
        .or_else(|| all(value, "continuationCommand").into_iter().find_map(|next| next["token"].as_str()))
        .map(str::to_owned)
}

fn shelves(answer: &Value) -> Vec<Shelf> {
    all(answer, "musicCarouselShelfRenderer")
        .into_iter()
        .filter_map(|shelf| {
            let header = &shelf["header"]["musicCarouselShelfBasicHeaderRenderer"];
            let items: Vec<Item> = shelf["contents"]
                .as_array()?
                .iter()
                .filter_map(|entry| match entry.get("musicTwoRowItemRenderer") {
                    Some(card) => self::card(card),
                    None => row(entry.get("musicResponsiveListItemRenderer")?),
                })
                .collect();
            (!items.is_empty()).then(|| Shelf {
                over: text(&header["strapline"]),
                title: text(&header["title"]),
                items,
            })
        })
        .collect()
}

fn card(card: &Value) -> Option<Item> {
    let title = text(&card["title"]);
    let subtitle = text(&card["subtitle"]);
    let thumb = image(&card["thumbnailRenderer"]);
    let target = &card["navigationEndpoint"];
    if let Some(id) = target["watchEndpoint"]["videoId"].as_str() {
        return Some(Item::Song(Song {
            id: id.to_owned(),
            title,
            artist: before_dot(&subtitle),
            thumb,
            length: String::new(),
            artist_id: artist_id(&card["subtitle"]),
            video: false,
        }));
    }
    page_link(target, title, subtitle, thumb)
}

fn page_link(target: &Value, title: String, subtitle: String, thumb: String) -> Option<Item> {
    let browse = &target["browseEndpoint"];
    let kind = match browse["browseEndpointContextSupportedConfigs"]["browseEndpointContextMusicConfig"]["pageType"].as_str()? {
        "MUSIC_PAGE_TYPE_PLAYLIST" => Kind::Playlist,
        "MUSIC_PAGE_TYPE_ALBUM" => Kind::Album,
        "MUSIC_PAGE_TYPE_ARTIST" | "MUSIC_PAGE_TYPE_USER_CHANNEL" => Kind::Artist,
        _ => return None,
    };
    Some(Item::Page {
        kind,
        id: browse["browseId"].as_str()?.to_owned(),
        title,
        subtitle,
        thumb,
    })
}

fn column(row: &Value, index: usize) -> String {
    text(&row["flexColumns"][index]["musicResponsiveListItemFlexColumnRenderer"]["text"])
}

fn row(row: &Value) -> Option<Item> {
    if let Some(song) = song_row(row) {
        return Some(Item::Song(song));
    }
    page_link(&row["navigationEndpoint"], column(row, 0), column(row, 1), image(&row["thumbnail"]))
}

fn song_row(row: &Value) -> Option<Song> {
    // A song YouTube no longer has keeps its row, without an id.
    let id = row["playlistItemData"]["videoId"].as_str()?;
    let about = column(row, 1);
    let fixed = text(&row["fixedColumns"][0]["musicResponsiveListItemFixedColumnRenderer"]["text"]);
    let length = if is_length(&fixed) {
        fixed
    } else {
        about.split(" • ").find(|part| is_length(part)).unwrap_or_default().to_owned()
    };
    Some(Song {
        id: id.to_owned(),
        title: column(row, 0),
        artist: before_dot(&about),
        thumb: image(&row["thumbnail"]),
        length,
        artist_id: artist_id(&row["flexColumns"][1]["musicResponsiveListItemFlexColumnRenderer"]["text"]),
        video: false,
    })
}

fn is_length(text: &str) -> bool {
    text.contains(':') && text.chars().all(|c| c.is_ascii_digit() || c == ':')
}

#[cfg(test)]
mod tests {
    use super::*;

    fn runs(text: &str) -> Value {
        json!({"runs": [{"text": text}]})
    }

    fn flex(text: &str) -> Value {
        json!({"musicResponsiveListItemFlexColumnRenderer": {"text": runs(text)}})
    }

    #[test]
    fn a_search_row_becomes_a_song() {
        let row = json!({
            "playlistItemData": {"videoId": "abc"},
            "flexColumns": [flex("Titel"), flex("Jemand • Album • 3:45")],
            "thumbnail": {"thumbnails": [{"url": "https://yt3.googleusercontent.com/x=w60-h60-l90-rj"}]},
        });
        let song = song_row(&row).unwrap();
        assert_eq!((song.title.as_str(), song.artist.as_str(), song.length.as_str()), ("Titel", "Jemand", "3:45"));
        assert_eq!(song.thumb, "https://yt3.googleusercontent.com/x=w544-h544-l90-rj");
    }

    #[test]
    fn a_row_without_a_song_is_left_out() {
        assert!(row(&json!({"flexColumns": [flex("Nicht verfügbar")]})).is_none());
    }

    #[test]
    fn the_original_sound_wins_over_a_dubbed_one() {
        let answer = json!({"streamingData": {"adaptiveFormats": [
            {"mimeType": "audio/webm", "url": "dub", "bitrate": 160000, "audioTrack": {"audioIsDefault": false}},
            {"mimeType": "audio/webm", "url": "low", "bitrate": 60000, "audioTrack": {"audioIsDefault": true}},
            {"mimeType": "audio/webm", "url": "best", "bitrate": 150000, "loudnessDb": 20.0, "audioTrack": {"audioIsDefault": true}},
            {"mimeType": "audio/webm", "bitrate": 999999},
            {"mimeType": "video/mp4", "url": "picture", "bitrate": 9999999},
        ]}});
        let stream = sound(&answer, false).unwrap();
        assert_eq!(stream.url, "best");
        assert!((stream.gain - 0.1).abs() < 1e-9);
        assert_eq!(sound(&answer, true).unwrap().url, "low");
    }

    #[test]
    fn a_video_has_one_picture_for_each_size() {
        let picture = |kind: &str, label: &str| json!({"mimeType": format!("video/x; codecs=\"{kind}\""), "url": kind, "qualityLabel": label});
        let answer = json!({"streamingData": {"adaptiveFormats": [
            picture("vp9", "360p"), picture("avc1.4D401E", "360p"), picture("vp9", "2160p60"), picture("av01.0", "4320p"),
            {"mimeType": "audio/mp4", "url": "a"},
        ]}});
        let found: Vec<_> = pictures(&answer).into_iter().map(|picture| (picture.label, picture.url)).collect();
        assert_eq!(found, [("2160p60".to_owned(), "vp9".to_owned()), ("360p".to_owned(), "avc1.4D401E".to_owned())]);
    }

    #[test]
    fn a_quiet_song_is_not_made_louder() {
        let answer = json!({"streamingData": {"adaptiveFormats": [{"mimeType": "audio/mp4", "url": "a", "loudnessDb": -6.0}]}});
        assert_eq!(sound(&answer, false).unwrap().gain, 1.0);
    }
}
