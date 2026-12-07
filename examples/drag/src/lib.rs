//! A sheet at the bottom of the screen that a finger drags up to open and down to close, over a
//! scrim that darkens as it opens, each keeping the pointer from what is under it, and rows in a
//! list that scrolls, each of which a finger swipes sideways to dismiss. The host moves each with
//! the finger, whether or not the app thread is free, and the app hears where each drag ended.
//!
//! The sheet opens upward, so its drag's travel is negative: moving up raises its value. It settles
//! open or closed as Compose's sheet does: on the nearer side if the finger rests before it lifts,
//! on the side the finger moves it toward if the finger flings it at 125 dp a second or more or has
//! moved it 56 dp from the side it left, and back on that side otherwise. In it, the note swipes
//! sideways and springs back, and the level slider in the note has no snap points, so it stays
//! where the finger leaves it. A finger on the slider moves it and not the note, as the innermost
//! drag along an axis takes the touch, and one that moves up or down on either moves the sheet.
//!
//! The sheet's list of items scrolls once the sheet is open: a finger on the list opens the sheet
//! before it scrolls the list, and scrolls the list back to its top before it closes the sheet.
//! A mouse wheel over the list does too, except while a finger that may drag the sheet is down.
//! Each item swipes sideways and springs back. In the same way, the rows have a header above them
//! that a pull down at their top shows, and a push up hides before the rows scroll. The header
//! settles shown or hidden, and the app counts each time it settles shown as a refresh. Both drags
//! are declared on an element around the content that scrolls, as one that scrolls cannot have
//! it.
//!
//! A row that settles off to either side is dismissed, and a tap on a row clicks it, where a swipe
//! does not. The volume slider puts the volume where the finger is along it, as a tap does too,
//! and settles it on the nearest tenth, and the app is told the volume as the finger moves it. The
//! brightness slider moves in steps: the brightness is on the quarter nearest to the finger, as
//! the finger moves and where a tap lands. The zoom slider beside them stands on end: it puts the
//! zoom where the finger is along it and settles it, as the volume slider does the volume. A
//! slider's fill dims while a finger is on it, from when the finger comes down until the drag it
//! starts ends. "Undim" has the sliders no longer dim their fills, and "Dim" has them dim again,
//! even while a finger drags one.
//!
//! Lines say how many times the app has been reset, how the last drag ended, which row was last
//! clicked, and how many refreshes there have been. "Open" and "Close" set the sheet's value,
//! which stops a drag of it, "Reset" closes, unpins and unlocks the sheet, hides the header, puts
//! the sliders back and brings back every row and item, scrolled to the first, "Few" leaves three
//! rows and one item, which fit, and "Block" blocks the app thread for three seconds. "Shrink", at
//! the end of the line above the rows, draws the screen at half its size, about its middle, until
//! "Reset".
//!
//! Beside the line of resets, "Pin" has the sheet's list no longer move the sheet: a finger on the
//! list drags the sheet, and a mouse wheel over it scrolls the list alone. "Lock" takes the sheet's
//! drag away, which settles the sheet where a finger or its list holds it, as a lift at rest
//! would. "Unpin" and "Unlock" put each back.
//!
//! "Glide" moves the level slider to its end over four seconds at an even speed, and a line reads
//! the level and counts the times the app was told the level again at the number it had, which
//! "Reset" puts back to none.
//!
//! Beside the row last clicked, a line names the row the app last heard a finger lift from, which
//! it does not hear once a drag takes the touch, and "Reset" puts back to none.

use std::thread;
use std::time::Duration;

