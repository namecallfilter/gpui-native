//! A screen whose middle is a Jetpack Compose view that the app's Android code makes, between two
//! texts of the app's own. The layout gives the Compose view the width of the screen inside its
//! padding and asks it how high its content is, so the text under it moves down as the content
//! grows.
//!
//! The example's Android code registers the factory of the view named "compose".

use gpui::native::{SafeAreaElement, native_view};
use gpui::prelude::*;
use gpui::{App, Application, Result, Window, WindowHandle, WindowOptions, div, px, rgb, white};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The text above the Compose view.
pub const ABOVE: &str = "Above the Compose view";
/// The text under the Compose view.
pub const BELOW: &str = "Below the Compose view";
/// The room between the Compose view and each text, in dp.
pub const GAP: f32 = 16.;

/// The app's one screen.
#[derive(Debug)]
pub struct Hybrid;

impl Render for Hybrid {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div()
			.flex()
			.flex_col()
			.gap_y(px(GAP))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.text_color(rgb(0x1e_1f22))
			.child(ABOVE)
			.child(native_view("compose").w_full())
			.child(BELOW)
	}
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Hybrid>> {
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Hybrid))
}
