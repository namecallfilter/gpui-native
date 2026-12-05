//! A sheet at the bottom of the screen that a finger drags up to open and down to close, over a
//! scrim that darkens as it opens, and rows in a list that scrolls, each of which a finger swipes
//! sideways to dismiss. The host moves each with the finger, whether or not the app thread is free,
//! and the app hears where each drag ended.
//!
//! The sheet opens upward, so its drag's travel is negative: moving up raises its value. It settles
//! open or closed, or after a fling, on the side the fling moves it toward. In it, the note swipes
//! sideways and springs back, and the level slider in the note has no snap points, so it stays
//! where the finger leaves it. A finger on the slider moves it and not the note, as the innermost
//! drag along an axis takes the touch, and one that moves up or down on either moves the sheet.
//!
//! A row that settles off to either side is dismissed, and a tap on a row clicks it, where a swipe
//! does not. The volume slider puts the volume where the finger is along it, as a tap does too,
//! and settles it on the nearest tenth, and the app is told the volume as the finger moves it.
//!
//! Lines say how many times the app has rendered, how the last drag ended, and which row was last
//! clicked. "Open" and "Close" set the sheet's value, which stops a drag of it, "Reset" closes the
//! sheet, puts the sliders back and brings back every row, scrolled to the first, and "Block"
//! blocks the app thread for three seconds.

use std::thread;
use std::time::Duration;

