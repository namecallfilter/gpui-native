//! A navigator shows the top screen of its stack. A push moves a screen in over the one it covers
//! and a pop moves the top screen out, each over 700 ms, and a screen is hidden only while the one
//! over it is in.
//! The top screen takes back while a screen is under it, and a completed back gesture, which has
//! moved the screen out already, only unmounts it.

use gpui::native::{HostEvent, NodeId, Settled, TestApp, ValueId};
use gpui::prelude::*;
use gpui::{Entity, Window, WindowOptions, div};
use gpui_native_components::Navigator;
use gpui_native_wire::{Batch, Header};

use crate::support;

/// A screen that shows its name.
struct Page(&'static str);

impl Render for Page {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div().size_full().child(self.0)
	}
}

/// A screen as the host has it: its node, and the value that says how far it is dismissed.
#[derive(Clone, Copy)]
struct Shown {
	node: NodeId,
	value: ValueId,
}

const FADE: &str = "Stops([(-1.0, Opacity(0.0)), (0.0, Opacity(1.0)), (1.0, Opacity(0.0))])";
const SCALE_X: &str = "Stops([(-1.0, ScaleX(0.7)), (0.0, ScaleX(1.0)), (1.0, ScaleX(0.7))])";
const SCALE_Y: &str = "Stops([(-1.0, ScaleY(0.7)), (0.0, ScaleY(1.0)), (1.0, ScaleY(0.7))])";

/// Navigation 3's 700 ms tween, with Compose's `FastOutSlowInEasing`.
const MOTION: &str = "timing: Timing { kind: Tween, duration: 700.0, x1: 0.4, y1: 0.0, x2: 0.2, \
                      y2: 1.0, stiffness: 0.0, damping_ratio: 0.0 } }";

/// Material's default effects spring, which settles a screen where a back gesture leaves it.
const SETTLE: &str = "source: Back { settle: Timing { kind: Spring, duration: 0.0, x1: 0.0, y1: \
                      0.0, x2: 0.0, y2: 0.0, stiffness: 1600.0, damping_ratio: 1.0 } } }";

/// Opens a window that shows a navigator of a page named "First", and returns the navigator and
/// that page's screen.
fn open(app: &mut TestApp) -> (Entity<Navigator>, Shown) {
	let (navigator, ops) = opened(app);
	(navigator, mounted(&ops))
}

/// Opens a window that shows a navigator of a page named "First", and returns the navigator and
/// the ops that it sends the host.
fn opened(app: &mut TestApp) -> (Entity<Navigator>, Vec<String>) {
	let navigator = app.update(|cx| {
		let navigator = cx.new(|cx| {
			let first = cx.new(|_| Page("First"));
			Navigator::new(first, cx)
		});
		let root = navigator.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		navigator
	});
	(navigator, support::ops(app))
}

/// Changes the navigator with `change`, and returns the ops that it sends the host.
fn change(
	app: &mut TestApp, navigator: &Entity<Navigator>,
	change: impl FnOnce(&mut Navigator, &mut Context<Navigator>),
) -> Vec<String> {
	app.update(|cx| navigator.update(cx, change));
	support::ops(app)
}

/// Pushes a page named `name`, and returns its screen and the ops that the push sends the host.
fn push(
	app: &mut TestApp, navigator: &Entity<Navigator>, name: &'static str,
) -> (Shown, Vec<String>) {
	let ops = change(app, navigator, |navigator, cx| {
		navigator.push(cx.new(|_| Page(name)), cx);
	});
	(mounted(&ops), ops)
}

/// Pushes a page named `name`, completes its motion, and returns its screen.
fn pushed(app: &mut TestApp, navigator: &Entity<Navigator>, name: &'static str) -> Shown {
	let (shown, ops) = push(app, navigator, name);
	complete(app, &ops);
	support::ops(app);
	shown
}

