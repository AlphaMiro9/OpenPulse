# OpenPulse Rust

The Windows version of OpenPulse, written in Rust. It stands beside the Kotlin app, looks like it, and keeps
its own data in `~/.openpulse-rust`.

```
cargo run              # start it
cargo test             # run the tests
cargo build --release  # target/release/openpulse.exe, a single file
```

Needs Rust 1.88 or newer and the WebView2 runtime, which Windows 11 brings along. `OPENPULSE_DATA` names
another data folder, for trying things out.

| File | What it does |
| --- | --- |
| `src/ui.rs`, `src/ui/`, `assets/style.css` | The interface, with the settings and the videos part in files of their own |
| `src/player.rs` | Playback and queue |
| `src/youtube.rs` | Start page, search, playlists and streams |
| `src/videos.rs` | YouTube videos: search, lists and channels |
| `src/feed.rs`, `src/taste.rs` | The personal start page, worked out on the computer itself |
| `src/store.rs` | Hearts, playlists and settings, in SQLite |
