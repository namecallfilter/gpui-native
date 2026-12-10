//! A long press and a double tap run the listeners of their element alone, which is a click target
//! whether or not it has click listeners.

mod batches;

use std::mem;

use batches::batches;
use gpui::native::{
	AttachmentId, BatchSeq, ClickSource, DoubleTapEvent, GestureElement, HostEvent, LongPressEvent,
	NodeId, TestApp,
};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, ClickEvent, Entity, Pixels, Point, Window, WindowOptions, div, point, px,
};

/// The element around [`INNER`], which is the root.
const OUTER: NodeId = NodeId(0);
const INNER: NodeId = NodeId(1);

/// Renders whatever `build` returns and keeps what its listeners log.
struct Gestures {
	build: fn(&mut Context<Gestures>) -> AnyElement,
	log: Vec<(&'static str, Option<Point<Pixels>>)>,
}

impl Render for Gestures {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		(self.build)(cx)
	}
}

/// A click listener that logs `name`.
fn click(
	name: &'static str, cx: &Context<Gestures>,
) -> impl Fn(&ClickEvent, &mut Window, &mut App) + 'static {
	cx.listener(move |gestures, _, _, _| gestures.log.push((name, None)))
}

/// A long press listener that logs `name` and where the long press was.
fn long_press(
	name: &'static str, cx: &Context<Gestures>,
) -> impl Fn(&LongPressEvent, &mut Window, &mut App) + 'static {
	cx.listener(move |gestures, event: &LongPressEvent, _, _| {
		gestures.log.push((name, event.position));
	})
}

/// A double tap listener that logs `name` and where the double tap was.
fn double_tap(
	name: &'static str, cx: &Context<Gestures>,
) -> impl Fn(&DoubleTapEvent, &mut Window, &mut App) + 'static {
	cx.listener(move |gestures, event: &DoubleTapEvent, _, _| {
		gestures.log.push((name, Some(event.position)));
	})
}

/// An element in another, each of which takes clicks, long presses and double taps.
fn nested(cx: &mut Context<Gestures>) -> AnyElement {
	let inner = div()
		.id("inner")
		.on_click(click("inner click", cx))
		.on_long_press(long_press("inner long press", cx))
		.on_double_tap(double_tap("inner double tap", cx));
	div()
		.id("outer")
		.on_click(click("outer click", cx))
		.on_long_press(long_press("outer long press", cx))
		.on_double_tap(double_tap("outer double tap", cx))
		.child(inner)
		.into_any_element()
}

/// An element that takes only a double tap, in one that takes a click and a long press.
fn double_tap_in_clickable(cx: &mut Context<Gestures>) -> AnyElement {
	div()
		.id("outer")
		.on_click(click("outer click", cx))
		.on_long_press(long_press("outer long press", cx))
		.child(div().on_double_tap(double_tap("inner double tap", cx)))
		.into_any_element()
}

/// An element with two listeners of each, the first of which stops the propagation.
fn stopped(cx: &mut Context<Gestures>) -> AnyElement {
	div()
		.on_long_press(|_, _, cx| cx.stop_propagation())
		.on_long_press(long_press("long press", cx))
		.on_double_tap(|_, _, cx| cx.stop_propagation())
		.on_double_tap(double_tap("double tap", cx))
		.into_any_element()
}

fn open(app: &mut TestApp, build: fn(&mut Context<Gestures>) -> AnyElement) -> Entity<Gestures> {
	app.update(|cx| {
		let gestures = cx.new(|_| Gestures {
			build,
			log: Vec::new(),
		});
		let root = gestures.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		gestures
	})
}

/// What the listeners logged since the last call.
fn logged(
	app: &mut TestApp, gestures: &Entity<Gestures>,
) -> Vec<(&'static str, Option<Point<Pixels>>)> {
	app.update(|cx| gestures.update(cx, |gestures, _| mem::take(&mut gestures.log)))
}

#[test]
fn a_long_press_and_a_double_tap_run_the_listeners_of_their_element_alone_with_where_they_were() {
	let mut app = TestApp::new();
	let gestures = open(&mut app, nested);
	let at = Some(point(px(20.), px(30.)));

	app.long_press(INNER, 20., 30.);
	assert_eq!(logged(&mut app, &gestures), [("inner long press", at)]);
	app.double_tap(INNER, 20., 30.);
	assert_eq!(logged(&mut app, &gestures), [("inner double tap", at)]);
	app.long_press(OUTER, 20., 30.);
	assert_eq!(logged(&mut app, &gestures), [("outer long press", at)]);
	app.double_tap(OUTER, 20., 30.);
	assert_eq!(logged(&mut app, &gestures), [("outer double tap", at)]);
	app.click(INNER);
	assert_eq!(logged(&mut app, &gestures), [
		("inner click", None),
		("outer click", None)
	]);
}

#[test]
fn a_long_press_that_no_finger_made_is_at_no_point() {
	let mut app = TestApp::new();
	let gestures = open(&mut app, nested);
	for source in [ClickSource::Keyboard, ClickSource::Accessibility] {
		app.send(HostEvent::LongPress {
			attachment: AttachmentId(1),
			seq: BatchSeq(1),
			node: INNER,
			source,
			x: 20.,
			y: 30.,
		});
		assert_eq!(logged(&mut app, &gestures), [("inner long press", None)]);
	}
}

#[test]
fn an_element_with_only_a_double_tap_is_a_click_target_whose_clicks_go_to_the_elements_around_it() {
	let mut app = TestApp::new();
	let gestures = open(&mut app, double_tap_in_clickable);
	assert_eq!(batches(&mut app), [[
		"Create { node: NodeId(0), kind: Container }",
		"SetProps { node: NodeId(0), props: [Set(Clickable(true)), Set(LongPressable(true))] }",
		"Create { node: NodeId(1), kind: Container }",
		"SetProps { node: NodeId(1), props: [Set(Clickable(true)), Set(DoubleTappable(true))] }",
		"SetChildren { node: NodeId(0), children: [NodeId(1)] }",
		"SetRoot { node: NodeId(0) }",
	]]);

	app.click(INNER);
	assert_eq!(logged(&mut app, &gestures), [("outer click", None)]);
}

#[test]
fn a_listener_that_stops_the_propagation_is_the_last_to_run() {
	let mut app = TestApp::new();
	let gestures = open(&mut app, stopped);
	app.long_press(OUTER, 0., 0.);
	app.double_tap(OUTER, 0., 0.);
	assert_eq!(logged(&mut app, &gestures), []);
}
