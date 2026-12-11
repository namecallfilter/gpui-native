//! Children drawn past the bounds of their parents, and parents that cut them off there, on a white
//! screen.
//!
//! The first row is four gray areas 64 by 40 dp, each the grandparent of a box, in a parent its
//! size. "Up" is white and 8 dp up, and casts its shadow past its parent and the area. "Moved" is
//! blue, 40 dp wide, and moved 40 dp right, past them. "Up cut" and "Moved cut" are the same in a
//! parent whose overflow is hidden, which cuts them off where the area ends; the parent of "Moved
//! cut" hides it only across, which cuts it off both ways too, as GPUI does. A click on "Toggle cut",
//! under the row, has that parent show what overflows it, and the next hide it again. A
//! click on "Toggle fade", beside it, has the element that scrolls and the list, last, drawn at half
//! their opacity, and the next draws them at their full opacity again. Under the two, "Up faded" and
//! "Moved faded" are the same as "Up" and "Moved" in a parent at half its opacity, which fades them,
//! past it too. "Out cut", beside them, is blue and moved 64 dp right, wholly past a parent whose
//! overflow is hidden, which cuts it off whole, so that accessibility services are not shown it.
//! "Off screen", beside it, is blue and moved 4000 dp right, out of the window, in a parent that
//! cuts nothing, so that accessibility services are not shown it either.
//!
//! The second row, which wraps, is six gray parents 56 by 40 dp, each with a 4 dp border, black at
//! half its opacity, and a red child that reaches 8 dp past each of its edges, or 12 dp in the last.
//! "Visible" shows the child past it. The others cut it off, both ways, as GPUI does: "Both", whose overflow is hidden,
//! inside its border, "Across", whose overflow is hidden only across, inside its top and bottom
//! border, "Down", whose overflow is hidden only down, inside its left and right border, and "Clear",
//! whose border has no color and whose overflow is hidden, at its bounds. "Overlay", whose border
//! is an overlay and whose overflow is hidden, cuts it at its bounds too, and the child, which its
//! border takes no room from, reaches 12 dp past each edge.
//!
//! Then a blue band, "Scroll band", with a gray element that scrolls under it, and last a blue band,
//! "List band", with a gray list under it. Each is scrolled 20 dp down, so that half of its first row
//! is above it, and has the same rows: each 40 dp tall, with a white box as tall and 80 dp wide, 8 dp
//! up, on the left in an even row and on the right in an odd one, so that a box's shadow falls on
//! the next row, where it has no box. The boxes are "Scrolled 0" to "Scrolled 5" in the element that
//! scrolls, and "Row 0" to "Row 5" in the list.

use gpui::native::{SafeAreaElement, StyledExt};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Application, ClickEvent, Div, ListAlignment, ListOffset, ListState, Result,
	ScrollHandle, SharedString, Window, WindowHandle, WindowOptions, div, list, point, px, rgb,
	rgba, white,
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

/// Black at half its opacity, the border of the second row's parents.
const SHADE: u32 = 0x0000_0080;

/// The opacity of the parents of "Up faded" and "Moved faded", and of the element that scrolls and the
/// list once they are faded.
const FADED: f32 = 0.5;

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
	/// Whether the parent of "Moved cut" hides what overflows it.
	cut: bool,
	/// Whether the element that scrolls and the list are drawn at half their opacity.
	faded: bool,
}

impl Render for Overflow {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let toggle_cut = cx.listener(|screen: &mut Self, _: &ClickEvent, _, cx| {
			screen.cut = !screen.cut;
			cx.notify();
		});
		let toggle_fade = cx.listener(|screen: &mut Self, _: &ClickEvent, _, cx| {
			screen.faded = !screen.faded;
			cx.notify();
		});
		let raised = |label| labelled(label, 64.).bg(white()).elevation(px(ELEVATION));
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
					.child(area(parent().child(raised("Up"))))
					.child(area(parent().child(moved("Moved"))))
					.child(area(parent().overflow_hidden().child(raised("Up cut"))))
					.child(area(
						parent()
							// Across alone, so that the toggle changes one axis of the parent's
							// overflow, which the host redraws the parent for by itself.
							.when(self.cut, Div::overflow_x_hidden)
							.child(moved("Moved cut")),
					)),
			)
			.child(
				div()
					.flex()
					.gap(px(24.))
					.child(div().id("toggle").child("Toggle cut").on_click(toggle_cut))
					.child(div().id("fade").child("Toggle fade").on_click(toggle_fade)),
			)
			.child(
				div()
					.flex()
					.gap(px(24.))
					.child(area(parent().opacity(FADED).child(raised("Up faded"))))
					.child(area(parent().opacity(FADED).child(moved("Moved faded"))))
					.child(area(parent().overflow_hidden().child(
						labelled("Out cut", 40.).bg(rgb(BLUE)).translate_x(px(64.)),
					)))
					.child(area(
						parent().child(
							labelled("Off screen", 40.)
								.bg(rgb(BLUE))
								.translate_x(px(4000.)),
						),
					)),
			)
			.child(
				div()
					.flex()
					.flex_wrap()
					.gap(px(24.))
					.child(cutting("Visible", |parent| parent))
					.child(cutting("Both", Div::overflow_hidden))
					.child(cutting("Across", Div::overflow_x_hidden))
					.child(cutting("Down", Div::overflow_y_hidden))
					.child(cutting("Clear", |parent| {
						parent.overflow_hidden().border_color(rgba(0))
					}))
					.child(cutting("Overlay", |parent| {
						parent.overflow_hidden().border_overlay()
					})),
			)
			.child(
				div().child(band("Scroll band")).child(
					div()
						.id("scrolls")
						.h(px(3. * ROW))
						.overflow_y_scroll()
						.track_scroll(&self.scroll)
						.bg(rgb(GRAY))
						.when(self.faded, |scrolls| scrolls.opacity(FADED))
						.children((0..ROWS).map(|row| raised_row(format!("Scrolled {row}"), row))),
				),
			)
			.child(
				div().child(band("List band")).child(
					list(self.list.clone(), list_row)
						.h(px(3. * ROW))
						.bg(rgb(GRAY))
						.when(self.faded, |list| list.opacity(FADED)),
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
/// `label` that reaches 8 dp past each of its edges, as its insets are from inside the border, or
/// 12 dp if the border is an overlay, which takes no room.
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
fn labelled(label: impl Into<SharedString>, width: f32) -> Div {
	div()
		.flex()
		.flex_none()
		.items_center()
		.justify_center()
		.w(px(width))
		.h(px(ROW))
		.child(label.into())
}

/// The list's row `row`.
fn list_row(row: usize, _: &mut Window, _: &mut App) -> AnyElement {
	raised_row(format!("Row {row}"), row).into_any_element()
}

/// The row `row` of the element that scrolls or of the list, with its box, labelled `label`, on the
/// left if it is even and on the right if it is odd.
fn raised_row(label: String, row: usize) -> Div {
	div()
		.flex()
		.w_full()
		.h(px(ROW))
		.when(row % 2 == 1, Div::justify_end)
		.child(labelled(label, 80.).bg(white()).elevation(px(ELEVATION)))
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
		cx.new(|_| Overflow {
			scroll,
			list,
			cut: true,
			faded: false,
		})
	})
}
