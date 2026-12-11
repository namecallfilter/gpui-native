//! A box that says the frame the host lays it out in, beside a sidebar that the buttons below it
//! make narrow or wide, a button that stops and starts the box's measuring of itself, a count of
//! the frames the box has been told of, and a list whose rows each say theirs.
//!
//! Each learns its frame from `on_layout`, so it says nothing of it until the host has laid it
//! out, and says a new one a frame after that changes. While the box does not measure itself, it
//! says the frame it was last told of.
//!
//! Under them, two bars that the host lays out as wide as the box and draws under it, from the
//! box's frame and with no render from the app: one at the start of its row, and one at the end of
//! its own, whose left edge moves as its width does. Each is at the box's frame in the first frame
//! it is drawn in, and moves to each new frame of the box under a transition. "Hide the bar" takes
//! them out and "Show the bar" puts them back, following the box. "Stop following" has them go back
//! to their own width at their edge of their rows, under the transition, and "Follow the box" has
//! them follow the box again.

use std::ops::Range;
use std::time::Duration;

use gpui::native::{
	AccessibleElement, Animated, CubicBezier, FrameElement, FrameHandle, MeasuredElement,
	SafeAreaElement, Timing, TransitionElement,
};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Application, Bounds, Div, Pixels, Result, Stateful, Window, WindowHandle,
	WindowOptions, div, px, rgb, uniform_list, white,
};

/// How many rows the list has.
const ROWS: usize = 3;

/// The bar's own width, in dp.
const BAR: f32 = 24.;

/// How long the bar takes to move to a new frame of the box.
const MOVE: Duration = Duration::from_millis(600);

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Measure {
	wide: bool,
	measuring: bool,
	frame: Option<Bounds<Pixels>>,
	/// How many frames the box has been told of.
	told: usize,
	rows: [Option<Bounds<Pixels>>; ROWS],
	/// The frame that the box is laid out in, which the bar follows.
	box_frame: FrameHandle,
	bar: Bar,
}

/// What the app shows of the bar.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Bar {
	/// The bar follows the box's frame.
	Following,
	/// The bar has its own width, at the start of its row.
	Own,
	Hidden,
}

/// The edge of its row that a bar is at while it does not follow the box.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Edge {
	Start,
	End,
}

impl Render for Measure {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let measured = cx.listener(|measure: &mut Self, frame: &Bounds<Pixels>, _, cx| {
			measure.frame = Some(*frame);
			measure.told += 1;
			cx.notify();
		});
		let rows = cx.processor(|measure: &mut Self, rows: Range<usize>, _, cx| {
			rows.map(|row| measure.row(row, cx)).collect::<Vec<_>>()
		});
		let sidebar = if self.wide { 200. } else { 100. };
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.p(px(8.))
			.bg(white())
			.child(
				div()
					.flex()
					.gap_x(px(8.))
					.h(px(80.))
					.child(div().w(px(sidebar)).bg(rgb(0xdd_dddd)))
					.child(
						div()
							.flex_1()
							.min_w(px(0.))
							.track_frame(&self.box_frame)
							.bg(rgb(0x3b_6ea5))
							.text_color(white())
							.when(self.measuring, |measured_box| {
								measured_box.on_layout(measured)
							})
							.child(said(self.frame)),
					),
			)
			.child(button("narrow", "Narrow sidebar").on_click(cx.listener(
				|measure: &mut Self, _, _, cx| {
					measure.wide = false;
					cx.notify();
				},
			)))
			.child(button("wide", "Wide sidebar").on_click(cx.listener(
				|measure: &mut Self, _, _, cx| {
					measure.wide = true;
					cx.notify();
				},
			)))
			.child(
				button(
					"measuring",
					if self.measuring {
						"Stop measuring"
					} else {
						"Measure the box"
					},
				)
				.on_click(cx.listener(|measure: &mut Self, _, _, cx| {
					measure.measuring = !measure.measuring;
					cx.notify();
				})),
			)
			.child(format!("Frames the box was told of: {}", self.told))
			.children(self.bar_buttons(cx))
			.children([Edge::Start, Edge::End].map(|edge| {
				div()
					.relative()
					.h(px(8.))
					.when(self.bar != Bar::Hidden, |row| {
						row.child(self.render_bar(edge))
					})
			}))
			.child(uniform_list("rows", ROWS, rows).flex_grow())
	}
}

impl Measure {
	/// The buttons that hide and show the bar, and that stop and start its following of the box.
	fn bar_buttons(&self, cx: &mut Context<Self>) -> [Stateful<Div>; 2] {
		[
			button(
				"bar",
				if self.bar == Bar::Hidden {
					"Show the bar"
				} else {
					"Hide the bar"
				},
			)
			.on_click(cx.listener(|measure: &mut Self, _, _, cx| {
				measure.bar = if measure.bar == Bar::Hidden {
					Bar::Following
				} else {
					Bar::Hidden
				};
				cx.notify();
			})),
			button(
				"following",
				if self.bar == Bar::Following {
					"Stop following"
				} else {
					"Follow the box"
				},
			)
			.on_click(cx.listener(|measure: &mut Self, _, _, cx| {
				measure.bar = if measure.bar == Bar::Following {
					Bar::Own
				} else {
					Bar::Following
				};
				cx.notify();
			})),
		]
	}

	/// The bar at `edge` of its row, which follows the box's frame while it is [`Bar::Following`].
	fn render_bar(&self, edge: Edge) -> impl IntoElement {
		let tween = || Timing::tween(MOVE, CubicBezier::LINEAR);
		let (id, label) = match edge {
			Edge::Start => ("bar-under", "Bar"),
			Edge::End => ("bar-at-end", "Bar at the end"),
		};
		div()
			.id(id)
			.absolute()
			.top_0()
			.map(|bar| match edge {
				Edge::Start => bar.left_0(),
				Edge::End => bar.right_0(),
			})
			.h_full()
			.w(px(BAR))
			.bg(rgb(0xe0_6c2f))
			.accessibility(|a| a.label(label))
			.transition(Animated::Size, tween())
			.transition(Animated::Translate, tween())
			.when(self.bar == Bar::Following, |bar| {
				bar.w_frame(self.box_frame.width())
					.translate_x_frame(self.box_frame.left())
			})
	}

	/// The list's row `row`, which is inset from the sides of the list.
	fn row(&self, row: usize, cx: &mut Context<Self>) -> AnyElement {
		let measured = cx.listener(move |measure: &mut Self, frame: &Bounds<Pixels>, _, cx| {
			measure.rows[row] = Some(*frame);
			cx.notify();
		});
		div()
			.mx(px(16.))
			.p(px(8.))
			.bg(rgb(0xdd_dddd))
			.on_layout(measured)
			.child(format!("Row {row}: {}", said(self.rows[row])))
			.into_any_element()
	}
}

/// What an element that was last told of `frame` says.
fn said(frame: Option<Bounds<Pixels>>) -> String {
	frame.map_or_else(
		|| "Not laid out yet".to_owned(),
		|Bounds { origin, size }| {
			format!(
				"{:.1} by {:.1} dp at {:.1}, {:.1}",
				f32::from(size.width),
				f32::from(size.height),
				f32::from(origin.x),
				f32::from(origin.y)
			)
		},
	)
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.text_color(white())
		.child(label)
}

/// Opens the app's window, with a narrow sidebar, nothing laid out yet and the bar following the
/// box.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Measure>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Measure {
			wide: false,
			measuring: true,
			frame: None,
			told: 0,
			rows: [None; ROWS],
			box_frame: FrameHandle::new(cx),
			bar: Bar::Following,
		})
	})
}
