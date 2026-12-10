//! Cards in a page that scrolls, under a line that names each gesture made on them, in order.
//! "Photo" is opened by a click, liked by a double tap and held by a long press. The line says
//! where the finger was, in dp, for the last two, and what made a long press. "Note" is opened by a
//! click and takes neither of the others.
//!
//! Under them, a finger drags "Puck" both ways at once in its field, and the page does not scroll
//! with it. The puck then goes on to the side of the field that the finger flings it to or left it
//! nearer to, and stays as far down as the finger left it. A tap on the field puts the puck's corner
//! there. "Center" puts the puck halfway across, even while a finger drags it, which then moves it
//! only up and down. A click on the line clears it and puts the puck back at its field's corner.

use gpui::native::{
	AccessibleElement, Bound, DoubleTapEvent, Drag, DragEnded, DrivenElement, DrivenValue,
	GestureElement, LongPressEvent, SafeAreaElement,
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

/// The app's one screen.
#[derive(Debug)]
pub struct Gestures {
	/// What each gesture did, the first first.
	made: Vec<SharedString>,
	/// How far across its field the puck is, in dp.
	x: Entity<DrivenValue>,
	/// How far down its field the puck is, in dp.
	y: Entity<DrivenValue>,
}

impl Gestures {
	fn new(cx: &mut Context<Self>) -> Self {
		let [x, y] = ["across", "down"].map(|way| {
			let value = cx.new(|cx| DrivenValue::free(0., cx));
			cx.subscribe(&value, move |gestures: &mut Self, _, ended, cx| {
				let made = match ended {
					DragEnded::Settled { number, .. } => format!("Puck {way} to {number:.0}"),
					DragEnded::Cancelled(_) => format!("Puck stopped {way}"),
				};
				gestures.made.push(made.into());
				cx.notify();
			})
			.detach();
			value
		});
		Self {
			made: Vec::new(),
			x,
			y,
		}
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
			for value in [&gestures.x, &gestures.y] {
				value.update(cx, |value, cx| value.set(0., cx));
			}
			cx.notify();
		});
		let center = cx.listener(|gestures: &mut Self, _, _, cx| {
			gestures
				.x
				.update(cx, |value, cx| value.set(ACROSS / 2., cx));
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
					.child(div().id("center").on_click(center).child("Center"))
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
