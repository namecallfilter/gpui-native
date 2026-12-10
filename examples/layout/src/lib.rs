//! Boxes that the box model and flexbox place: a row that wraps with gaps between its boxes, boxes
//! spread along a row and in the middle across it, a box in the middle of its row by its auto
//! margins, a box kept to its largest width and its smallest height, a box as high as its aspect
//! ratio makes it, a box placed against the corner of its parent, a box in one that only places
//! it, which a tap on the inner box colors, and the next tap clears, and a box that is not displayed.
//!
//! Each box shows its label, by which the example's tests find it.

use gpui::native::SafeAreaElement;
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, Result, Window, WindowHandle, WindowOptions, div, px, rgb,
	white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug, Default)]
pub struct Boxes {
	/// Whether the box around G is colored.
	colored: bool,
}

impl Render for Boxes {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let color = cx.listener(|boxes: &mut Self, _: &ClickEvent, _, cx| {
			boxes.colored = !boxes.colored;
			cx.notify();
		});
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.p(px(8.))
			.bg(white())
			.text_xs()
			.child(
				area()
					.flex()
					.flex_wrap()
					.w(px(190.))
					.gap_x(px(10.))
					.gap_y(px(20.))
					.children(["A1", "A2", "A3"].map(|label| square(label, 60.))),
			)
			.child(
				area()
					.flex()
					.justify_between()
					.items_center()
					.w(px(200.))
					.h(px(60.))
					.child(square("B1", 20.))
					.child(square("B2", 20.)),
			)
			.child(
				area()
					.flex()
					.w(px(200.))
					.h(px(60.))
					.child(square("C", 40.).m_auto()),
			)
			.child(
				area().flex().w(px(200.)).child(
					labelled("D")
						.w(px(300.))
						.max_w(px(120.))
						.h(px(10.))
						.min_h(px(30.)),
				),
			)
			.child(labelled("E").w(px(80.)).map(|mut boxed| {
				boxed.style().aspect_ratio = Some(2.);
				boxed
			}))
			.child(
				area()
					.w(px(200.))
					.h(px(60.))
					.child(square("F1", 20.))
					.child(square("F2", 20.).absolute().right(px(10.)).bottom(px(5.))),
			)
			.child(
				area().w(px(200.)).child(
					div()
						.flex()
						.m(px(10.))
						.p(px(5.))
						.when(self.colored, |outer| outer.bg(rgb(0xa5_6e3b)))
						.child(square("G", 20.).id("G").on_click(color)),
				),
			)
			.child(div().hidden().child("H"))
	}
}

/// The parent of boxes, which shows where it is.
fn area() -> Div {
	div().bg(rgb(0xdd_dddd))
}

/// A box with the text `label` in it.
fn labelled(label: &'static str) -> Div {
	div().bg(rgb(0x3b_6ea5)).text_color(white()).child(label)
}

/// A box `size` dp square with the text `label` in it.
fn square(label: &'static str, size: f32) -> Div {
	labelled(label).size(px(size))
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Boxes>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Boxes::default())
	})
}
