//! SVG icons scaled to the widths of their elements, in their colors, and an icon that a touch
//! changes. The icons are built into the example's library.

use std::borrow::Cow;

use gpui::prelude::*;
use gpui::{
	App, Application, AssetSource, Div, Result, SharedString, Svg, Window, WindowHandle,
	WindowOptions, div, px, rgb, svg, white,
};

/// 20 by 10: its left half is covered.
const HALF: &str = "icons/half.svg";

/// 10 by 20, all of it covered.
const TALL: &str = "icons/tall.svg";

/// The example has no such icon.
const MISSING: &str = "icons/missing.svg";

/// The icons of the example, by path.
const ICONS: [(&str, &str); 2] = [
	(HALF, include_str!("../assets/icons/half.svg")),
	(TALL, include_str!("../assets/icons/tall.svg")),
];

/// The example's assets: its icons.
#[derive(Debug)]
pub struct Icons;

impl AssetSource for Icons {
	fn load(&self, path: &str) -> Result<Option<Cow<'static, [u8]>>> {
		let icon = ICONS.iter().find(|(icon, _)| *icon == path);
		Ok(icon.map(|(_, document)| Cow::Borrowed(document.as_bytes())))
	}

	fn list(&self, path: &str) -> Result<Vec<SharedString>> {
		let icons = ICONS.iter().filter(|(icon, _)| icon.starts_with(path));
		Ok(icons.map(|(icon, _)| SharedString::from(*icon)).collect())
	}
}

fn main() {
	Application::new().with_assets(Icons).run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen: a row of icons, then an icon that a click turns from red to blue and
/// twice as wide, and back, and how many clicks it has had.
#[derive(Debug)]
pub struct Screen {
	clicks: u32,
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let click = cx.listener(|screen: &mut Self, _, _, cx| {
			screen.clicks += 1;
			cx.notify();
		});
		let clicked = if self.clicks.is_multiple_of(2) {
			icon(HALF).size(px(40.)).text_color(rgb(0xff_0000))
		} else {
			icon(HALF).w(px(80.)).h(px(40.)).text_color(rgb(0x00_00ff))
		};
		div()
			.size_full()
			.bg(white())
			.child(row([
				icon(HALF).size(px(40.)).text_color(rgb(0xff_0000)),
				icon(HALF).w(px(80.)).h(px(40.)).text_color(rgb(0xff_0000)),
				icon(TALL).size(px(40.)).text_color(rgb(0xff_0000)),
				icon(HALF).size(px(40.)),
				icon(MISSING).size(px(40.)).text_color(rgb(0xff_0000)),
			]))
			.child(
				div()
					.flex()
					.child(div().p_1().child(clicked.id("click").on_click(click)))
					.child(div().p_1().child(format!("Clicked {}", self.clicks))),
			)
	}
}

fn icon(path: &'static str) -> Svg {
	svg().path(path)
}

/// A row with each of `icons` in an element of its own, which is as large as the icon and the
/// room around it.
fn row<const N: usize>(icons: [Svg; N]) -> Div {
	div()
		.flex()
		.children(icons.map(|icon| div().p_1().child(icon)))
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Screen>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Screen { clicks: 0 })
	})
}
