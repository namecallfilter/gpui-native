//! A video that the app's own Android code plays in a view that it makes, [`LARGE`] dp wide at the
//! video's ratio or [`SMALL`] dp wide, with buttons under it: one changes its width, one shows a
//! poster in its place, as wide as the video and as high as the poster's view measures, and one
//! frames it with [`FRAME`] dp of padding inside the room it takes. Under them is a caption that the
//! app's Android code also makes, as large as it measures inside its padding, which a keyboard can
//! focus, a line that says whether it has focus, and a button that focuses it.
//!
//! The example's Android code registers the factories of the views named "player", "poster" and
//! "caption".

use gpui::native::{SafeAreaElement, native_view};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, FocusHandle, Result, Window, WindowHandle, WindowOptions, div,
	px, rgb, white,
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
/// The padding that frames the video, in dp.
pub const FRAME: f32 = 8.;

/// The app's one screen.
#[derive(Debug)]
pub struct Video {
	large: bool,
	poster: bool,
	framed: bool,
	/// The handle that the caption's element tracks.
	caption: FocusHandle,
}

impl Render for Video {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let width = px(if self.large { LARGE } else { SMALL });
		let video = if self.poster {
			native_view("poster").w(width)
		} else {
			let mut player = native_view("player").w(width);
			player.style().aspect_ratio = Some(16. / 9.);
			player
		};
		let frame = px(if self.framed { FRAME } else { 0. });
		div()
			.flex()
			.flex_col()
			.items_start()
			.gap_y(px(16.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			// The frame is the video's background showing through its padding. The device tests check
			// that a change of padding alone lays the video's view out again, so nothing else may: the
			// video is in a block, which does not measure a view whose size its style decides, and always
			// has its background, as a view's first background asks for a layout.
			.child(div().child(video.p(frame).bg(white())))
			.child(
				div()
					.flex()
					.gap_x(px(16.))
					.child(button(
						cx,
						"resize",
						if self.large { "Shrink" } else { "Grow" },
						|video| &mut video.large,
					))
					.child(button(
						cx,
						"poster",
						if self.poster { "Video" } else { "Poster" },
						|video| &mut video.poster,
					))
					.child(button(
						cx,
						"frame",
						if self.framed { "Unframe" } else { "Frame" },
						|video| &mut video.framed,
					)),
			)
			.child(
				native_view("caption")
					.px(px(16.))
					.py(px(8.))
					.bg(rgb(0x2b_2d31))
					.track_focus(&self.caption),
			)
			.child(if self.caption.is_focused(window) {
				"Caption: focused"
			} else {
				"Caption: not focused"
			})
			.child(
				div()
					.id("focus-caption")
					.p(px(12.))
					.bg(rgb(0x58_65f2))
					.child("Focus caption")
					.on_click(cx.listener(|video: &mut Video, _: &ClickEvent, window, _| {
						video.caption.focus(window);
					})),
			)
	}
}

/// A button labelled `label` that turns over the setting that `setting` picks.
fn button(
	cx: &mut Context<Video>, id: &'static str, label: &'static str,
	setting: fn(&mut Video) -> &mut bool,
) -> impl IntoElement {
	let toggle = cx.listener(move |video: &mut Video, _: &ClickEvent, _, cx| {
		let setting = setting(video);
		*setting = !*setting;
		cx.notify();
	});
	div()
		.id(id)
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.child(label)
		.on_click(toggle)
}

/// Opens the app's window, with the video large and neither a poster nor framed.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Video>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Video {
			large: true,
			poster: false,
			framed: false,
			caption: cx.focus_handle(),
		})
	})
}
