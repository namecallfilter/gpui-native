//! Cards in a page that scrolls, under a line that names each gesture made on them, in order.
//! "Photo" is opened by a click, liked by a double tap and held by a long press. The line says
//! where the finger was, in dp, for the last two, and what made a long press. "Share", a button in
//! it, shares it with a click, which opens it too, and a long press on the button holds the photo.
//! "Note" is opened by a click and takes neither of the others.
//!
//! Under them, a finger drags "Puck" both ways at once in its field, and the page does not scroll
//! with it. The puck then goes on to the side of the field that the finger flings it to or left it
//! nearer to, and stays as far down as the finger left it. A tap on the field puts the puck's corner
//! there. "Center" puts the puck halfway across, even while a finger drags it, which then moves it
//! only up and down.
//!
//! Two fingers scale and turn "Dial" about its middle, and scroll the page if they move side by side.
//! "Map" is also moved by them, so that what is under each stays there, and by one finger. "Fit" puts
//! the map back to its own size, even while fingers pinch it, and "Lock" keeps fingers from pinching it
//! until it is clicked again.
//!
//! Under them, a finger drags "Strip" sideways in its track, and the strip then coasts on with the
//! speed the finger left it at, slowing until it comes to rest or to an end of its track.
//!
//! A click on the line clears it, unlocks the map and puts everything back where it was.

