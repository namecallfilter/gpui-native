//! Boxes that Android's ripple shows pressed: a round box, a box with one round corner, a round box
//! that an active style also colors while it is pressed, and a round box in a box that scrolls.
//! Then a box with no ripple and no background, which an active style colors while it is
//! pressed. Last is a gray item that counts its clicks, with a blue pill in it that draws its
//! ripple while the item is pressed, so a touch anywhere on the item shows the pill's ripple.
//!
//! Each box shows its label in its middle, where the example's tests press it, and the item
//! shows its count under its pill.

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

/// The app's one screen, with how many times the item was clicked.
#[derive(Debug)]
pub struct Boxes {
	item_clicks: usize,
}

impl Render for Boxes {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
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
			.child(
				div()
					.id("item")
					.group("item")
					.flex()
					.flex_col()
					.items_center()
					.gap_y(px(4.))
					.w(px(160.))
					.py(px(8.))
					.bg(rgb(GRAY))
					.on_click(cx.listener(|boxes, _, _, cx| {
						boxes.item_clicks += 1;
						cx.notify();
					}))
					.child(
						div()
							.flex()
							.items_center()
							.justify_center()
							.w(px(56.))
							.h(px(32.))
							.rounded(px(16.))
							.bg(rgb(BLUE))
							.group_ripple("item", rgba(SHADE))
							.child("Pill"),
					)
					.child(format!("Clicked {}", self.item_clicks)),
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
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Boxes { item_clicks: 0 })
	})
}