/// Pushes a page named `name` with the host's acknowledgements held, so that the host takes events
/// for what it showed before the push, and returns its screen and the header of the batch that
/// pushes it, which the host acknowledges once it has applied it.
fn push_unapplied(
	app: &mut TestApp, navigator: &Entity<Navigator>, name: &'static str,
) -> (Shown, Header) {
	app.hold_acknowledgements();
	app.update(|cx| {
		navigator.update(cx, |navigator, cx| {
			navigator.push(cx.new(|_| Page(name)), cx);
		});
	});
	let push = app.take_batches().pop().expect("a push sends a batch");
	let push = Batch::parse(&push).expect("the engine writes well-formed batches");
	let ops: Vec<String> = push.ops().map(|op| format!("{op:?}")).collect();
	(mounted(&ops), push.header())
}

/// The screen whose value `ops` create, and the node that they fade with it.
fn mounted(ops: &[String]) -> Shown {
	let value = ops
		.iter()
		.find_map(|op| op.strip_prefix("CreateValue { value: ValueId("))
		.unwrap_or_else(|| panic!("no value is created: {ops:#?}"));
	let value = ValueId(id(value));
	let faded = bind(value, FADE);
	let node = ops
		.iter()
		.filter(|op| op.contains(&faded))
		.find_map(|op| op.strip_prefix("SetProps { node: NodeId("))
		.unwrap_or_else(|| panic!("no node fades with {value:?}: {ops:#?}"));
	Shown {
		node: NodeId(id(node)),
		value,
	}
}

/// The id that `text` starts with.
fn id(text: &str) -> u32 {
	let digits: String = text.chars().take_while(char::is_ascii_digit).collect();
	digits.parse().expect("an id is a number")
}

/// Reports that each animation that `ops` start completes at its target, as the host does once it
/// ends, or at once with animations off.
fn complete(app: &mut TestApp, ops: &[String]) {
	settle(app, ops, Settled::Completed);
}

/// Reports that each animation that `ops` start settles as `settled` makes of its target.
fn settle(app: &mut TestApp, ops: &[String], settled: impl Fn(f32) -> Settled) {
	for op in ops {
		let Some(animation) = op.strip_prefix("AnimateValue { value: ValueId(") else {
			continue;
		};
		let field = |name: &str| {
			let start = animation.find(name).expect("an animation has the field") + name.len();
			let end = start
				+ animation[start..]
					.find(',')
					.expect("a field ends with a comma");
			&animation[start..end]
		};
		let value = ValueId(id(animation));
		let token = field("token: ").parse().expect("a token is a number");
		let target = field("target: ").parse().expect("a target is a number");
		app.value_settled(value, token, settled(target));
	}
}

/// What `ops` set, bind or reset on `node`, as text.
fn props_of(ops: &[String], node: NodeId) -> String {
	let prefix = format!("SetProps {{ node: {node:?}, props: [");
	ops.iter()
		.filter_map(|op| op.strip_prefix(&prefix))
		.collect::<Vec<_>>()
		.join(", ")
}

/// A prop bound to `value` with `mapping`, as text.
fn bind(value: ValueId, mapping: &str) -> String {
	format!("Bind(Binding {{ value: {value:?}, mapping: {mapping} }})")
}

fn animates(ops: &[String], value: ValueId, target: &str) -> bool {
	let animation = format!("AnimateValue {{ value: {value:?}, ");
	let target = format!("target: {target}, {MOTION}");
	ops.iter()
		.any(|op| op.starts_with(&animation) && op.ends_with(&target))
}

fn deletes(ops: &[String], node: NodeId) -> bool {
	ops.contains(&format!("Delete {{ node: {node:?} }}"))
}

fn takes_back(ops: &[String], shown: Shown) -> bool {
	let props = props_of(ops, shown.node);
	props.contains("Set(BackHandler(Some(")
		&& props.contains(&format!("Set(BackValue(Some({:?})))", shown.value))
}

#[test]
fn the_first_screen_is_shown_and_leaves_back_to_the_system() {
	let mut app = TestApp::new();
	let (_navigator, ops) = opened(&mut app);
	let first = mounted(&ops);
	let props = props_of(&ops, first.node);
	assert!(!props.contains("BackHandler"), "{props}");
	assert!(!props.contains("Hidden"), "{props}");
	assert!(
		ops.iter().any(|op| op.starts_with(&format!(
			"CreateValue {{ value: {:?}, number: 0.0, ",
			first.value
		))),
		"the first screen is shown: {ops:#?}"
	);
}