use gpui::native::{
	AccessibleElement, Bound, DoubleTapEvent, Drag, DragEnded, DrivenElement, DrivenValue,
	GestureElement, LongPressEvent, Pinch, SafeAreaElement,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Axis, Div, Entity, Pixels, Point, Result, SharedString, Stateful, Window,
	WindowHandle, WindowOptions, div, px, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// How far the puck moves across its field, in dp.
const ACROSS: f32 = 240.;

/// How far the puck moves down its field, in dp.
const DOWN: f32 = 104.;

/// The side of the puck, in dp.
const PUCK: f32 = 56.;

/// The least and the most that fingers scale the dial and the map to.
const SCALES: (f32, f32) = (0.5, 4.);

/// How far either way the dial and the map turn, in degrees.
const TURNS: f32 = 3600.;

/// How far each way the map moves, in dp.
const MOVES: f32 = 2000.;

/// How wide the strip's track is, in dp, and how far left the strip, which is wider, moves in it.
const TRACK: f32 = 320.;
const STRIP: f32 = 400.;

/// How many tiles the strip has, side by side.
const TILES: usize = 9;

/// The app's one screen.
#[derive(Debug)]
pub struct Gestures {
	/// What each gesture did, the first first.
	made: Vec<SharedString>,
	/// How far across its field the puck is, in dp.
	x: Entity<DrivenValue>,
	/// How far down its field the puck is, in dp.
	y: Entity<DrivenValue>,
	dial: Turned,
	map: Turned,
	/// How far across the map is moved, in dp.
	map_x: Entity<DrivenValue>,
	/// How far down the map is moved, in dp.
	map_y: Entity<DrivenValue>,
	/// Whether fingers do not pinch the map.
	locked: bool,
	/// How far left the strip is moved in its track, in dp.
	strip: Entity<DrivenValue>,
}

/// How an element that fingers pinch is drawn.
#[derive(Debug)]
struct Turned {
	/// How many times its size it is.
	scale: Entity<DrivenValue>,
	/// How far it is turned, in degrees clockwise.
	rotation: Entity<DrivenValue>,
}

impl Turned {
	fn new(scaled: &'static str, turned: &'static str, cx: &mut Context<Gestures>) -> Self {
		Self {
			scale: Gestures::value(1., scaled, cx),
			rotation: Gestures::value(0., turned, cx),
		}
	}

	/// The pinch that scales and turns the element.
	fn pinch(&self) -> Pinch {
		Pinch::new()
			.scale(&self.scale, SCALES.0..=SCALES.1)
			.rotate(&self.rotation)
	}

	/// A square that shows `name`, scaled and turned as this says.
	fn square(&self, name: &'static str) -> Div {
		let (least, most) = SCALES;
		div()
			.flex_none()
			.size(px(160.))
			.p_4()
			.bg(rgb(0xbf_d8f2))
			.accessibility(|a| a.label(name))
			.bind(&self.scale, Bound::scale_x([(least, least), (most, most)]))
			.bind(&self.scale, Bound::scale_y([(least, least), (most, most)]))
			.bind(
				&self.rotation,
				Bound::rotate([(-TURNS, -TURNS), (TURNS, TURNS)]),
			)
			.child(name)
	}
}

impl Gestures {
	fn new(cx: &mut Context<Self>) -> Self {
		Self {
			made: Vec::new(),
			x: Self::value(0., "Puck across", cx),
			y: Self::value(0., "Puck down", cx),
			dial: Turned::new("Dial scaled", "Dial turned", cx),
			map: Turned::new("Map scaled", "Map turned", cx),
			map_x: Self::value(0., "Map across", cx),
			map_y: Self::value(0., "Map down", cx),
			locked: false,
			strip: Self::value(0., "Strip", cx),
		}
	}

	/// A value at `number` whose drags and pinches the line names as `what`.
	fn value(number: f32, what: &'static str, cx: &mut Context<Self>) -> Entity<DrivenValue> {
		let value = cx.new(|cx| DrivenValue::free(number, cx));
		cx.subscribe(&value, move |gestures, _, ended, cx| {
			let made = match ended {
				DragEnded::Settled { number, .. } => format!("{what} to {number:.0}"),
				DragEnded::Cancelled(_) => format!("{what} stopped"),
			};
			gestures.made.push(made.into());
			cx.notify();
		})
		.detach();
		value
	}

	fn map(&self) -> Div {
		let Self { map_x, map_y, .. } = self;
		let along = |axis, value| {
			Drag::new(axis, value)
				.bounds(-MOVES..=MOVES)
				.travel(px(2. * MOVES))
		};
		self.map
			.square("Map")
			.bind(
				map_x,
				Bound::translate_x([(-MOVES, px(-MOVES)), (MOVES, px(MOVES))]),
			)
			.bind(
				map_y,
				Bound::translate_y([(-MOVES, px(-MOVES)), (MOVES, px(MOVES))]),
			)
			.drag(along(Axis::Horizontal, map_x).across(along(Axis::Vertical, map_y)))
			.when(!self.locked, |map| {
				map.pinch(self.map.pinch().pan(map_x, map_y))
			})
	}

	/// The field that the puck moves in.
	fn field(&self) -> Div {
		let Self { x, y, .. } = self;
		let across = along(Drag::new(Axis::Horizontal, x), ACROSS).snap_points([0., ACROSS]);
		let down = along(Drag::new(Axis::Vertical, y), DOWN);
		let puck = div()
			.size(px(PUCK))
			.bg(rgb(0x58_65f2))
			.accessibility(|a| a.label("Puck"))
			.bind(x, Bound::translate_x([(0., px(0.)), (ACROSS, px(ACROSS))]))
			.bind(y, Bound::translate_y([(0., px(0.)), (DOWN, px(DOWN))]))
			.drag(across.across(down))
			.child("Puck");
		div()
			.flex_none()
			.w(px(ACROSS + PUCK))
			.h(px(DOWN + PUCK))
			.bg(rgb(0xe0_e0e0))
			.accessibility(|a| a.label("Field"))
			.drag(
				along(Drag::position(Axis::Horizontal, x), ACROSS)
					.across(along(Drag::position(Axis::Vertical, y), DOWN)),
			)
			.child(puck)
	}

	/// The track that the strip moves in, which a finger drags it along and it coasts on in.
	fn track(&self) -> Div {
		let tiles = (0..TILES).map(|tile| {
			let color = if tile % 2 == 0 { 0x58_65f2 } else { 0xbf_d8f2 };
			div().flex_1().h_full().bg(rgb(color))
		});
		let drag = Drag::new(Axis::Horizontal, &self.strip)
			.bounds(0.0..=STRIP)
			.travel(px(-STRIP))
			.coast(1.);
		div()
			.flex_none()
			.w(px(TRACK))
			.h(px(64.))
			.overflow_hidden()
			.bg(rgb(0xe0_e0e0))
			.accessibility(|a| a.label("Track"))
			.drag(drag)
			.child(
				div()
					.flex()
					.flex_none()
					.w(px(TRACK + STRIP))
					.h_full()
					.accessibility(|a| a.label("Strip"))
					.bind(
						&self.strip,
						Bound::translate_x([(0., px(0.)), (STRIP, px(-STRIP))]),
					)
					.children(tiles),
			)
	}

	/// A listener that shows that a gesture did `what`.
	fn show<E: 'static>(
		what: &'static str, cx: &Context<Self>,
	) -> impl Fn(&E, &mut Window, &mut App) + 'static {
		cx.listener(move |gestures, _: &E, _, cx| {
			gestures.made.push(what.into());
			cx.notify();
		})
	}

	fn photo(cx: &Context<Self>) -> Stateful<Div> {
		let like = cx.listener(|gestures: &mut Self, event: &DoubleTapEvent, _, cx| {
			let liked = format!("Photo liked{}", at(event.position));
			gestures.made.push(liked.into());
			cx.notify();
		});
		let hold = cx.listener(|gestures: &mut Self, event: &LongPressEvent, _, cx| {
			let at = event.position.map_or_default(at);
			let held = format!("Photo held by {:?}{at}", event.source);
			gestures.made.push(held.into());
			cx.notify();
		});
		card("Photo")
			.on_click(Self::show("Photo opened", cx))
			.on_double_tap(like)
			.on_long_press(hold)
			.child(
				div()
					.id("share")
					.on_click(Self::show("Photo shared", cx))
					.child("Share"),
			)
	}
}

