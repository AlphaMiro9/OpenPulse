//! The videos part: YouTube's own search, lists and channels, and the newest of the channels followed.

use std::time::{SystemTime, UNIX_EPOCH};

use futures_util::future::join_all;
use serde_json::{Value, json};
use tokio::sync::Semaphore;

use crate::youtube::{self, Song, all, first, text};

#[derive(Debug, Clone, PartialEq, Default)]
pub struct Channel {
    pub id: String,
    pub name: String,
    /// Its round picture; empty when unknown.
    pub face: String,
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct Video {
    pub id: String,
    pub title: String,
    pub channel: Channel,
    /// In seconds, 0 when unknown.
    pub length: u32,
    pub views: Option<i64>,
    /// When it went up, in Unix seconds, as exact as YouTube says it.
    pub at: Option<i64>,
    pub live: bool,
}

impl Video {
    /// As the player takes it.
    pub fn song(&self) -> Song {
        Song {
            id: self.id.clone(),
            title: self.title.clone(),
            artist: self.channel.name.clone(),
            thumb: self.thumb(),
            length: clock(self.length),
            artist_id: self.channel.id.clone(),
            video: true,
        }
    }

    pub fn of(song: &Song) -> Self {
        Video {
            id: song.id.clone(),
            title: song.title.clone(),
            channel: Channel { id: song.artist_id.clone(), name: song.artist.clone(), face: String::new() },
            length: crate::player::seconds(&song.length) as u32,
            ..Video::default()
        }
    }

    pub fn thumb(&self) -> String {
        format!("https://i.ytimg.com/vi/{}/hq720.jpg", self.id)
    }