#[test]
fn a_push_mounts_the_screen_dismissed_and_moves_it_in_over_the_one_it_covers() {
	let mut app = TestApp::new();
	let (navigator, first) = open(&mut app);
	let (second, ops) = push(&mut app, &navigator, "Second");

	assert!(
		ops.contains(&format!(
			"CreateValue {{ value: {:?}, number: 1.0, {SETTLE}",
			second.value
		)),
		"{ops:#?}"
	);
	let props = props_of(&ops, second.node);
	for mapping in [FADE, SCALE_X, SCALE_Y] {
		assert!(props.contains(&bind(second.value, mapping)), "{props}");
	}
	assert!(animates(&ops, second.value, "0.0"), "{ops:#?}");
	assert!(
		props_of(&ops, first.node).contains(&bind(second.value, "HiddenAt(0.0)")),
		"the first screen is hidden once the second is in: {ops:#?}"
	);
	assert!(
		ops.contains(&format!(
			"SetChildren {{ node: NodeId(0), children: [{:?}, {:?}] }}",
			first.node, second.node
		)),
		"{ops:#?}"
	);
}

#[test]
fn the_top_screen_takes_back_while_a_screen_is_under_it() {
	let mut app = TestApp::new();
	let (navigator, first) = open(&mut app);
	let (second, ops) = push(&mut app, &navigator, "Second");
	assert!(takes_back(&ops, second), "{ops:#?}");
	assert!(
		!props_of(&ops, first.node).contains("BackHandler"),
		"{ops:#?}"
	);
	complete(&mut app, &ops);
	support::ops(&mut app);

	let (third, ops) = push(&mut app, &navigator, "Third");
	assert!(takes_back(&ops, third), "{ops:#?}");
	assert!(
		props_of(&ops, second.node).contains("Reset(BackHandler), Reset(BackValue)"),
		"{ops:#?}"
	);

	let ops = change(&mut app, &navigator, Navigator::pop);
	assert!(
		props_of(&ops, third.node).contains("Reset(BackHandler), Reset(BackValue)"),
		"a popped screen takes no back as it moves out: {ops:#?}"
	);
	assert!(takes_back(&ops, second), "{ops:#?}");
}

#[test]
fn each_screen_is_hidden_only_while_the_one_over_it_is_in() {
	let mut app = TestApp::new();
	let (navigator, first) = open(&mut app);
	let (second, mut ops) = push(&mut app, &navigator, "Second");
	let (third, pushed_over) = push(&mut app, &navigator, "Third");
	ops.extend(pushed_over);

	let props = props_of(&ops, first.node);
	assert!(
		props.contains(&bind(second.value, "HiddenAt(0.0)")),
		"{props}"
	);
	assert!(
		!props.contains("Set(Hidden(true))"),
		"the first screen shows while the second moves: {props}"
	);
	assert!(
		props_of(&ops, second.node).contains(&bind(third.value, "HiddenAt(0.0)")),
		"{ops:#?}"
	);
}

#[test]
fn a_view_on_the_stack_twice_takes_back_only_where_it_is_on_top() {
	let mut app = TestApp::new();
	let (navigator, _) = open(&mut app);
	let page = app.update(|cx| cx.new(|_| Page("Again")));
	let again = change(&mut app, &navigator, |navigator, cx| {
		navigator.push(page.clone(), cx);
	});
	let below = mounted(&again);
	complete(&mut app, &again);
	support::ops(&mut app);

	let ops = change(&mut app, &navigator, |navigator, cx| {
		navigator.push(page, cx);
	});
	let top = mounted(&ops);
	assert_ne!(top.node, below.node);
	assert!(takes_back(&ops, top), "{ops:#?}");
	assert!(
		props_of(&ops, below.node).contains("Reset(BackHandler), Reset(BackValue)"),
		"{ops:#?}"
	);
}