use gpui::native::{Bound, Drag, DragEnded, DrivenElement, DrivenValue, SafeAreaElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Axis, Div, Entity, Result, ScrollHandle, Stateful, Window, WindowHandle,
	WindowOptions, black, div, point, px, relative, rgb, transparent_black, white,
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

/// How tall the sheet is, in dp.
const SHEET: f32 = 320.;

/// How much of the sheet shows while it is closed, in dp.
const PEEK: f32 = 64.;

/// How many rows the list starts with.
const ROWS: usize = 20;

/// The snap points of a row's drag that dismiss it.
const SWIPED_LEFT: usize = 0;
const SWIPED_RIGHT: usize = 2;

/// The app's one screen.
#[derive(Debug)]
pub struct Screen {
	/// How far the sheet is open, from 0 for closed to 1 for open.
	sheet: Entity<DrivenValue>,
	/// How far the note is swiped, from -1 for out to the left to 1 for out to the right.
	note: Entity<DrivenValue>,
	/// Where the level slider is, from 0 to 1.
	level: Entity<DrivenValue>,
	/// Where the volume slider is, from 0 to 1.
	volume: Entity<DrivenValue>,
	rows: Vec<Row>,
	scroll: ScrollHandle,
	renders: u32,
	/// How many drags have ended, and what the last one moved and how it ended.
	ends: u32,
	ended: Option<(String, DragEnded)>,
	/// The number of the row last clicked.
	clicked: Option<usize>,
}

#[derive(Debug)]
struct Row {
	number: usize,
	/// How far the row is swiped, from -1 for out to the left to 1 for out to the right.
	swiped: Entity<DrivenValue>,
}

impl Screen {
	fn new(cx: &mut Context<Self>) -> Self {
		let sheet = cx.new(|cx| DrivenValue::free(0., cx));
		let note = cx.new(|cx| DrivenValue::free(0., cx));
		let level = cx.new(|cx| DrivenValue::free(0., cx));
		let volume = cx.new(|cx| DrivenValue::free(0., cx));
		for (value, what) in [
			(&sheet, "Sheet"),
			(&note, "Note"),
			(&level, "Level"),
			(&volume, "Volume"),
		] {
			cx.subscribe(value, move |screen: &mut Self, _, ended, cx| {
				screen.ended(what.to_owned(), *ended, cx);
			})
			.detach();
		}
		let rows = Self::new_rows(cx);
		Self {
			sheet,
			note,
			level,
			volume,
			rows,
			scroll: ScrollHandle::new(),
			renders: 0,
			ends: 0,
			ended: None,
			clicked: None,
		}
	}

	/// Every row in place, each with a value of its own.
	fn new_rows(cx: &mut Context<Self>) -> Vec<Row> {
		(1..=ROWS)
			.map(|number| {
				let swiped = cx.new(|cx| DrivenValue::free(0., cx));
				cx.subscribe(&swiped, move |screen: &mut Self, _, ended, cx| {
					if let DragEnded::Settled {
						snap: Some(SWIPED_LEFT | SWIPED_RIGHT),
						..
					} = ended
					{
						screen.rows.retain(|row| row.number != number);
					}
					screen.ended(format!("Row {number}"), *ended, cx);
				})
				.detach();
				Row { number, swiped }
			})
			.collect()
	}

	/// Closes the sheet, puts the note and the sliders back, and brings back every row, scrolled to
	/// the first.
	fn reset(&mut self, cx: &mut Context<Self>) {
		for value in [&self.sheet, &self.note, &self.level, &self.volume] {
			value.update(cx, |value, cx| value.set(0., cx));
		}
		self.rows = Self::new_rows(cx);
		self.scroll.set_offset(point(px(0.), px(0.)));
		self.clicked = None;
		cx.notify();
	}

	fn ended(&mut self, what: String, ended: DragEnded, cx: &mut Context<Self>) {
		self.ends += 1;
		self.ended = Some((what, ended));
		cx.notify();
	}

	fn open_sheet(&mut self, number: f32, cx: &mut Context<Self>) {
		self.sheet.update(cx, |sheet, cx| sheet.set(number, cx));
	}

	fn ended_line(&self) -> String {
		let ends = self.ends;
		match &self.ended {
			None => format!("Ended {ends}: nothing"),
			Some((
				what,
				DragEnded::Settled {
					snap: Some(snap),
					number,
				},
			)) => {
				format!("Ended {ends}: {what} settled on {snap} at {number:.2}")
			}
			Some((what, DragEnded::Settled { snap: None, number })) => {
				format!("Ended {ends}: {what} settled at {number:.2}")
			}
			Some((what, DragEnded::Cancelled(number))) => {
				format!("Ended {ends}: {what} cancelled at {number:.2}")
			}
		}
	}

	fn rows(&self, cx: &mut Context<Self>) -> Stateful<Div> {
		let rows = self.rows.iter().map(|row| {
			let number = row.number;
			div()
				.id(("row", number))
				.h(px(64.))
				.px(px(16.))
				.flex()
				.items_center()
				.bg(rgb(GRAY))
				.border_b_1()
				.border_color(white())
				.child(format!("Row {number}"))
				.bind(
					&row.swiped,
					Bound::translate_x([(-1., relative(-1.)), (1., relative(1.))]),
				)
				.drag(
					Drag::new(Axis::Horizontal, &row.swiped)
						.bounds(-1.0..=1.)
						.travel(relative(2.))
						.snap_points([-1., 0., 1.]),
				)
				.on_click(cx.listener(move |screen: &mut Self, _, _, cx| {
					screen.clicked = Some(number);
					cx.notify();
				}))
		});
		div()
			.id("rows")
			.size_full()
			.overflow_y_scroll()
			.track_scroll(&self.scroll)
			.children(rows)
	}

	/// A line that says the volume, which reading it here has the app told of as it changes, and the
	/// volume slider.
	fn volume(&self, cx: &App) -> Div {
		let track = div()
			.h(px(32.))
			.bg(rgb(GRAY))
			.overflow_hidden()
			.drag(
				Drag::position(Axis::Horizontal, &self.volume)
					.snap_points((0..=10_u8).map(|tenth| f32::from(tenth) / 10.)),
			)
			.child(
				div()
					.size_full()
					.bg(rgb(RED))
					.text_color(transparent_black())
					.child("Volume")
					.bind(
						&self.volume,
						Bound::translate_x([(0., relative(-1.)), (1., relative(0.))]),
					),
			);
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.child(format!("Volume: {:.2}", self.volume.read(cx).number()))
			.child(track)
	}

	fn sheet(&self) -> Div {
		let level = div()
			.w(px(200.))
			.h(px(32.))
			.bg(rgb(GRAY))
			.drag(Drag::new(Axis::Horizontal, &self.level))
			.child(
				div()
					.size_full()
					.bg(rgb(RED))
					.text_color(transparent_black())
					.child("Level")
					.bind(
						&self.level,
						Bound::translate_x([(0., relative(-1.)), (1., relative(0.))]),
					),
			);
		let note = div()
			.m(px(16.))
			.p(px(16.))
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.bg(white())
			.child("Note")
			.child(level)
			.bind(
				&self.note,
				Bound::translate_x([(-1., relative(-1.)), (1., relative(1.))]),
			)
			.drag(
				Drag::new(Axis::Horizontal, &self.note)
					.bounds(-1.0..=1.)
					.travel(relative(2.))
					.snap_points([0.]),
			);
		let closed = SHEET - PEEK;
		div()
			.absolute()
			.bottom_0()
			.left_0()
			.w_full()
			.h(px(SHEET))
			.bg(rgb(BLUE))
			.child(
				div()
					.h(px(PEEK))
					.flex()
					.items_center()
					.justify_center()
					.text_color(white())
					.child("Sheet"),
			)
			.child(note)
			.bind(
				&self.sheet,
				Bound::translate_y([(0., px(closed)), (1., px(0.))]),
			)
			.drag(
				Drag::new(Axis::Vertical, &self.sheet)
					.travel(px(-closed))
					.snap_points([0., 1.]),
			)
	}
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		let scrim = div()
			.id("scrim")
			.absolute()
			.top_0()
			.left_0()
			.size_full()
			.bg(black())
			.bind(&self.sheet, Bound::opacity([(0., 0.), (1., 0.4)]))
			.bind(&self.sheet, Bound::hidden_at(0.))
			.on_click(cx.listener(|screen: &mut Self, _, _, cx| screen.open_sheet(0., cx)));
		let clicked = match self.clicked {
			None => "Clicked: nothing".to_owned(),
			Some(number) => format!("Clicked: Row {number}"),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.bg(white())
			.child(
				div()
					.flex()
					.flex_col()
					.gap_y(px(8.))
					.px(px(16.))
					.child(format!("Renders: {}", self.renders))
					.child(self.ended_line())
					.child(clicked)
					.child(
						div()
							.flex()
							.gap_x(px(16.))
							.child(
								button("Block")
									.on_click(|_, _, _| thread::sleep(Duration::from_secs(3))),
							)
							.child(button("Open").on_click(cx.listener(
								|screen: &mut Self, _, _, cx| {
									screen.open_sheet(1., cx);
								},
							)))
							.child(button("Close").on_click(cx.listener(
								|screen: &mut Self, _, _, cx| {
									screen.open_sheet(0., cx);
								},
							)))
							.child(button("Reset").on_click(
								cx.listener(|screen: &mut Self, _, _, cx| screen.reset(cx)),
							)),
					)
					.child(self.volume(cx)),
			)
			.child(
				div()
					.relative()
					.flex_1()
					.min_h(px(0.))
					.child(self.rows(cx))
					.child(scrim)
					.child(self.sheet()),
			)
	}
}

fn button(label: &'static str) -> Stateful<Div> {
	div().id(label).p(px(12.)).bg(rgb(GRAY)).child(label)
}

/// Opens the app's window, with the sheet closed and every row in place.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Screen>> {
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(Screen::new))
}
