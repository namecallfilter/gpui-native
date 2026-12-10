//! Images at the size they have and at the sizes their styles give them, images fitted to their
//! elements in each way, images that a touch changes, an image with other elements in its place
//! until it is loaded, images that the app has in memory, and animated images.
//!
//! Most images are the Android assets of the example's app. A string that names one is not a URI
//! as GPUI has it, because it has no host, so each is given as a [`SharedUri`].

use std::ops::Range;
use std::path::Path;
use std::sync::Arc;

use gpui::native::{
	AppExt, ImageCachePolicy, ImageElement, InlineImage, SafeAreaElement, StyledTextExt,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Image, ImageFormat, Img, MouseButton, ObjectFit, RenderImage, Result,
	SharedUri, StyledText, Window, WindowHandle, WindowOptions, blue, div, green, img, px, size,
	uniform_list, white,
};
use image::{Delay, Frame, Rgba, RgbaImage};

/// 40 by 20 pixels: ten columns of red and then thirty of blue.
const FLAG: &str = "file:///android_asset/flag.png";

/// 20 by 40 pixels of green.
const TALL: &str = "file:///android_asset/tall.png";

/// 40 by 20 pixels of red for half a second and then of blue for another, and again, without end.
const BLINK_GIF: &str = "file:///android_asset/blink.gif";

/// What [`BLINK_GIF`] shows.
const BLINK_WEBP: &str = "file:///android_asset/blink.webp";

/// The app has no such asset.
const MISSING: &str = "file:///android_asset/missing.png";

/// Nothing serves this unless the example's device test does, which serves the flag.
const SERVED: &str = "http://127.0.0.1:8317/flag.png";

/// As [`SERVED`], but the device test has this one wait for the flag first.
const SERVED_LATE: &str = "http://127.0.0.1:8318/flag.png";

/// A file of the example's app, which has none unless the example's device test saves the flag
/// as it. A string with a space in it is not a URI, so this is given as a path.
const SAVED: &str = "/data/data/io.github.namecallfilter.gpui.images/files/flag #1.png";

/// Not a URI, so the name of an embedded resource, which is not shown.
const NOTHING: &str = "images/nothing.png";

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen: rows of images, then an image and a square that show the same image,
/// which a click on the square replaces with another and every third click with none, an image
/// that every other finger that goes down on it shows in gray and covering its element, the flag
/// covering an element that hides what overflows it, an image with other elements in its place until
/// it is loaded, an image that the app has in memory, a list of images, and an element that scrolls
/// animated images, the last of them in a text that counts those fingers. Each of those fingers also
/// has the image that the device test serves loaded ahead.
#[derive(Debug)]
pub struct Images {
	clicks: u32,
	presses: u32,
	flag: Arc<Image>,
	blink: Arc<RenderImage>,
}

impl Render for Images {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let click = cx.listener(|images: &mut Self, _, _, cx| {
			images.clicks += 1;
			cx.notify();
		});
		let press = cx.listener(|images: &mut Self, _, _, cx| {
			images.presses += 1;
			cx.prefetch_image(SERVED);
			cx.notify();
		});
		let clicked = || match self.clicks % 3 {
			0 => asset(FLAG),
			1 => asset(TALL),
			_ => img(NOTHING),
		};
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
			.safe_area_padding()
			.bg(white())
			.child(row(sizes()))
			.child(row(fits_in_a_square()))
			.child(row(fits_in_other_elements()))
			.child(
				div()
					.flex()
					.child(div().p_1().child(clicked()))
					.child(
						div()
							.p_1()
							.child(clicked().size(px(40.)).id("click").on_click(click)),
					)
					.child(
						div()
							.p_1()
							.child(pressed.on_mouse_down(MouseButton::Left, press)),
					),
			)
			.child(row([
				asset(FLAG)
					.size(px(40.))
					.object_fit(ObjectFit::Cover)
					.overflow_hidden(),
				replaced(),
				img(Arc::clone(&self.flag)),
			]))
			.child(uniform_list("rows", 2, rows).h(px(64.)))
			.child(
				div()
					.id("animated")
					.h(px(64.))
					.overflow_y_scroll()
					.child(row([
						asset(BLINK_GIF),
						asset(BLINK_WEBP),
						img(Arc::clone(&self.blink)),
					]))
					.child(presses(self.presses))
					.child(div().h(px(200.))),
			)
	}
}

/// The flag at the size it has, at the sizes that a width or a height gives it, and in gray; an
/// image that is missing; and the image that the device test serves and the one that it saves.
fn sizes() -> [Img; 7] {
	[
		asset(FLAG),
		asset(FLAG).w(px(80.)),
		asset(FLAG).h(px(10.)),
		asset(FLAG).grayscale(true),
		asset(MISSING),
		img(SERVED),
		img(Path::new(SAVED)),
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

/// The image that the device test serves when it is told to, with a blue box in its place while it
/// loads and a green one if nothing serves it. It is served again each time it is shown.
fn replaced() -> Img {
	img(SERVED_LATE)
		.cache_policy(ImageCachePolicy::None)
		.with_loading(|| div().w(px(30.)).h(px(20.)).bg(blue()).into_any_element())
		.with_fallback(|| div().size(px(20.)).bg(green()).into_any_element())
}

/// What [`BLINK_GIF`] shows, in the frames that the app makes of it.
fn blink() -> RenderImage {
	// The pixels are blue, green, red and alpha, whatever their type calls them.
	let frames = [[0, 0, 0xff, 0xff], [0xff, 0, 0, 0xff]].map(|color| {
		let pixels = RgbaImage::from_pixel(40, 20, Rgba(color));
		Frame::from_parts(pixels, 0, 0, Delay::from_numer_denom_ms(500, 1))
	});
	RenderImage::new(Vec::from(frames))
}

/// How many fingers went down, after an animated image.
fn presses(presses: u32) -> StyledText {
	const BLINK: &str = ":blink:";
	let blink = InlineImage::new(SharedUri::from(BLINK_GIF), size(px(40.), px(20.)));
	StyledText::new(format!("{BLINK} Pressed {presses}"))
		.with_inline_images([(0..BLINK.len(), blink)])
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
			clicks: 0,
			presses: 0,
			flag: Arc::new(Image::from_bytes(
				ImageFormat::Png,
				include_bytes!("../../../android/examples/src/images/assets/flag.png").to_vec(),
			)),
			blink: Arc::new(blink()),
		})
	})
}
