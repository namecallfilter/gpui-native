//! Boxes whose layout the host moves over time, with no frame from the app, and what is laid out
//! around them with them: a box in a row that a tween widens and narrows, with a box after it whose
//! margin a spring moves to 0 and past it, a box whose left padding, a fraction of its row, a tween
//! moves as it is padded and, unless it is padded, while it is pressed, with its top padding in dp,
//! with a gap after it that a spring moves to 0 and no further, a box in a list's row that a tween
//! makes taller, a box that a tween folds to no height and unfolds to the height of the boxes in
//! it, and a box in an overlay that a tween widens. Buttons give the first box a width in dp, half its row or none of its own, move
//! the margin and the gap, pad the third box, grow the list's and the overlay's boxes, fold the
//! folded box and put a box more in it, and add a few hundred small boxes that are laid out with
//! them. A line says how wide the first box was when it was last laid out.
//!
//! Each box has its label, by which the example's tests find it, in a color that cannot be seen.

use std::ops::Range;
use std::time::Duration;

use gpui::native::{
	Animated, CubicBezier, MeasuredElement, SafeAreaElement, Timing, TransitionElement, overlay,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Bounds, Div, Pixels, Result, Window, WindowHandle, WindowOptions, div, px,
	relative, rgb, transparent_black, uniform_list, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const GRAY: u32 = 0xdd_dddd;
const RED: u32 = 0xc0_3030;
const BLUE: u32 = 0x3b_6ea5;
const GREEN: u32 = 0x30_a050;
const ORANGE: u32 = 0xe0_8020;
const PURPLE: u32 = 0x80_40c0;

/// How wide and tall each box is, in dp, before it grows.
const SIZE: f32 = 40.;

/// How wide the first box is when it is wide, and how wide or tall the last two grow, in dp. The
/// first box, its margin and the box after it are then as wide as their row, or less.
const GROWN: f32 = 200.;

/// The margin left of the box after the first one and the gap after the padded box, in dp, which
/// "Shift" takes away.
const MARGIN: f32 = 40.;

/// The left padding of the padded box, and of the box while it is pressed unless it is padded, as
/// fractions of the width of its row. Only its left is padded, and its top while it is pressed, so
/// that a padding moved on another side than its own would be seen.
const PADDING: f32 = 0.1;
const PRESSED_PADDING: f32 = 0.05;

/// The top padding of the padded box while it is pressed unless it is padded, in dp, a unit its
/// own padding is not in.
const PRESSED_TOP: f32 = 12.;

/// How long each tween takes.
const TWEEN: Duration = Duration::from_secs(3);

/// How many small boxes "Many" adds.
const MANY: usize = 300;

/// How many boxes are in the folded box, one under the other, each `SIZE` tall, unless "More"
/// puts one more in it.
const FOLDED_ROWS: usize = 3;

/// The width that the first box is given.
#[derive(Debug, Default, Clone, Copy)]
enum Width {
	#[default]
	Narrow,
	Wide,
	/// Half of the row it is in.
	Half,
	/// None of its own: as wide as its label.
	Auto,
}

/// The app's one screen.
#[derive(Debug, Default)]
#[expect(
	clippy::struct_excessive_bools,
	reason = "each is what one button toggles, apart from the others"
)]
pub struct Reflow {
	width: Width,
	/// Whether the box after the first has no margin and the padded box no gap after it.
	shifted: bool,
	padded: bool,
	/// Whether the box in the list's row and the box in the overlay have grown.
	grown: bool,
	/// Whether the folded box has no height, rather than that of the boxes in it.
	folded: bool,
	/// Whether the folded box has a box more in it.
	more: bool,
	many: bool,
	/// How wide the first box was when it was last laid out, in dp.
	laid_out: f32,
}

impl Reflow {
	fn render_rows(&self, rows: Range<usize>) -> Vec<Div> {
		let height = if self.grown { GROWN } else { SIZE };
		rows.map(|_| {
			labelled("Row box", ORANGE)
				.w(px(SIZE))
				.h(px(height))
				.transition(Animated::Size, tween())
		})
		.collect()
	}
}

