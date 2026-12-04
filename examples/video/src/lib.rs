//! A video that the app's own Android code plays in a view that it makes, [`LARGE`] dp wide at the
//! video's ratio or [`SMALL`] dp wide, which a click on the button under it changes, and under that
//! a caption that the app's Android code also makes, as large as it measures inside its padding.
//!
//! The example's Android code registers the factories of the views named "player" and "caption".

use gpui::native::native_view;
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Result, Window, WindowHandle, WindowOptions, div, px, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The width of the video while it is large, in dp, which with the padding around it fits a
/// phone screen 320 dp wide.
pub const LARGE: f32 = 240.;
/// The width of the video while it is small, in dp.
pub const SMALL: f32 = 200.;

/// The app's one screen.
#[derive(Debug)]
pub struct Video {
	large: bool,
}

impl Render for Video {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let resize = cx.listener(|video: &mut Self, _: &ClickEvent, _, cx| {
			video.large = !video.large;
			cx.notify();
		});
		let (width, label) = if self.large {
			(LARGE, "Shrink")
		} else {
			(SMALL, "Grow")
		};
		let mut player = native_view("player").w(px(width));
		player.style().aspect_ratio = Some(16. / 9.);
		div()
			.flex()
			.flex_col()
			.items_start()
			.gap_y(px(16.))
			.size_full()
			.p(px(16.))
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			.child(player)
			.child(
				div()
					.id("resize")
					.p(px(12.))
					.bg(rgb(0x58_65f2))
					.child(label)
					.on_click(resize),
			)
			.child(native_view("caption").p(px(8.)).bg(rgb(0x2b_2d31)))
	}
}

/// Opens the app's window, with the video large.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Video>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Video { large: true })
	})
}