use gpui::native::{
	Bound, CubicBezier, Drag, DragBound, DragEnded, DrivenElement, DrivenValue, SafeAreaElement,
	StyledExt, Timing,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Axis, Div, Entity, ListAlignment, ListState, MouseButton, Result,
	ScrollHandle, Stateful, Window, WindowHandle, WindowOptions, black, div, list, point, px,
	relative, rgb, transparent_black, white,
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

/// How fast a finger flings the sheet, in dp a second, and how far it moves the sheet from the side
/// it left to settle it on the other, in dp, as Compose's sheet has them.
const SHEET_VELOCITY_THRESHOLD: f32 = 125.;
const SHEET_POSITIONAL_THRESHOLD: f32 = 56.;

/// How many rows the list starts with.
const ROWS: usize = 20;

/// How many items the sheet's list has, and how tall it is and each item in it, in dp.
const ITEMS: usize = 100;
const ITEMS_HEIGHT: f32 = 120.;
const ITEM: f32 = 48.;

/// How tall the header above the rows is, in dp, which is as far as a pull moves it.
const HEADER: f32 = 96.;

/// The snap points of a row's drag that dismiss it.
const SWIPED_LEFT: usize = 0;
const SWIPED_RIGHT: usize = 2;

/// How opaque a slider's fill is while a finger is on it.
const PRESSED_OPACITY: f32 = 0.6;

/// How long "Glide" takes to move the level slider to its end.
const GLIDE: Duration = Duration::from_secs(4);

/// How many times its size "Shrink" draws the screen.
const SHRUNK: f32 = 0.5;

/// The app's one screen.
#[derive(Debug)]
#[expect(
	clippy::struct_excessive_bools,
	reason = "dims, shrunk, pinned and locked are each set by buttons of their own, in any combination"
)]
pub struct Screen {
	/// How far the sheet is open, from 0 for closed to 1 for open.
	sheet: Entity<DrivenValue>,
	/// How far the note is swiped, from -1 for out to the left to 1 for out to the right.
	note: Entity<DrivenValue>,
	/// Where the level slider is, from 0 to 1.
	level: Entity<DrivenValue>,
	/// The level the app last had, and how many times it was told the level again at that number.
	level_heard: Option<f32>,
	level_repeats: u32,
	/// Where the volume slider is, from 0 to 1.
	volume: Entity<DrivenValue>,
	/// Where the brightness slider is, from 0 to 1 in quarters.
	brightness: Entity<DrivenValue>,
	/// Where the zoom slider is, from 0 at its top to 1 at its bottom.
	zoom: Entity<DrivenValue>,
	/// Whether a finger is on the volume slider, which dims its fill.
	volume_pressed: Entity<DrivenValue>,
	/// Whether a finger is on the brightness slider, which dims its fill.
	brightness_pressed: Entity<DrivenValue>,
	/// Whether a finger is on the zoom slider, which dims its fill.
	zoom_pressed: Entity<DrivenValue>,
	/// Whether a finger on a slider dims its fill.
	dims: bool,
	/// Whether the screen is drawn at [`SHRUNK`] times its size.
	shrunk: bool,
	/// Whether the sheet's list no longer moves the sheet.
	pinned: bool,
	/// Whether the sheet has no drag.
	locked: bool,
	rows: Vec<Row>,
	scroll: ScrollHandle,
	/// How far the header above the rows is shown, from 0 for hidden to 1 for shown.
	header: Entity<DrivenValue>,
	refreshes: u32,
	/// How far each item of the sheet's list is swiped, from -1 for out to the left to 1 for out
	/// to the right.
	items: Vec<Entity<DrivenValue>>,
	/// The sheet's list, which shows the first of the items.
	item_list: ListState,
	resets: u32,
	/// How many drags have ended, and what the last one moved and how it ended.
	ends: u32,
	ended: Option<(String, DragEnded)>,
	/// The number of the row last clicked.
	clicked: Option<usize>,
	/// The number of the row the app last heard a finger lift from.
	lifted: Option<usize>,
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
		let brightness = cx.new(|cx| DrivenValue::free(0., cx));
		let zoom = cx.new(|cx| DrivenValue::free(0., cx));
		for (value, what) in [
			(&sheet, "Sheet"),
			(&note, "Note"),
			(&level, "Level"),
			(&volume, "Volume"),
			(&brightness, "Brightness"),
			(&zoom, "Zoom"),
		] {
			cx.subscribe(value, move |screen: &mut Self, _, ended, cx| {
				screen.ended(what.to_owned(), *ended, cx);
			})
			.detach();
		}
		cx.observe(&level, |screen: &mut Self, level, cx| {
			let number = level.read(cx).number();
			if screen.level_heard == Some(number) {
				screen.level_repeats += 1;
			}
			screen.level_heard = Some(number);
		})
		.detach();
		let rows = Self::new_rows(cx);
		let header = cx.new(|cx| DrivenValue::free(0., cx));
		cx.subscribe(&header, |screen: &mut Self, _, ended, cx| {
			if let DragEnded::Settled { snap: Some(1), .. } = ended {
				screen.refreshes += 1;
			}
			screen.ended("Header".to_owned(), *ended, cx);
		})
		.detach();
		let items = (1..=ITEMS)
			.map(|number| {
				let swiped = cx.new(|cx| DrivenValue::free(0., cx));
				cx.subscribe(&swiped, move |screen: &mut Self, _, ended, cx| {
					screen.ended(format!("Item {number}"), *ended, cx);
				})
				.detach();
				swiped
			})
			.collect();
		Self {
			sheet,
			note,
			level,
			level_heard: None,
			level_repeats: 0,
			volume,
			brightness,
			zoom,
			volume_pressed: Self::new_pressed(cx),
			brightness_pressed: Self::new_pressed(cx),
			zoom_pressed: Self::new_pressed(cx),
			dims: true,
			shrunk: false,
			pinned: false,
			locked: false,
			rows,
			scroll: ScrollHandle::new(),
			header,
			refreshes: 0,
			items,
			item_list: ListState::new(ITEMS, ListAlignment::Top, px(0.)),
			resets: 0,
			ends: 0,
			ended: None,
			clicked: None,
			lifted: None,
		}
	}

	/// A value that a finger on a slider presses, which jumps to 1 and back.
	fn new_pressed(cx: &mut Context<Self>) -> Entity<DrivenValue> {
		let jump = Timing::tween(Duration::ZERO, CubicBezier::LINEAR);
		cx.new(|cx| DrivenValue::pressed(jump, jump, cx))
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

	/// Closes, unpins and unlocks the sheet, hides the header, puts the note and the sliders back,
	/// and brings back every row and item, scrolled to the first.
	fn reset(&mut self, cx: &mut Context<Self>) {
		for value in [
			&self.sheet,
			&self.note,
			&self.level,
			&self.volume,
			&self.brightness,
			&self.zoom,
			&self.header,
		] {
			value.update(cx, |value, cx| value.set(0., cx));
		}
		self.rows = Self::new_rows(cx);
		self.item_list.reset(ITEMS);
		self.scroll.set_offset(point(px(0.), px(0.)));
		self.clicked = None;
		self.lifted = None;
		self.level_heard = None;
		self.level_repeats = 0;
		self.shrunk = false;
		self.pinned = false;
		self.locked = false;
		self.resets += 1;
		cx.notify();
	}

	fn glide(&self, cx: &mut Context<Self>) {
		let timing = Timing::tween(GLIDE, CubicBezier::LINEAR);
		self.level
			.update(cx, |level, cx| level.animate_to(1., timing, cx))
			.detach();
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

	/// Leaves three rows and one item, which fit in the rows and in the sheet's list.
	fn few(&mut self, cx: &mut Context<Self>) {
		self.rows.truncate(3);
		self.item_list.reset(1);
		cx.notify();
	}

	/// The rows, under the header that a pull down at their top shows.
	fn rows(&self, cx: &mut Context<Self>) -> Div {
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
				.on_mouse_up(
					MouseButton::Left,
					cx.listener(move |screen: &mut Self, _, _, cx| {
						screen.lifted = Some(number);
						cx.notify();
					}),
				)
		});
		let scroll = div()
			.id("rows")
			.size_full()
			.overflow_y_scroll()
			.track_scroll(&self.scroll)
			.child(
				div()
					.h(px(48.))
					.px(px(16.))
					.flex()
					.items_center()
					.justify_between()
					.child("Pull down to refresh")
					.child(button("Shrink").on_click(cx.listener(
						|screen: &mut Self, _, _, cx| {
							screen.shrunk = true;
							cx.notify();
						},
					))),
			)
			.children(rows)
			.bind(
				&self.header,
				Bound::translate_y([(0., px(0.)), (1., px(HEADER))]),
			);
		let header = div()
			.absolute()
			.top_0()
			.left_0()
			.w_full()
			.h(px(HEADER))
			.flex()
			.items_center()
			.justify_center()
			.child("Header");
		div()
			.relative()
			.size_full()
			.child(header)
			.child(scroll)
			.drag(
				Drag::new(Axis::Vertical, &self.header)
					.travel(px(HEADER))
					.snap_points([0., 1.])
					.scrolls_content_at(DragBound::Start),
			)
	}

	/// The item at `index` in the sheet's list.
	fn item(&self, index: usize) -> Stateful<Div> {
		let swiped = &self.items[index];
		div()
			.id(("item", index))
			.w_full()
			.h(px(ITEM))
			.px(px(16.))
			.flex()
			.items_center()
			.bg(white())
			.border_b_1()
			.border_color(rgb(GRAY))
			.child(format!("Item {}", index + 1))
			.bind(
				swiped,
				Bound::translate_x([(-1., relative(-1.)), (1., relative(1.))]),
			)
			.drag(
				Drag::new(Axis::Horizontal, swiped)
					.bounds(-1.0..=1.)
					.travel(relative(2.))
					.snap_points([0.]),
			)
	}

	/// A line that says `label`'s number, which reading it here has the app told of as it changes,
	/// and its slider along `axis`, which `drag` moves, and whose fill dims while a finger presses
	/// it or the drag, as `pressed` says, if the sliders dim.
	fn slider(
		&self, label: &'static str, value: &Entity<DrivenValue>, pressed: &Entity<DrivenValue>,
		axis: Axis, drag: Drag, cx: &App,
	) -> Div {
		let (track, drag) = if self.dims {
			(div().presses(pressed), drag.presses(pressed))
		} else {
			(div(), drag)
		};
		let stops = [(0., relative(-1.)), (1., relative(0.))];
		let (track, filled) = match axis {
			Axis::Horizontal => (track.h(px(32.)), Bound::translate_x(stops)),
			Axis::Vertical => (track.w(px(32.)).h(px(80.)), Bound::translate_y(stops)),
		};
		let track = track.bg(rgb(GRAY)).overflow_hidden().drag(drag).child(
			div()
				.size_full()
				.bg(rgb(RED))
				.text_color(transparent_black())
				.child(label)
				.bind(value, filled)
				.bind(pressed, Bound::opacity([(0., 1.), (1., PRESSED_OPACITY)])),
		);
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.child(format!("{label}: {:.2}", value.read(cx).number()))
			.child(track)
	}

	/// "Dim" or "Undim", "Glide", and the line that reads the level.
	fn dim_and_glide(&self, cx: &mut Context<Self>) -> Div {
		let level = format!(
			"Level: {:.2}, told again {}",
			self.level.read(cx).number(),
			self.level_repeats
		);
		div()
			.flex()
			.items_center()
			.gap_x(px(16.))
			.child(
				button(if self.dims { "Undim" } else { "Dim" }).on_click(cx.listener(
					|screen: &mut Self, _, _, cx| {
						screen.dims = !screen.dims;
						cx.notify();
					},
				)),
			)
			.child(
				button("Glide")
					.on_click(cx.listener(|screen: &mut Self, _, _, cx| screen.glide(cx))),
			)
			.child(level)
	}

	/// The line that counts resets, "Pin" or "Unpin", and "Lock" or "Unlock".
	fn resets_pin_and_lock(&self, cx: &mut Context<Self>) -> Div {
		div()
			.flex()
			.gap_x(px(16.))
			.child(format!("Resets: {}", self.resets))
			.child(
				button(if self.pinned { "Unpin" } else { "Pin" })
					.py(px(0.))
					.on_click(cx.listener(|screen: &mut Self, _, _, cx| {
						screen.pinned = !screen.pinned;
						cx.notify();
					})),
			)
			.child(
				button(if self.locked { "Unlock" } else { "Lock" })
					.py(px(0.))
					.on_click(cx.listener(|screen: &mut Self, _, _, cx| {
						screen.locked = !screen.locked;
						cx.notify();
					})),
			)
	}

	/// The zoom slider, and beside it the volume and brightness sliders.
	fn sliders(&self, cx: &App) -> Div {
		div()
			.flex()
			.gap_x(px(16.))
			.child(
				self.slider(
					"Zoom",
					&self.zoom,
					&self.zoom_pressed,
					Axis::Vertical,
					Drag::position(Axis::Vertical, &self.zoom)
						.snap_points((0..=10_u8).map(|tenth| f32::from(tenth) / 10.)),
					cx,
				),
			)
			.child(
				div()
					.flex_1()
					.flex()
					.flex_col()
					.gap_y(px(8.))
					.child(
						self.slider(
							"Volume",
							&self.volume,
							&self.volume_pressed,
							Axis::Horizontal,
							Drag::position(Axis::Horizontal, &self.volume)
								.snap_points((0..=10_u8).map(|tenth| f32::from(tenth) / 10.)),
							cx,
						),
					)
					.child(self.slider(
						"Brightness",
						&self.brightness,
						&self.brightness_pressed,
						Axis::Horizontal,
						Drag::steps(
							Axis::Horizontal,
							&self.brightness,
							(0..=4_u8).map(|quarter| f32::from(quarter) / 4.),
						),
						cx,
					)),
			)
	}

	fn sheet(&self, cx: &mut Context<Self>) -> Div {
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
		let item =
			cx.processor(|screen: &mut Self, index, _, _| screen.item(index).into_any_element());
		let closed = SHEET - PEEK;
		let drag = Drag::new(Axis::Vertical, &self.sheet)
			.travel(px(-closed))
			.snap_points([0., 1.])
			.velocity_threshold(SHEET_VELOCITY_THRESHOLD)
			.positional_threshold(px(SHEET_POSITIONAL_THRESHOLD));
		let drag = if self.pinned {
			drag
		} else {
			drag.scrolls_content_at(DragBound::End)
		};
		div()
			.absolute()
			.bottom_0()
			.left_0()
			.w_full()
			.h(px(SHEET))
			.flex()
			.flex_col()
			.bg(rgb(BLUE))
			.occlude()
			.child(
				div()
					.h(px(PEEK))
					.flex()
					.items_center()
					.justify_center()
					.text_color(white())
					.child("Sheet"),
			)
			.child(list(self.item_list.clone(), item).h(px(ITEMS_HEIGHT)))
			.child(note)
			.bind(
				&self.sheet,
				Bound::translate_y([(0., px(closed)), (1., px(0.))]),
			)
			.when(!self.locked, |sheet| sheet.drag(drag))
	}
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let scrim = div()
			.id("scrim")
			.absolute()
			.top_0()
			.left_0()
			.size_full()
			.bg(black())
			.bind(&self.sheet, Bound::opacity([(0., 0.), (1., 0.4)]))
			.bind(&self.sheet, Bound::hidden_at(0.))
			.occlude()
			.on_click(cx.listener(|screen: &mut Self, _, _, cx| screen.open_sheet(0., cx)));
		let clicked = match self.clicked {
			None => "Clicked: nothing".to_owned(),
			Some(number) => format!("Clicked: Row {number}"),
		};
		let lifted = match self.lifted {
			None => "Lifted: nothing".to_owned(),
			Some(number) => format!("Lifted: Row {number}"),
		};
		let refreshes = format!("Refreshes: {}", self.refreshes);
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.bg(white())
			.scale(if self.shrunk { SHRUNK } else { 1. })
			.child(
				div()
					.flex()
					.flex_col()
					.gap_y(px(8.))
					.px(px(16.))
					.child(self.resets_pin_and_lock(cx))
					.child(self.ended_line())
					.child(div().flex().gap_x(px(16.)).child(clicked).child(lifted))
					.child(refreshes)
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
							))
							.child(button("Few").on_click(
								cx.listener(|screen: &mut Self, _, _, cx| screen.few(cx)),
							)),
					)
					.child(self.dim_and_glide(cx))
					.child(self.sliders(cx)),
			)
			.child(
				div()
					.relative()
					.flex_1()
					.min_h(px(0.))
					.child(self.rows(cx))
					.child(scrim)
					.child(self.sheet(cx)),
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
