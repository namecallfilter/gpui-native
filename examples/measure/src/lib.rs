//! A box that says the frame the host lays it out in, beside a sidebar that the buttons below it
//! make narrow or wide, a button that stops and starts the box's measuring of itself, a count of
//! the frames the box has been told of, and a list whose rows each say theirs.
//!
//! Each learns its frame from `on_layout`, so it says nothing of it until the host has laid it
//! out, and says a new one a frame after that changes. While the box does not measure itself, it
//! says the frame it was last told of.

use std::ops::Range;

use gpui::native::{MeasuredElement, SafeAreaElement};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Application, Bounds, Div, Pixels, Result, Stateful, Window, WindowHandle,
	WindowOptions, div, px, rgb, uniform_list, white,
};

/// How many rows the list has.
const ROWS: usize = 3;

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
			.child(uniform_list("rows", ROWS, rows).flex_grow())
	}
}

impl Measure {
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

/// Opens the app's window, with a narrow sidebar and nothing laid out yet.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Measure>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Measure {
			wide: false,
			measuring: true,
			frame: None,
			told: 0,
			rows: [None; ROWS],
		})
	})
}
