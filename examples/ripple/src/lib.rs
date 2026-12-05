//! Boxes that Android's ripple shows pressed: a round box, a box with one round corner, a round box
//! that an active style also colors while it is pressed, and a round box in a box that scrolls.
//! Last is a box with no ripple and no background, which an active style colors while it is
//! pressed.
//!
//! Each box shows its label in its middle, where the example's tests press it.

use gpui::native::{RippleElement, SafeAreaElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Result, Window, WindowHandle, WindowOptions, div, px, rgb, rgba, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const BLUE: u32 = 0x3b_6ea5;
const GREEN: u32 = 0x30_a050;
const GRAY: u32 = 0xdd_dddd;
/// Black at half.
const SHADE: u32 = 0x0000_0080;

/// The app's one screen.
#[derive(Debug)]
pub struct Boxes;

impl Render for Boxes {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.text_xs()
			.child(pressable("Round").rounded(px(40.)))
			.child(pressable("Corner").rounded_tl(px(40.)))
			.child(
				pressable("Active")
					.id("active")
					.rounded(px(40.))
					.active(|style| style.bg(rgb(GREEN))),
			)
			.child(
				div()
					.id("scroll")
					.overflow_y_scroll()
					.w(px(200.))
					.h(px(100.))
					.bg(rgb(GRAY))
					.child(pressable("Scrolled").rounded(px(40.)))
					.child(div().h(px(100.))),
			)
			.child(
				div()
					.id("pressed")
					.flex()
					.items_center()
					.justify_center()
					.size(px(80.))
					.active(|style| style.bg(rgb(GREEN)))
					.child("Pressed"),
			)
	}
}

/// A blue box 160 by 80 dp with the text `label` in its middle, which Android's ripple shows
/// pressed.
fn pressable(label: &'static str) -> Div {
	div()
		.flex()
		.items_center()
		.justify_center()
		.w(px(160.))
		.h(px(80.))
		.bg(rgb(BLUE))
		.ripple(rgba(SHADE))
		.child(label)
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Boxes>> {
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Boxes))
}
