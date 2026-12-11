//! A podcast and video player in Material 3 Expressive, in the system's colors, light or dark as
//! the system is.
//!
//! Discover has a carousel of featured shows and the newest episodes, the library the shows, each
//! with a page of its own, and the queue what plays next. A tap on an episode plays it, in a
//! mini-player docked above the navigation bar, which a tap or a drag up opens, on a spring, into
//! a now playing sheet over a blurred gradient of the show's art. There the user scrubs, skips,
//! changes the speed, and watches a video full screen or in picture-in-picture, which the app also
//! goes into as the user leaves it while a video plays. Android's media session tells of the
//! episode, and the buttons of the picture-in-picture window and of headsets play, pause, seek and
//! skip it.

pub mod catalog;
mod discover;
mod episode_row;
mod icons;
mod library;
mod now_playing;
mod queue;
mod root;
pub mod session;

use gpui::components::Theme;
use gpui::prelude::*;
use gpui::{App, Application, Result, WindowHandle, WindowOptions};

pub use crate::icons::Assets;
pub use crate::root::Root;

fn main() {
	Application::new().with_assets(Assets).run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// Gives the app Material's expressive theme in the system's colors, and opens its window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Root>> {
	Theme::set(Theme::default(), cx);
	cx.open_window(WindowOptions::default(), |window, cx| {
		cx.new(|cx| Root::new(window, cx))
	})
}