#[test]
fn a_pop_moves_the_top_screen_out_and_then_unmounts_it() {
	let mut app = TestApp::new();
	let (navigator, first) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");

	let ops = change(&mut app, &navigator, Navigator::pop);
	assert!(animates(&ops, second.value, "1.0"), "{ops:#?}");
	assert!(!deletes(&ops, second.node), "{ops:#?}");

	complete(&mut app, &ops);
	let ops = support::ops(&mut app);
	assert!(deletes(&ops, second.node), "{ops:#?}");
	assert!(
		ops.contains(&format!("DeleteValue {{ value: {:?} }}", second.value)),
		"{ops:#?}"
	);
	assert!(
		props_of(&ops, first.node).contains("Reset(Hidden)"),
		"{ops:#?}"
	);
}

#[test]
fn a_pop_of_the_only_screen_does_nothing() {
	let mut app = TestApp::new();
	let (navigator, _) = open(&mut app);
	assert_eq!(
		change(&mut app, &navigator, Navigator::pop),
		Vec::<String>::new()
	);
}

#[test]
fn a_completed_back_gesture_only_unmounts_the_top_screen() {
	let mut app = TestApp::new();
	let (navigator, _) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");
	let third = pushed(&mut app, &navigator, "Third");

	app.value_changed(third.value, 1.);
	app.settled_back(third.node);
	let ops = support::ops(&mut app);
	assert!(deletes(&ops, third.node), "{ops:#?}");
	assert!(
		!ops.iter().any(|op| op.starts_with("AnimateValue")),
		"{ops:#?}"
	);
	assert!(takes_back(&ops, second), "{ops:#?}");
}

#[test]
fn a_completed_back_gesture_while_a_screen_moves_out_unmounts_both() {
	let mut app = TestApp::new();
	let (navigator, first) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");
	let third = pushed(&mut app, &navigator, "Third");
	change(&mut app, &navigator, Navigator::pop);

	app.value_changed(second.value, 1.);
	app.settled_back(second.node);
	let ops = support::ops(&mut app);
	assert!(deletes(&ops, second.node), "{ops:#?}");
	assert!(deletes(&ops, third.node), "{ops:#?}");
	assert!(
		props_of(&ops, first.node).contains("Reset(Hidden)"),
		"{ops:#?}"
	);
}

#[test]
fn a_completed_back_gesture_for_a_screen_that_a_push_has_covered_since_unmounts_that_screen() {
	let mut app = TestApp::new();
	let (navigator, _) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");
	let (third, Header { attachment, seq }) = push_unapplied(&mut app, &navigator, "Third");

	app.value_changed(second.value, 1.);
	app.settled_back(second.node);
	app.send(HostEvent::Applied { attachment, seq });
	let ops = support::ops(&mut app);
	assert!(deletes(&ops, second.node), "{ops:#?}");
	assert!(!deletes(&ops, third.node), "{ops:#?}");
}

#[test]
fn any_other_back_for_a_screen_that_a_push_has_covered_since_pops_the_new_screen() {
	let mut app = TestApp::new();
	let (navigator, _) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");
	let (third, Header { attachment, seq }) = push_unapplied(&mut app, &navigator, "Third");

	app.back(second.node, false);
	app.send(HostEvent::Applied { attachment, seq });
	let ops = support::ops(&mut app);
	assert!(animates(&ops, third.value, "1.0"), "{ops:#?}");
	assert!(!deletes(&ops, second.node), "{ops:#?}");
	assert!(takes_back(&ops, second), "{ops:#?}");
}

#[test]
fn a_back_that_settled_no_value_moves_the_top_screen_out_and_then_unmounts_it() {
	for gesture in [false, true] {
		let mut app = TestApp::new();
		let (navigator, _) = open(&mut app);
		let second = pushed(&mut app, &navigator, "Second");

		app.back(second.node, gesture);
		let ops = support::ops(&mut app);
		assert!(animates(&ops, second.value, "1.0"), "{ops:#?}");
		assert!(!deletes(&ops, second.node), "{ops:#?}");

		complete(&mut app, &ops);
		assert!(deletes(&support::ops(&mut app), second.node));
	}
}