impl Render for Reflow {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let measured = cx.listener(|reflow: &mut Self, frame: &Bounds<Pixels>, _, cx| {
			reflow.laid_out = f32::from(frame.size.width);
			cx.notify();
		});
		let width = self.width;
		let widened = labelled("Widened", RED)
			.id("widened")
			.h(px(SIZE))
			.map(|widened| match width {
				Width::Narrow => widened.w(px(SIZE)),
				Width::Wide => widened.w(px(GROWN)),
				Width::Half => widened.w(relative(0.5)),
				Width::Auto => widened,
			})
			.transition(Animated::Size, tween())
			.on_layout(measured);
		let shifted = px(if self.shifted { 0. } else { MARGIN });
		let after = labelled("After", BLUE)
			.size(px(SIZE))
			.ml(shifted)
			.transition(Animated::Margin, spring());
		let padded = labelled("Padded", GREEN)
			.id("padded")
			.map(|padded| {
				if self.padded {
					padded.pl(relative(PADDING))
				} else {
					padded.active(|style| style.pl(relative(PRESSED_PADDING)).pt(px(PRESSED_TOP)))
				}
			})
			.transition(Animated::Padding, tween());
		let gap_end = labelled("Gap end", ORANGE).size(px(SIZE));
		let grown = if self.grown { GROWN } else { SIZE };
		let rows = cx.processor(|reflow: &mut Self, rows, _, _| reflow.render_rows(rows));
		let folded = div()
			.flex()
			.flex_col()
			.flex_none()
			.w(px(GROWN))
			.overflow_hidden()
			.bg(rgb(GRAY))
			.when(self.folded, |folded| folded.h(px(0.)))
			.children((0..FOLDED_ROWS + usize::from(self.more)).map(|_| {
				labelled("Fold row", PURPLE)
					.flex_none()
					.w_full()
					.h(px(SIZE))
			}))
			.transition(Animated::Size, tween());
		div()
			.flex()
			.flex_col()
			.gap(px(16.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.text_xs()
			.child(stage().child(widened).child(after))
			.child(
				stage()
					.gap_x(shifted)
					.transition(Animated::Gap, spring())
					.child(padded)
					.child(gap_end),
			)
			.child(uniform_list("rows", 1, rows).h(px(GROWN)))
			.child(folded)
			.child(format!("Width: {:.1}", self.laid_out))
			.child(button("Narrow", cx, |reflow| reflow.width = Width::Narrow))
			.child(button("Wide", cx, |reflow| reflow.width = Width::Wide))
			.child(button("Half", cx, |reflow| reflow.width = Width::Half))
			.child(button("Auto", cx, |reflow| reflow.width = Width::Auto))
			.child(button("Shift", cx, |reflow| {
				reflow.shifted = !reflow.shifted;
			}))
			.child(button("Pad", cx, |reflow| reflow.padded = !reflow.padded))
			.child(button("Grow", cx, |reflow| reflow.grown = !reflow.grown))
			.child(button("Fold", cx, |reflow| reflow.folded = !reflow.folded))
			.child(button("More", cx, |reflow| reflow.more = !reflow.more))
			.child(button("Many", cx, |reflow| reflow.many = !reflow.many))
			.when(self.many, |root| {
				root.child(
					div()
						.flex()
						.flex_wrap()
						.children((0..MANY).map(|_| div().size(px(4.)).m(px(1.)).bg(rgb(GRAY)))),
				)
			})
			.child(
				overlay().flex().justify_end().items_end().p(px(16.)).child(
					labelled("Overlay box", PURPLE)
						.w(px(grown))
						.h(px(SIZE))
						.transition(Animated::Size, tween()),
				),
			)
	}
}

fn tween() -> Timing {
	Timing::tween(TWEEN, CubicBezier::LINEAR)
}

fn spring() -> Timing {
	Timing::spring(16., 0.4)
}

/// A gray area 300 dp wide that lays its children out in a row.
fn stage() -> Div {
	div().flex().w(px(300.)).bg(rgb(GRAY))
}

/// A box of `color` with the text `label` in it, drawn in no color.
fn labelled(label: &'static str, color: u32) -> Div {
	div()
		.bg(rgb(color))
		.text_color(transparent_black())
		.child(label)
}

/// A button that says `label` and makes `change` when it is clicked.
fn button(
	label: &'static str, cx: &mut Context<Reflow>, change: fn(&mut Reflow),
) -> impl IntoElement {
	div()
		.id(label)
		.child(label)
		.on_click(cx.listener(move |reflow: &mut Reflow, _, _, cx| {
			change(reflow);
			cx.notify();
		}))
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Reflow>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Reflow::default())
	})
}
