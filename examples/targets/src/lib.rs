//! Boxes 24 dp square that take touches in boxes 48 dp square centered on them, each red and with a
//! ripple, and lines that count each box's clicks and say which box a pointer last went down on.
//! "Small" sits in the middle of a row 48 dp square that leaves its box room and occludes what is
//! under it, and is filled by an element that keeps a pointer going down on it to itself, as
//! "Inside". "Left" and "Right" sit 8 dp apart, so their boxes overlap. "Covered" has a bar
//! 8 dp tall over the top of its box, its later sibling, which only places a gray square. "Under" has a dark bar over the top half
//! of it and of its box, its later sibling, which occludes it, and the two are in a row that counts
//! the pointers going down on it, as "Around", which a pointer on the bar is not. "Cut" sits in a
//! parent no larger than it, which cuts its box. "Late" sits alone at the start of a row and takes
//! touches only in itself until a click on "Give Late a box", beside it, gives it its box, and the
//! button then reads "Late has a box".

use gpui::native::{AccessibleElement, RippleElement, TouchTargetElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, MouseButton, Result, SharedString, Stateful, Window, WindowHandle,
	WindowOptions, div, px, rgb, rgba, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The side of each box, in dp.
const SIDE: f32 = 24.;

/// The side of the box each takes touches in, in dp.
const TARGET: f32 = 48.;

/// The boxes, in the order their counts are shown.
const BOXES: [&str; 7] = ["Small", "Left", "Right", "Covered", "Under", "Cut", "Late"];

/// The app's one screen.
#[derive(Debug, Default)]
pub struct Targets {
	/// How many times each of [`BOXES`] was clicked.
	clicks: [u32; 7],
	/// The box a pointer last went down on.
	pressed: Option<&'static str>,
	/// How many times a pointer went down on the row around "Under" and the bar over it.
	downs_around: u32,
	/// Whether "Late" takes touches in a box [`TARGET`] square.
	late_box: bool,
}

impl Targets {
	/// A box that takes touches in a box [`TARGET`] square and is labelled `label`, the box at
	/// `index` in [`BOXES`].
	fn target(index: usize, cx: &mut Context<Self>) -> Stateful<Div> {
		Self::plain(index, cx).touch_target(px(TARGET))
	}

	/// The row of "Late", which takes touches in a box [`TARGET`] square only once the button
	/// beside it is clicked.
	fn late(&self, cx: &mut Context<Self>) -> Div {
		div()
			.flex()
			.items_center()
			.gap_x(px(48.))
			.h(px(TARGET))
			.child(Self::plain(6, cx).when(self.late_box, |late| late.touch_target(px(TARGET))))
			.child(
				div()
					.id("give")
					.child(if self.late_box {
						"Late has a box"
					} else {
						"Give Late a box"
					})
					.on_click(cx.listener(|targets: &mut Self, _, _, cx| {
						targets.late_box = true;
						cx.notify();
					})),
			)
	}

	/// The box at `index` in [`BOXES`], which takes touches only in itself.
	fn plain(index: usize, cx: &mut Context<Self>) -> Stateful<Div> {
		let label = BOXES[index];
		div()
			.id(label)
			.flex_none()
			.size(px(SIDE))
			.bg(rgb(0xff_0000))
			.ripple(rgba(0x0000_0080))
			.accessibility(|a| a.label(label))
			.on_mouse_down(
				MouseButton::Left,
				cx.listener(move |targets: &mut Self, _, _, cx| {
					targets.pressed = Some(label);
					cx.notify();
				}),
			)
			.on_click(cx.listener(move |targets: &mut Self, _, _, cx| {
				targets.clicks[index] += 1;
				cx.notify();
			}))
	}
}

impl Render for Targets {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let counts = BOXES
			.iter()
			.zip(self.clicks)
			.map(|(label, clicks)| SharedString::from(format!("{label}: {clicks}")));
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.p(px(16.))
			.bg(white())
			.text_xs()
			.children(counts)
			.child(format!("Pressed: {}", self.pressed.unwrap_or("none")))
			.child(format!("Around: {}", self.downs_around))
			.child(
				div()
					.flex()
					.items_center()
					.justify_center()
					.size(px(TARGET))
					.occlude()
					.child(Self::target(0, cx).child(div().size_full().on_mouse_down(
						MouseButton::Left,
						cx.listener(|targets: &mut Self, _, _, cx| {
							targets.pressed = Some("Inside");
							cx.stop_propagation();
							cx.notify();
						}),
					))),
			)
			.child(
				div()
					.flex()
					.items_center()
					.gap_x(px(8.))
					.h(px(TARGET))
					.child(Self::target(1, cx))
					.child(Self::target(2, cx)),
			)
			.child(
				div()
					.relative()
					.size(px(TARGET))
					.child(Self::target(3, cx).absolute().top(px(12.)).left(px(12.)))
					.child(
						div()
							.absolute()
							.top_0()
							.left_0()
							.w(px(TARGET))
							.h(px(8.))
							.child(div().size(px(8.)).bg(rgb(0x80_8080))),
					),
			)
			.child(
				div()
					.relative()
					.size(px(TARGET))
					.on_mouse_down(
						MouseButton::Left,
						cx.listener(|targets: &mut Self, _, _, cx| {
							targets.downs_around += 1;
							cx.notify();
						}),
					)
					.child(Self::target(4, cx).absolute().top(px(12.)).left(px(12.)))
					.child(
						div()
							.absolute()
							.top_0()
							.left_0()
							.w(px(TARGET))
							.h(px(TARGET / 2.))
							.bg(rgb(0x40_4040))
							.occlude(),
					),
			)
			.child(div().flex_none().size(px(SIDE)).child(Self::target(5, cx)))
			.child(self.late(cx))
	}
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Targets>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Targets::default())
	})
}
