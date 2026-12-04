//! Images at the size they have and at the sizes their styles give them, images fitted to their
//! elements in each way, and images that a touch changes.
//!
//! The images are the Android assets of the example's app. A string that names one is not a URI
//! as GPUI has it, because it has no host, so each is given as a [`SharedUri`].

use std::ops::Range;

use gpui::prelude::*;
use gpui::{
	App, Application, Div, Img, MouseButton, ObjectFit, Result, SharedUri, Window, WindowHandle,
	WindowOptions, div, img, px, uniform_list, white,
};

/// 40 by 20 pixels: ten columns of red and then thirty of blue.
const FLAG: &str = "file:///android_asset/flag.png";

/// 20 by 40 pixels of green.
const TALL: &str = "file:///android_asset/tall.png";

/// The app has no such asset.
const MISSING: &str = "file:///android_asset/missing.png";

/// Nothing serves this unless the example's device test does, which serves the flag.
const SERVED: &str = "http://127.0.0.1:8317/flag.png";

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen: rows of images, then an image that a click gives another source and a
/// square that shows the same image, an image that every other finger that goes down on it shows
/// in gray and covering its element, and a list of images.
#[derive(Debug)]
pub struct Images {
	flipped: bool,
	presses: u32,
}

impl Render for Images {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let flip = cx.listener(|images: &mut Self, _, _, cx| {
			images.flipped = !images.flipped;
			cx.notify();
		});
		let press = cx.listener(|images: &mut Self, _, _, cx| {
			images.presses += 1;
			cx.notify();
		});
		let flipped = || asset(if self.flipped { TALL } else { FLAG });
		let pressed_twice = self.presses.is_multiple_of(2);
		let pressed = asset(FLAG)
			.size(px(40.))
			.object_fit(if pressed_twice {
				ObjectFit::Contain
			} else {
				ObjectFit::Cover
			})
			.grayscale(!pressed_twice);
		let rows = cx.processor(|_: &mut Self, rows: Range<usize>, _, _| {
			let row = |_| div().p_1().child(asset(FLAG));
			rows.map(row).collect::<Vec<_>>()
		});
		div()
			.size_full()
			.bg(white())
			.child(row(sizes()))
			.child(row(fits_in_a_square()))
			.child(row(fits_in_other_elements()))
			.child(
				div()
					.flex()
					.child(div().p_1().child(flipped().id("flip").on_click(flip)))
					.child(div().p_1().child(flipped().size(px(40.))))
					.child(
						div()
							.p_1()
							.child(pressed.on_mouse_down(MouseButton::Left, press)),
					)
					.child(div().p_1().child(format!("Pressed {}", self.presses))),
			)
			.child(uniform_list("rows", 2, rows).h(px(64.)))
	}
}

/// The flag at the size it has, at the sizes that a width or a height gives it, and in gray; an
/// image that is missing; and the image that the device test serves.
fn sizes() -> [Img; 6] {
	[
		asset(FLAG),
		asset(FLAG).w(px(80.)),
		asset(FLAG).h(px(10.)),
		asset(FLAG).grayscale(true),
		asset(MISSING),
		img(SERVED),
	]
}

/// The flag fitted to a square as high as it is wide, and at its own size in one half as wide.
fn fits_in_a_square() -> [Img; 4] {
	[
		asset(FLAG).size(px(40.)).object_fit(ObjectFit::Fill),
		asset(FLAG).size(px(40.)),
		asset(FLAG).size(px(40.)).object_fit(ObjectFit::Cover),
		asset(FLAG).size(px(20.)).object_fit(ObjectFit::None),
	]
}

/// The flag scaled down to an element smaller than it, left as it is in a larger one, and
/// contained by an element of that size.
fn fits_in_other_elements() -> [Img; 3] {
	[
		asset(FLAG).size(px(20.)).object_fit(ObjectFit::ScaleDown),
		asset(FLAG)
			.w(px(60.))
			.h(px(40.))
			.object_fit(ObjectFit::ScaleDown),
		asset(FLAG).w(px(60.)).h(px(40.)),
	]
}

/// A row with each of `images` in an element of its own, which is as large as the image and the
/// room around it.
fn row<const N: usize>(images: [Img; N]) -> Div {
	div()
		.flex()
		.children(images.map(|image| div().p_1().child(image)))
}

fn asset(uri: &'static str) -> Img {
	img(SharedUri::from(uri))
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Images>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Images {
			flipped: false,
			presses: 0,
		})
	})
}
