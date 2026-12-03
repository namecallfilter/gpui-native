//! A child with an id keeps its node when it moves among its siblings.

use gpui::native::TestApp;
use gpui::prelude::*;
use gpui::{AnyElement, Div, Entity, Stateful, Window, WindowOptions, div};
use gpui_native_wire::Batch;

/// Renders whatever `build` returns, so a test can swap in the next tree.
struct Screen {
	build: fn() -> AnyElement,
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		(self.build)()
	}
}

/// Opens a window that shows `build`'s tree and drops the batch that creates it.
fn open_screen(app: &mut TestApp, build: fn() -> AnyElement) -> Entity<Screen> {
	let screen = app.update(|cx| {
		let screen = cx.new(|_| Screen { build });
		let root = screen.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		screen
	});
	app.take_batches();
	screen
}

/// Shows `build`'s tree and returns the ops of the batch that changes the host's to it.
fn show(app: &mut TestApp, screen: &Entity<Screen>, build: fn() -> AnyElement) -> Vec<String> {
	app.update(|cx| {
		screen.update(cx, |screen, cx| {
			screen.build = build;
			cx.notify();
		});
	});
	let batches = app.take_batches();
	let [bytes] = batches.as_slice() else {
		panic!("expected one batch, got {}", batches.len());
	};
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	batch.ops().map(|op| format!("{op:?}")).collect()
}

/// A row with an id, whose node is `1 + 2 * position` in a first render and whose text is the
/// node after it.
fn row(id: &'static str) -> Stateful<Div> {
	div().id(id).child(id)
}

#[test]
fn reordered_rows_send_only_the_new_order() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || {
		div()
			.children([row("a"), row("b"), row("c")])
			.into_any_element()
	});

	let ops = show(&mut app, &screen, || {
		div()
			.children([row("c"), row("a"), row("b")])
			.into_any_element()
	});
	assert_eq!(ops, [
		"SetChildren { node: NodeId(0), children: [NodeId(5), NodeId(1), NodeId(3)] }"
	]);
}

#[test]
fn removing_the_first_row_deletes_its_nodes_and_leaves_the_others_alone() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || {
		div()
			.children([row("a"), row("b"), row("c")])
			.into_any_element()
	});

	let ops = show(&mut app, &screen, || {
		div().children([row("b"), row("c")]).into_any_element()
	});
	assert_eq!(ops, [
		"SetChildren { node: NodeId(0), children: [NodeId(3), NodeId(5)] }",
		"Delete { node: NodeId(1) }",
		"Delete { node: NodeId(2) }",
	]);
}

#[test]
fn a_row_added_at_the_front_is_the_only_one_created() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || {
		div().children([row("a"), row("b")]).into_any_element()
	});

	let ops = show(&mut app, &screen, || {
		div()
			.children([row("new"), row("a"), row("b")])
			.into_any_element()
	});
	assert_eq!(ops, [
		"Create { node: NodeId(5), kind: Container }",
		"Create { node: NodeId(6), kind: Text }",
		"SetProps { node: NodeId(6), props: [Set(Text(\"new\"))] }",
		"SetChildren { node: NodeId(5), children: [NodeId(6)] }",
		"SetChildren { node: NodeId(0), children: [NodeId(5), NodeId(1), NodeId(3)] }",
	]);
}

#[test]
fn a_row_keeps_its_node_when_what_it_shows_changes() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || {
		div()
			.child(div().id("a").child("one"))
			.child(row("b"))
			.into_any_element()
	});

	let ops = show(&mut app, &screen, || {
		div()
			.child(row("b"))
			.child(div().id("a").child("two"))
			.into_any_element()
	});
	assert_eq!(ops, [
		"SetProps { node: NodeId(2), props: [Set(Text(\"two\"))] }",
		"SetChildren { node: NodeId(0), children: [NodeId(3), NodeId(1)] }",
	]);
}

#[test]
fn children_without_ids_are_matched_by_position_around_the_ones_with() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || {
		div()
			.child("first")
			.child(row("a"))
			.child("last")
			.into_any_element()
	});

	let ops = show(&mut app, &screen, || {
		div()
			.child(row("a"))
			.child("first")
			.child("last")
			.into_any_element()
	});
	assert_eq!(
		ops,
		[
			"Create { node: NodeId(5), kind: Text }",
			"SetProps { node: NodeId(5), props: [Set(Text(\"first\"))] }",
			"SetChildren { node: NodeId(0), children: [NodeId(2), NodeId(5), NodeId(4)] }",
			"Delete { node: NodeId(1) }",
		],
		"the row moves with its id; the text now second finds the row's node at its position, \
		 which is not one it can take"
	);
}

#[test]
fn an_element_given_an_id_does_not_take_the_node_it_had_without_one() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || div().child(div()).into_any_element());

	let ops = show(&mut app, &screen, || {
		div().child(div().id("a")).into_any_element()
	});
	assert_eq!(ops, [
		"Create { node: NodeId(2), kind: Container }",
		"SetChildren { node: NodeId(0), children: [NodeId(2)] }",
		"Delete { node: NodeId(1) }",
	]);
}

#[test]
fn rows_that_share_an_id_each_get_a_node() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || {
		div().children([row("a"), row("a")]).into_any_element()
	});

	let ops = show(&mut app, &screen, || {
		div().children([row("a"), row("a")]).into_any_element()
	});
	assert_eq!(
		ops,
		[
			"Create { node: NodeId(5), kind: Container }",
			"Create { node: NodeId(6), kind: Text }",
			"SetProps { node: NodeId(6), props: [Set(Text(\"a\"))] }",
			"SetChildren { node: NodeId(5), children: [NodeId(6)] }",
			"SetChildren { node: NodeId(0), children: [NodeId(3), NodeId(5)] }",
			"Delete { node: NodeId(1) }",
			"Delete { node: NodeId(2) }",
		],
		"an id names one node, the last that had it: the first row takes that one and the second \
		 is built again"
	);
}

#[test]
fn a_root_with_another_id_replaces_the_root() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || div().id("a").into_any_element());

	let ops = show(&mut app, &screen, || div().id("b").into_any_element());
	assert_eq!(ops, [
		"Create { node: NodeId(1), kind: Container }",
		"SetRoot { node: NodeId(1) }",
		"Delete { node: NodeId(0) }",
	]);
}

#[test]
fn ids_are_made_from_names_and_numbers() {
	let mut app = TestApp::new();
	let screen = open_screen(&mut app, || {
		div()
			.child(div().id(("row", 1_usize)))
			.child(div().id(7_usize))
			.into_any_element()
	});

	let ops = show(&mut app, &screen, || {
		div()
			.child(div().id(7_usize))
			.child(div().id(("row", 1_usize)))
			.into_any_element()
	});
	assert_eq!(ops, [
		"SetChildren { node: NodeId(0), children: [NodeId(2), NodeId(1)] }"
	]);
}
