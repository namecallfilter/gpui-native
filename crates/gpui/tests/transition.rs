//! A transition reaches the host as a prop of its element's node that lists each prop it moves,
//! with its timing, and the host does the moving.

mod batches;
mod support;

use std::time::Duration;

use gpui::div;
use gpui::native::{Animated, CubicBezier, TestApp, Timing, TransitionElement};
use gpui::prelude::*;

#[test]
fn an_element_sends_a_transition_for_each_prop_it_moves_and_the_last_one_given_wins() {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, || {
		div()
			.transition(Animated::Scale, Timing::spring(400., 0.5))
			.transition(
				Animated::Opacity,
				Timing::tween(Duration::from_millis(200), CubicBezier::EASE),
			)
			.transition(
				Animated::Opacity,
				Timing::tween(Duration::from_millis(300), CubicBezier::LINEAR),
			)
			.into_any_element()
	});
	assert_eq!(batches::batches(&mut app).concat(), [
		"Create { node: NodeId(0), kind: Container }",
		"SetProps { node: NodeId(0), props: [Set(Transitions([\
		 Transition { prop: Opacity, kind: Tween, duration: 300.0, x1: 0.0, y1: 0.0, x2: 1.0, \
		 y2: 1.0, stiffness: 0.0, damping_ratio: 0.0 }, \
		 Transition { prop: ScaleX, kind: Spring, duration: 0.0, x1: 0.0, y1: 0.0, x2: 0.0, \
		 y2: 0.0, stiffness: 400.0, damping_ratio: 0.5 }, \
		 Transition { prop: ScaleY, kind: Spring, duration: 0.0, x1: 0.0, y1: 0.0, x2: 0.0, \
		 y2: 0.0, stiffness: 400.0, damping_ratio: 0.5 }]))] }",
		"SetRoot { node: NodeId(0) }",
	]);

	// The same transitions given in another order are the same prop.
	support::show(&mut app, &screen, || {
		div()
			.transition(
				Animated::Opacity,
				Timing::tween(Duration::from_millis(300), CubicBezier::LINEAR),
			)
			.transition(Animated::Scale, Timing::spring(400., 0.5))
			.into_any_element()
	});
	assert_eq!(batches::batches(&mut app).concat(), Vec::<String>::new());

	support::show(&mut app, &screen, || div().into_any_element());
	assert_eq!(batches::batches(&mut app).concat(), [
		"SetProps { node: NodeId(0), props: [Reset(Transitions)] }"
	]);
}

#[test]
#[should_panic(expected = "a spring's damping ratio is a finite number above 0")]
fn a_spring_with_no_damping_is_refused() {
	let _ = Timing::spring(400., 0.);
}

#[test]
#[should_panic(expected = "each x of an easing curve is from 0 to 1")]
fn an_easing_curve_that_goes_back_in_time_is_refused() {
	let _ = CubicBezier::new(0.5, 0., 1.5, 1.);
}
