//! OpenPulse Rust: OpenPulse for Windows in Rust. The Kotlin app beside it stays as it is.

#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod feed;
mod icons;
mod player;
mod store;
mod taste;
mod ui;
mod videos;
mod youtube;

use base64::Engine;
use dioxus::desktop::tao::dpi::LogicalSize;
use dioxus::desktop::tao::platform::windows::IconExtWindows;
use dioxus::desktop::tao::window::Icon;
use dioxus::desktop::{Config, WindowBuilder};
use dioxus::prelude::*;

const FONT: &[u8] = include_bytes!("../assets/poppins_medium.ttf");
const STYLE: &str = include_str!("../assets/style.css");

/// A video without a sharp cover is given a grey picture of this width; the plain cover then takes its place.
const SCRIPT: &str = "addEventListener('load', event => {
    const image = event.target;
    if (image.naturalWidth === 120 && image.src.includes('/hq720.jpg')) image.src = image.src.replace('hq720', 'mqdefault');
}, true);";

fn main() {
    // The font travels inside the page, so the program stays a single file.
    let font = base64::engine::general_purpose::STANDARD.encode(FONT);
    let head = format!(
        "<meta name=\"referrer\" content=\"no-referrer\"><style>@font-face{{font-family:Poppins;src:url(data:font/ttf;base64,{font})}}{STYLE}</style><script>{SCRIPT}</script>"
    );
    let window = WindowBuilder::new()
        .with_title("OpenPulse Rust")
        .with_inner_size(LogicalSize::new(1280.0, 800.0))
        .with_min_inner_size(LogicalSize::new(760.0, 520.0));
    LaunchBuilder::desktop()
        .with_cfg(
            Config::new()
                .with_window(window)
                .with_icon(Icon::from_resource(1, None).expect("the program icon"))
                .with_menu(None)
                .with_background_color((0, 0, 0, 255))
                .with_data_directory(store::folder().join("webview"))
                .with_disable_context_menu(true)
                .with_custom_head(head),
        )
        .launch(ui::App);
}