/// What the line says of where a gesture was.
fn at(position: Point<Pixels>) -> String {
	format!(
		" at {:.0} {:.0}",
		f32::from(position.x),
		f32::from(position.y)
	)
}

/// `drag`, which moves the puck as far as the finger moves, up to `distance` dp.
fn along(drag: Drag, distance: f32) -> Drag {
	drag.bounds(0.0..=distance).travel(px(distance))
}

/// A card that shows `name`.
fn card(name: &'static str) -> Stateful<Div> {
	div()
		.id(name)
		.flex_none()
		.h(px(96.))
		.p_4()
		.bg(rgb(0xe0_e0e0))
		.accessibility(|a| a.label(name))
		.child(name)
}

impl Render for Gestures {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let made = if self.made.is_empty() {
			"No gesture yet".into()
		} else {
			self.made.join(", ")
		};
		let clear = cx.listener(|gestures: &mut Self, _, _, cx| {
			gestures.made.clear();
			gestures.locked = false;
			let Self {
				x,
				y,
				dial,
				map,
				map_x,
				map_y,
				strip,
				..
			} = &*gestures;
			for value in [x, y, &dial.rotation, &map.rotation, map_x, map_y, strip] {
				value.update(cx, |value, cx| value.set(0., cx));
			}
			for value in [&dial.scale, &map.scale] {
				value.update(cx, |value, cx| value.set(1., cx));
			}
			cx.notify();
		});
		let center = cx.listener(|gestures: &mut Self, _, _, cx| {
			gestures
				.x
				.update(cx, |value, cx| value.set(ACROSS / 2., cx));
		});
		let fit = cx.listener(|gestures: &mut Self, _, _, cx| {
			gestures.map.scale.update(cx, |value, cx| value.set(1., cx));
		});
		let lock = cx.listener(|gestures: &mut Self, _, _, cx| {
			gestures.locked = !gestures.locked;
			cx.notify();
		});
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.bg(white())
			.child(div().id("made").p_4().on_click(clear).child(made))
			.child(
				div()
					.id("page")
					.flex()
					.flex_col()
					.flex_1()
					.gap_4()
					.p_4()
					.overflow_y_scroll()
					.child(Self::photo(cx))
					.child(card("Note").on_click(Self::show("Note opened", cx)))
					.child(self.field())
					.child(
						div()
							.flex()
							.flex_none()
							.gap_4()
							.child(div().id("center").on_click(center).child("Center"))
							.child(div().id("fit").on_click(fit).child("Fit"))
							.child(div().id("lock").on_click(lock).child("Lock")),
					)
					.child(
						div()
							.flex()
							.flex_none()
							.gap_4()
							.child(self.dial.square("Dial").pinch(self.dial.pinch()))
							.child(self.map()),
					)
					.child(self.track())
					.child(div().flex_none().h(px(800.))),
			)
	}
}

/// Opens the app's window, with no gesture made.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Gestures>> {
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(Gestures::new))
}