    /// "12,3 Tsd. Aufrufe · vor 6 Tagen", without what is unknown.
    pub fn facts(&self) -> String {
        let views = self.views.map(|views| format!("{} Aufrufe", count(views)));
        let age = self.at.map(|at| ago(now() - at));
        [views, age].into_iter().flatten().collect::<Vec<_>>().join(" · ")
    }
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct List {
    pub videos: Vec<Video>,
    /// Token of the next part.
    pub more: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Default)]
pub struct ChannelPage {
    pub channel: Channel,
    pub banner: String,
    pub followers: String,
    pub about: String,
    pub list: List,
    /// The orders its videos come in, each with its token.
    pub orders: Vec<(String, String)>,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Topic {
    Music,
    Gaming,
    Podcasts,
}

/// What a search is narrowed to; each is the place in its list in the interface, 0 for everything.
#[derive(Debug, Clone, Copy, PartialEq, Default)]
pub struct Narrow {
    pub order: u8,
    pub date: u8,
    pub length: u8,
}

// ===== What the app asks for =====

pub async fn search(query: &str, narrow: Narrow) -> Result<List, String> {
    let answer = youtube::youtube("search", json!({"query": query, "params": narrow.params()})).await?;
    Ok(narrow.refine(list(&answer)))
}

pub async fn search_more(token: &str, narrow: Narrow) -> Result<List, String> {
    let answer = youtube::youtube("search", json!({"continuation": token})).await?;
    Ok(narrow.refine(list(&answer)))
}

pub async fn explore(topic: Topic) -> Result<List, String> {
    let (id, params) = match topic {
        Topic::Music => {
            let videos = youtube::video_charts().await?.iter().map(Video::of).collect();
            return Ok(List { videos, more: None });
        }
        Topic::Gaming => ("UCOpNcN46UbXVtpKMrmU4Abg", "Egh0cmVuZGluZw%3D%3D"),
        Topic::Podcasts => ("FEpodcasts_destination", "qgcCCAM%3D"),
    };
    Ok(List { more: None, ..list(&youtube::youtube("browse", json!({"browseId": id, "params": params})).await?) })
}

pub async fn channel(id: &str) -> Result<ChannelPage, String> {
    let answer = youtube::youtube("browse", json!({"browseId": id, "params": "EgZ2aWRlb3PyBgQKAjoA"})).await?;
    let about = &answer["metadata"]["channelMetadataRenderer"];
    let header = &answer["header"];
    let channel = Channel { id: id.to_owned(), name: string(&about["title"]), face: picture(&about["avatar"]) };
    let facts = all(header, "metadataParts");
    Ok(ChannelPage {
        banner: first(header, "imageBannerViewModel").map(picture).unwrap_or_default(),
        followers: facts
            .into_iter()
            .flat_map(|parts| parts.as_array().into_iter().flatten())
            .map(|part| string(&part["text"]["content"]))
            .find(|fact| fact.contains("Abonnent"))
            .unwrap_or_default(),
        about: string(&about["description"]),
        list: of_channel(list(&answer["contents"]), &channel),
        orders: all(&answer["contents"], "chipViewModel")
            .into_iter()
            .filter_map(|chip| Some((string(&chip["text"]), token(chip)?)))
            .collect(),
        channel,
    })
}

/// The part of a channel's videos behind a token.
pub async fn channel_more(token: &str, channel: &Channel) -> Result<List, String> {
    let answer = youtube::youtube("browse", json!({"continuation": token})).await?;
    Ok(of_channel(list(&answer), channel))
}

pub async fn channel_search(channel: &Channel, query: &str) -> Result<List, String> {
    let body = json!({"browseId": channel.id, "params": "EgZzZWFyY2jyBgQKAloA", "query": query});
    let answer = youtube::youtube("browse", body).await?;
    Ok(of_channel(list(&answer["contents"]), channel))
}

/// The newest videos of these channels, from the small public list YouTube keeps of each.
pub async fn newest(channels: Vec<Channel>) -> Result<List, String> {
    let gate = Semaphore::new(6);
    let found = join_all(channels.iter().map(|channel| async {
        let _turn = gate.acquire().await.ok()?;
        let address = format!("https://www.youtube.com/feeds/videos.xml?channel_id={}", channel.id);
        let answer = youtube::http().get(address).send().await.ok()?.error_for_status().ok()?;
        Some(feed(&answer.text().await.ok()?, channel))
    }))
    .await;
    if !channels.is_empty() && found.iter().all(Option::is_none) {
        return Err("Keine Verbindung zu YouTube".to_owned());
    }
    let mut videos: Vec<Video> = found.into_iter().flatten().flatten().collect();
    videos.sort_by_key(|video| std::cmp::Reverse(video.at));
    Ok(List { videos, more: None })
}

// ===== Narrowing a search =====

impl Narrow {
    /// YouTube's own form of it, which always asks for videos only.
    fn params(self) -> String {
        use base64::Engine;
        let mut inner = Vec::new();
        if self.date > 0 {
            inner.extend([8, self.date]);
        }
        inner.extend([16, 1]);
        if self.length > 0 {
            inner.extend([24, [1, 3, 2][usize::from(self.length - 1).min(2)]]);
        }
        let mut all = Vec::new();
        if self.order > 0 {
            all.extend([8, self.order + 1]);
        }
        all.extend([18, inner.len() as u8]);
        all.extend(inner);
        base64::engine::general_purpose::URL_SAFE.encode(all).replace('=', "%3D")
    }

