//! Children drawn past the bounds of their parents, and parents that cut them off there, on a white
//! screen.
//!
//! The first row is four gray areas 64 by 40 dp, each the grandparent of a box, in a parent its
//! size. "Up" is white and 8 dp up, and casts its shadow past its parent and the area. "Moved" is
//! blue, 40 dp wide, and moved 40 dp right, past them. "Up cut" and "Moved cut" are the same in a
//! parent whose overflow is hidden, which cuts them off where the area ends.
//!
//! The second row is five gray parents 56 by 40 dp, each with a 4 dp border, black at half its
//! opacity, and a red child that reaches 8 dp past each of its edges. "Visible" shows the child past
//! it. The others cut it off, both ways, as GPUI does: "Both", whose overflow is hidden, inside its
//! border, "Across", whose overflow is hidden only across, inside its top and bottom border, "Down",
//! whose overflow is hidden only down, inside its left and right border, and "Clear", whose border
//! has no color and whose overflow is hidden, at its bounds.
//!
//! Then a blue band, "Scroll band", with an element that scrolls under it, scrolled 20 dp down, so
//! that half of its first row, which is red, is above it. The rows are 40 dp tall, red and then
//! green.
//!
//! Last, a blue band, "List band", with a gray list under it, scrolled 20 dp down. Each of its rows
//! is 40 dp tall, with a white box as tall and 80 dp wide, 8 dp up, on the left in an even row and
//! on the right in an odd one, so that a box's shadow falls on the next row, where it has no box.

use gpui::native::{SafeAreaElement, StyledExt};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Application, Div, ListAlignment, ListOffset, ListState, Result, ScrollHandle,
	Window, WindowHandle, WindowOptions, div, list, point, px, rgb, rgba, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const GRAY: u32 = 0xdd_dddd;
const BLUE: u32 = 0x3b_6ea5;
const RED: u32 = 0xff_0000;
const GREEN: u32 = 0x00_ff00;

/// Black at half its opacity, the border of the second row's parents.
const SHADE: u32 = 0x0000_0080;

/// How far up the raised boxes are, in dp.
const ELEVATION: f32 = 8.;

/// How far down the element that scrolls and the list are scrolled, in dp: half a row.
const SCROLLED: f32 = 20.;

/// The height of a row of the element that scrolls and of the list, in dp.
const ROW: f32 = 40.;

const ROWS: usize = 6;

/// The app's one screen.
#[derive(Debug)]
pub struct Overflow {
	scroll: ScrollHandle,
	list: ListState,
}

impl Render for Overflow {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		let raised = || labelled("Up", 64.).bg(white()).elevation(px(ELEVATION));
		let raised_cut = || labelled("Up cut", 64.).bg(white()).elevation(px(ELEVATION));
		let moved = |label| labelled(label, 40.).bg(rgb(BLUE)).translate_x(px(40.));
		div()
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.flex()
			.flex_col()
			.gap(px(32.))
			.bg(white())
			.text_xs()
			.child(
				div()
					.flex()
					.gap(px(24.))
					.child(area(parent().child(raised())))
					.child(area(parent().child(moved("Moved"))))
					.child(area(parent().overflow_hidden().child(raised_cut())))
					.child(area(parent().overflow_hidden().child(moved("Moved cut")))),
			)
			.child(
				div()
					.flex()
					.gap(px(24.))
					.child(cutting("Visible", |parent| parent))
					.child(cutting("Both", Div::overflow_hidden))
					.child(cutting("Across", Div::overflow_x_hidden))
					.child(cutting("Down", Div::overflow_y_hidden))
					.child(cutting("Clear", |parent| {
						parent.overflow_hidden().border_color(rgba(0))
					})),
			)
			.child(
				div().child(band("Scroll band")).child(
					div()
						.id("scrolls")
						.h(px(2. * ROW))
						.overflow_y_scroll()
						.track_scroll(&self.scroll)
						.children((0..ROWS).map(|row| {
							let color = if row % 2 == 0 { RED } else { GREEN };
							div().h(px(ROW)).bg(rgb(color))
						})),
				),
			)
			.child(
				div().child(band("List band")).child(
					list(self.list.clone(), list_row)
						.h(px(3. * ROW))
						.bg(rgb(GRAY)),
				),
			)
	}
}

/// A gray area 64 by 40 dp, which holds `parent`.
fn area(parent: Div) -> Div {
	div().w(px(64.)).h(px(40.)).bg(rgb(GRAY)).child(parent)
}

/// A parent 64 by 40 dp, the size of the area it is in.
fn parent() -> Div {
	div().w(px(64.)).h(px(40.))
}

/// A gray parent 56 by 40 dp with a border of [`SHADE`], styled by `style`, and a red child labelled
/// `label` that reaches 8 dp past each of its edges: its insets are from inside the border.
fn cutting(label: &'static str, style: impl FnOnce(Div) -> Div) -> Div {
	let parent = div()
		.relative()
		.w(px(56.))
		.h(px(40.))
		.bg(rgb(GRAY))
		.border(px(4.))
		.border_color(rgba(SHADE));
	style(parent).child(
		div()
			.absolute()
			.top(px(-12.))
			.left(px(-12.))
			.right(px(-12.))
			.bottom(px(-12.))
			.flex()
			.items_center()
			.justify_center()
			.bg(rgb(RED))
			.child(label),
	)
}

/// A blue band 40 dp tall labelled `label`.
fn band(label: &'static str) -> Div {
	div()
		.flex()
		.items_center()
		.justify_center()
		.h(px(ROW))
		.bg(rgb(BLUE))
		.child(label)
}

/// A box 40 dp tall and `width` dp wide with `label` in its middle.
fn labelled(label: &'static str, width: f32) -> Div {
	div()
		.flex()
		.flex_none()
		.items_center()
		.justify_center()
		.w(px(width))
		.h(px(ROW))
		.child(label)
}

/// The list's row `row`, with its box on the left if it is even and on the right if it is odd.
fn list_row(row: usize, _: &mut Window, _: &mut App) -> AnyElement {
	let label = ["Row 0", "Row 1", "Row 2", "Row 3", "Row 4", "Row 5"][row];
	div()
		.flex()
		.w_full()
		.h(px(ROW))
		.when(row % 2 == 1, Div::justify_end)
		.child(labelled(label, 80.).bg(white()).elevation(px(ELEVATION)))
		.into_any_element()
}

/// Opens the app's window, with the element that scrolls and the list scrolled half a row down.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Overflow>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		let scroll = ScrollHandle::new();
		scroll.set_offset(point(px(0.), px(-SCROLLED)));
		let list = ListState::new(ROWS, ListAlignment::Top, px(0.));
		list.scroll_to(ListOffset {
			item_ix: 0,
			offset_in_item: px(SCROLLED),
		});
		cx.new(|_| Overflow { scroll, list })
	})
}