#[test]
fn a_screen_keeps_its_bindings_from_push_to_pop() {
	let mut app = TestApp::new();
	let (navigator, _) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");

	let (_, pushed_over) = push(&mut app, &navigator, "Third");
	complete(&mut app, &pushed_over);
	let mut ops = pushed_over;
	ops.extend(support::ops(&mut app));
	let popped = change(&mut app, &navigator, Navigator::pop);
	complete(&mut app, &popped);
	ops.extend(popped);
	ops.extend(support::ops(&mut app));

	let props = props_of(&ops, second.node);
	for prop in ["Opacity", "ScaleX", "ScaleY"] {
		assert!(!props.contains(prop), "{props}");
	}
	let ops = change(&mut app, &navigator, Navigator::pop);
	assert!(animates(&ops, second.value, "1.0"), "{ops:#?}");
}

#[test]
fn a_change_while_a_screen_moves_out_unmounts_it_at_once() {
	let mut app = TestApp::new();
	let (navigator, _) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");
	change(&mut app, &navigator, Navigator::pop);

	let (_, ops) = push(&mut app, &navigator, "Third");
	assert!(deletes(&ops, second.node), "{ops:#?}");
}

#[test]
fn a_replace_covers_the_top_screen_and_unmounts_it_once_the_new_one_is_in() {
	let mut app = TestApp::new();
	let (navigator, first) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");

	let ops = change(&mut app, &navigator, |navigator, cx| {
		navigator.replace(cx.new(|_| Page("Third")), cx);
	});
	let third = mounted(&ops);
	assert!(animates(&ops, third.value, "0.0"), "{ops:#?}");
	assert!(
		ops.contains(&format!(
			"SetChildren {{ node: NodeId(0), children: [{:?}, {:?}, {:?}] }}",
			first.node, second.node, third.node
		)),
		"{ops:#?}"
	);
	assert!(
		props_of(&ops, second.node).contains(&bind(third.value, "HiddenAt(0.0)")),
		"{ops:#?}"
	);
	assert!(takes_back(&ops, third), "{ops:#?}");
	assert!(!deletes(&ops, second.node), "{ops:#?}");

	complete(&mut app, &ops);
	let ops = support::ops(&mut app);
	assert!(deletes(&ops, second.node), "{ops:#?}");
	assert!(
		props_of(&ops, first.node).contains(&bind(third.value, "HiddenAt(0.0)")),
		"{ops:#?}"
	);
}

#[test]
fn a_pop_while_a_replace_moves_the_new_screen_in_unmounts_it_only_once_it_is_out() {
	let mut app = TestApp::new();
	let (navigator, _) = open(&mut app);
	pushed(&mut app, &navigator, "Second");
	let replaced = change(&mut app, &navigator, |navigator, cx| {
		navigator.replace(cx.new(|_| Page("Third")), cx);
	});
	let third = mounted(&replaced);

	let popped = change(&mut app, &navigator, Navigator::pop);
	settle(&mut app, &replaced, |_| Settled::Interrupted(0.5));
	let ops = support::ops(&mut app);
	assert!(!deletes(&ops, third.node), "{ops:#?}");

	complete(&mut app, &popped);
	assert!(deletes(&support::ops(&mut app), third.node));
}

#[test]
fn pop_to_root_unmounts_the_screens_between_at_once_and_moves_the_top_out() {
	let mut app = TestApp::new();
	let (navigator, first) = open(&mut app);
	let second = pushed(&mut app, &navigator, "Second");
	let third = pushed(&mut app, &navigator, "Third");
	let fourth = pushed(&mut app, &navigator, "Fourth");

	let ops = change(&mut app, &navigator, Navigator::pop_to_root);
	assert!(deletes(&ops, second.node), "{ops:#?}");
	assert!(deletes(&ops, third.node), "{ops:#?}");
	assert!(!deletes(&ops, fourth.node), "{ops:#?}");
	assert!(animates(&ops, fourth.value, "1.0"), "{ops:#?}");
	assert!(
		props_of(&ops, first.node).contains(&bind(fourth.value, "HiddenAt(0.0)")),
		"{ops:#?}"
	);
	assert!(
		props_of(&ops, fourth.node).contains("Reset(BackHandler)"),
		"{ops:#?}"
	);

	complete(&mut app, &ops);
	assert!(deletes(&support::ops(&mut app), fourth.node));
}