    /// YouTube takes the choices but does not keep to all of them, so its answer is gone over again.
    fn refine(self, mut list: List) -> List {
        let hours = [0, 1, 24, 7 * 24, 31 * 24, 366 * 24][usize::from(self.date).min(5)];
        let lengths = [0..=u32::MAX, 1..=239, 240..=1200, 1201..=u32::MAX][usize::from(self.length).min(3)].clone();
        let now = now();
        list.videos.retain(|video| (hours == 0 || video.at.is_some_and(|at| now - at <= hours * 3600)) && lengths.contains(&video.length));
        match self.order {
            1 => list.videos.sort_by_key(|video| std::cmp::Reverse(video.at)),
            2 => list.videos.sort_by_key(|video| std::cmp::Reverse(video.views)),
            _ => {}
        }
        list
    }
}

// ===== Reading the answers =====

/// Every video of an answer, in whichever of YouTube's forms. Live ones are left out: they cannot be played yet.
fn list(answer: &Value) -> List {
    let mut videos: Vec<Video> = Vec::new();
    let old = all(answer, "videoRenderer").into_iter().chain(all(answer, "gridVideoRenderer")).filter_map(old_form);
    for video in old.chain(all(answer, "lockupViewModel").into_iter().filter_map(new_form)) {
        if !video.live && !videos.iter().any(|other| other.id == video.id) {
            videos.push(video);
        }
    }
    List { videos, more: all(answer, "continuationItemRenderer").into_iter().find_map(token) }
}

/// A channel's own page leaves out whose videos they are.
fn of_channel(mut list: List, channel: &Channel) -> List {
    for video in &mut list.videos {
        video.channel = channel.clone();
    }
    list
}

fn old_form(row: &Value) -> Option<Video> {
    let by = ["ownerText", "longBylineText", "shortBylineText"].iter().map(|name| &row[name]).find(|by| by.is_object()).unwrap_or(&Value::Null);
    let badge = first(row, "thumbnailOverlayTimeStatusRenderer").unwrap_or(&Value::Null);
    let length = [label(&row["lengthText"]), label(&badge["text"])].into_iter().find(|text| !text.is_empty()).unwrap_or_default();
    Some(Video {
        id: row["videoId"].as_str()?.to_owned(),
        title: label(&row["title"]),
        channel: Channel {
            id: first(by, "browseId").map(string).unwrap_or_default(),
            name: label(by),
            face: picture(&row["channelThumbnailSupportedRenderers"]),
        },
        length: crate::player::seconds(&length) as u32,
        views: number(&label(&row["viewCountText"])),
        at: age(&label(&row["publishedTimeText"])).map(|age| now() - age),
        live: badge["style"] == "LIVE",
    })
}

fn new_form(row: &Value) -> Option<Video> {
    if !row["contentType"].as_str()?.ends_with("_VIDEO") {
        return None;
    }
    let about = &row["metadata"]["lockupMetadataViewModel"];
    let rows: Vec<Vec<String>> = all(about, "metadataParts")
        .into_iter()
        .map(|parts| parts.as_array().into_iter().flatten().map(|part| string(&part["text"]["content"])).collect())
        .collect();
    let facts = || rows.iter().flatten();
    let badges = all(&row["contentImage"], "thumbnailBadgeViewModel");
    Some(Video {
        id: row["contentId"].as_str()?.to_owned(),
        title: string(&about["title"]["content"]),
        channel: Channel {
            id: first(about, "browseId").map(string).unwrap_or_default(),
            name: if rows.len() > 1 { rows[0].first().cloned().unwrap_or_default() } else { String::new() },
            face: picture(&about["image"]),
        },
        length: badges.iter().map(|badge| crate::player::seconds(badge["text"].as_str().unwrap_or_default())).find(|length| *length > 0.0).unwrap_or(0.0) as u32,
        views: facts().find(|fact| fact.contains("Aufruf")).and_then(|fact| number(fact)),
        at: facts().find_map(|fact| age(fact)).map(|age| now() - age),
        live: badges.iter().any(|badge| badge["badgeStyle"].as_str().is_some_and(|style| style.ends_with("_LIVE"))),
    })
}

fn token(value: &Value) -> Option<String> {
    first(value, "continuationCommand")?["token"].as_str().map(str::to_owned)
}

fn string(value: &Value) -> String {
    value.as_str().unwrap_or_default().to_owned()
}

/// A text in YouTube's older form, in one piece or in `runs`.
fn label(value: &Value) -> String {
    value["simpleText"].as_str().map_or_else(|| text(value), str::to_owned)
}

/// The widest picture below this value.
fn picture(value: &Value) -> String {
    let lists = all(value, "thumbnails").into_iter().chain(all(value, "sources"));
    let widest = lists.flat_map(|list| list.as_array().into_iter().flatten()).max_by_key(|picture| picture["width"].as_i64().unwrap_or(0));
    let address = widest.and_then(|picture| picture["url"].as_str()).unwrap_or_default();
    if address.starts_with("//") { format!("https:{address}") } else { address.to_owned() }
}

/// "3.406.773 Aufrufe" or "1,2 Mio. Aufrufe".
fn number(text: &str) -> Option<i64> {
    let digits: String = text.chars().take_while(|letter| letter.is_ascii_digit() || ".,".contains(*letter)).collect();
    let amount: f64 = digits.trim_end_matches('.').replace('.', "").replace(',', ".").parse().ok()?;
    let unit = if text.contains("Mrd") { 1e9 } else if text.contains("Mio") { 1e6 } else if text.contains("Tsd") { 1e3 } else { 1.0 };
    Some((amount * unit).round() as i64)
}

const UNITS: [(&str, i64); 7] =
    [("Sekunde", 1), ("Minute", 60), ("Stunde", 3600), ("Tag", 86400), ("Woche", 7 * 86400), ("Monat", 30 * 86400), ("Jahr", 365 * 86400)];

/// "vor 3 Tagen" in seconds. Said of streams too, with a word before it.
fn age(text: &str) -> Option<i64> {
    let mut words = text.split_whitespace().skip_while(|word| *word != "vor").skip(1);
    let amount: i64 = words.next()?.parse().ok()?;
    let unit = words.next()?;
    UNITS.iter().find(|(name, _)| unit.starts_with(name)).map(|(_, seconds)| amount * seconds)
}

fn ago(seconds: i64) -> String {
    let (amount, one, many) = match seconds.max(0) {
        ..60 => return "Gerade eben".to_owned(),
        past @ ..3600 => (past / 60, "Minute", "Minuten"),
        past @ ..86400 => (past / 3600, "Stunde", "Stunden"),
        past @ ..604800 => (past / 86400, "Tag", "Tagen"),
        past @ ..2592000 => (past / 604800, "Woche", "Wochen"),
        past @ ..31536000 => (past / 2592000, "Monat", "Monaten"),
        past => (past / 31536000, "Jahr", "Jahren"),
    };
    format!("vor {amount} {}", if amount == 1 { one } else { many })
}

/// "12,3 Tsd."
fn count(amount: i64) -> String {
    let (unit, name) = match amount {
        ..1_000 => return amount.to_string(),
        ..1_000_000 => (1_000, "Tsd."),
        ..1_000_000_000 => (1_000_000, "Mio."),
        _ => (1_000_000_000, "Mrd."),
    };
    let tenths = amount * 10 / unit;
    if tenths % 10 == 0 || tenths >= 1000 { format!("{} {name}", tenths / 10) } else { format!("{},{} {name}", tenths / 10, tenths % 10) }
}

/// "1:02:03"; empty for 0.
pub fn clock(length: u32) -> String {
    let (hours, minutes, seconds) = (length / 3600, length / 60 % 60, length % 60);
    match (length, hours) {
        (0, _) => String::new(),
        (_, 0) => format!("{minutes}:{seconds:02}"),
        _ => format!("{hours}:{minutes:02}:{seconds:02}"),
    }
}

fn now() -> i64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map_or(0, |since| since.as_secs() as i64)
}

/// The videos of a channel's public list, which is a small XML file.
fn feed(xml: &str, channel: &Channel) -> Vec<Video> {
    let between = |text: &str, from: &str, to: &str| {
        let rest = text.split_once(from)?.1;
        Some(rest.split_once(to)?.0.to_owned())
    };
    xml.split("<entry>")
        .skip(1)
        .filter_map(|entry| {
            Some(Video {
                id: between(entry, "<yt:videoId>", "<")?,
                title: plain(&between(entry, "<title>", "<")?),
                channel: channel.clone(),
                length: 0,
                views: between(entry, "views=\"", "\"").and_then(|views| views.parse().ok()),
                at: between(entry, "<published>", "<").and_then(|at| unix(&at)),
                live: false,
            })
        })
        .collect()
}

fn plain(text: &str) -> String {
    text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
}

/// "2026-12-31T18:00:05+00:00" in Unix seconds; YouTube always writes it for Greenwich.
fn unix(text: &str) -> Option<i64> {
    let mut parts = text.get(..19)?.split(['-', 'T', ':']).map(|part| part.parse::<i64>().ok());
    let mut next = || parts.next().flatten();
    let (year, month, day, hour, minute, second) = (next()?, next()?, next()?, next()?, next()?, next()?);
    // Counted from March on, so the leap day is the last of its year.
    let (year, month) = if month > 2 { (year, month - 3) } else { (year - 1, month + 9) };
    let days = 365 * year + year / 4 - year / 100 + year / 400 + (153 * month + 2) / 5 + day - 1 - 719_468;
    Some(days * 86400 + hour * 3600 + minute * 60 + second)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn both_forms_of_a_video_are_read_and_live_ones_left_out() {
        let answer = json!([
            {"videoRenderer": {
                "videoId": "a", "title": {"runs": [{"text": "Titel"}]}, "lengthText": {"simpleText": "4:19:10"},
                "ownerText": {"runs": [{"text": "Kanal", "navigationEndpoint": {"browseEndpoint": {"browseId": "UC1"}}}]},
                "viewCountText": {"simpleText": "3.406.773 Aufrufe"}, "publishedTimeText": {"simpleText": "vor 11 Monaten"},
                "channelThumbnailSupportedRenderers": {"thumbnail": {"thumbnails": [{"url": "//face", "width": 68}]}},
            }},
            {"videoRenderer": {"videoId": "l", "title": {"runs": []}, "thumbnailOverlays": [{"thumbnailOverlayTimeStatusRenderer": {"style": "LIVE"}}]}},
            {"lockupViewModel": {
                "contentId": "b", "contentType": "LOCKUP_CONTENT_TYPE_VIDEO",
                "contentImage": {"thumbnailBadgeViewModel": {"text": "2:50"}},
                "metadata": {"lockupMetadataViewModel": {"title": {"content": "Neu"}, "rows": [
                    {"metadataParts": [{"text": {"content": "20.612 Aufrufe"}}, {"text": {"content": "vor 2 Tagen"}}]},
                ]}},
            }},
            {"continuationItemRenderer": {"continuationCommand": {"token": "weiter"}}},
        ]);
        let list = list(&answer);
        assert_eq!(list.more.as_deref(), Some("weiter"));
        let [a, b] = list.videos.as_slice() else { panic!("{list:?}") };
        assert_eq!((a.length, a.views, a.channel.id.as_str(), a.channel.face.as_str()), (15550, Some(3_406_773), "UC1", "https://face"));
        assert_eq!(a.facts(), "3,4 Mio. Aufrufe · vor 11 Monaten");
        assert_eq!((b.title.as_str(), b.length, b.facts().as_str()), ("Neu", 170, "20,6 Tsd. Aufrufe · vor 2 Tagen"));
        assert!(b.channel.name.is_empty());
    }

    #[test]
    fn numbers_and_ages_are_read_and_written_in_german() {
        assert_eq!(number("1,26\u{a0}Mio. Abonnenten"), Some(1_260_000));
        assert_eq!(number("Keine Aufrufe"), None);
        assert_eq!(age("Gestreamt vor 1 Stunde"), Some(3600));
        assert_eq!(age("Premiere"), None);
        assert_eq!((count(999), count(1_000), count(123_456)), ("999".to_owned(), "1 Tsd.".to_owned(), "123 Tsd.".to_owned()));
        assert_eq!((ago(5), ago(86400), ago(3 * 604800)), ("Gerade eben".to_owned(), "vor 1 Tag".to_owned(), "vor 3 Wochen".to_owned()));
    }

    #[test]
    fn a_channels_public_list_is_read() {
        let xml = "<feed><title>Kanal</title><entry><yt:videoId>a</yt:videoId><title>Du &amp; ich</title>\
                   <published>2027-01-01T00:00:10+00:00</published><media:statistics views=\"12\"/></entry></feed>";
        let videos = feed(xml, &Channel::default());
        assert_eq!((videos[0].id.as_str(), videos[0].title.as_str(), videos[0].views), ("a", "Du & ich", Some(12)));
        assert_eq!(videos[0].at, Some(1_798_761_610));
        assert_eq!(unix("1970-01-01T00:00:00+00:00"), Some(0));
        assert_eq!(unix("2024-02-29T12:00:00+00:00"), Some(1_709_208_000));
    }

    #[test]
    fn a_search_is_narrowed_as_youtube_writes_it() {
        assert_eq!(Narrow::default().params(), "EgIQAQ%3D%3D");
        // Newest first, this week, over 20 minutes.
        assert_eq!(Narrow { order: 1, date: 3, length: 3 }.params(), "CAISBggDEAEYAg%3D%3D");
        let video = |id: &str, days: i64, length| Video { id: id.into(), length, at: Some(now() - days * 86400), ..Video::default() };
        let list = List { videos: vec![video("old", 9, 2000), video("b", 3, 2000), video("short", 1, 60), video("a", 2, 2000)], more: None };
        let left: Vec<String> = Narrow { order: 1, date: 3, length: 3 }.refine(list).videos.into_iter().map(|video| video.id).collect();
        assert_eq!(left, ["a", "b"]);
    }
}
