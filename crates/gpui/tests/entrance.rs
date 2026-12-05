//! An entrance reaches the host as an op after the `SetProps` of the node that a render adds for
//! the element, with where each of its props that are drawn starts, and the host does the moving.

mod batches;
mod support;

use std::ops::Range;

use batches::batches;
use gpui::native::{
	AttachmentId, Environment, HostEvent, NodeId, StyledExt, TestApp, TransitionElement,
};
use gpui::prelude::*;
use gpui::{AnyElement, Div, Entity, Window, WindowOptions, div, px, uniform_list};

/// A card that fades in and rises as it enters. Its entrance pads it and leaves its rotation as it
/// is, neither of which an entrance moves.
fn card() -> Div {
	div()
		.opacity(0.9)
		.entrance(|style| style.opacity(0.).translate_y(px(20.)).rotate(0.).p_4())
}

fn empty() -> AnyElement {
	div().into_any_element()
}

fn with_card() -> AnyElement {
	div().child(card()).into_any_element()
}

fn ops(app: &mut TestApp) -> Vec<String> {
	batches(app).concat()
}

#[test]
fn an_element_that_a_render_adds_starts_each_prop_that_is_drawn_from_its_entrance() {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, empty);
	app.take_batches();

	support::show(&mut app, &screen, with_card);
	assert_eq!(ops(&mut app), [
		"Create { node: NodeId(1), kind: Container }",
		"SetProps { node: NodeId(1), props: [Set(Opacity(0.9))] }",
		"Enter { node: NodeId(1), from: [Opacity(0.0), TranslateY(Dp(20.0))] }",
		"SetChildren { node: NodeId(0), children: [NodeId(1)] }",
	]);

	app.update(|cx| screen.update(cx, |_, cx| cx.notify()));
	assert_eq!(
		ops(&mut app),
		Vec::<String>::new(),
		"a render that keeps the node starts no entrance"
	);
}

#[test]
fn an_element_in_the_first_render_has_no_entrance() {
	let mut app = TestApp::new();
	support::open(&mut app, with_card);
	let ops = ops(&mut app);
	assert!(ops.iter().all(|op| !op.starts_with("Enter")), "{ops:?}");
}

#[test]
fn a_host_that_attaches_again_is_sent_no_entrance() {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, empty);
	app.take_batches();
	app.send(HostEvent::Detached {
		attachment: AttachmentId(1),
	});

	support::show(&mut app, &screen, with_card);
	app.send(HostEvent::Attached {
		attachment: AttachmentId(2),
		environment: Environment::default(),
	});
	let ops = ops(&mut app);
	assert!(
		ops.iter()
			.any(|op| op.starts_with("Create { node: NodeId(1)")),
		"{ops:?}"
	);
	assert!(ops.iter().all(|op| !op.starts_with("Enter")), "{ops:?}");
}

const LIST: NodeId = NodeId(1);

/// A list whose rows each hold a card while they are `carded`.
struct Feed {
	carded: bool,
}

impl Render for Feed {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let rows = cx.processor(|feed: &mut Self, rows: Range<usize>, _, _| {
			let row = |_| {
				div()
					.entrance(|style| style.opacity(0.))
					.children(feed.carded.then(card))
					.into_any_element()
			};
			rows.map(row).collect()
		});
		div().child(uniform_list("feed", 10, rows))
	}
}

fn open_feed(app: &mut TestApp, carded: bool) -> Entity<Feed> {
	app.update(|cx| {
		let feed = cx.new(|_| Feed { carded });
		let root = feed.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		feed
	})
}

#[test]
fn a_row_given_a_node_has_no_entrance_and_an_element_added_in_a_row_that_keeps_its_node_has() {
	let mut app = TestApp::new();
	let feed = open_feed(&mut app, false);
	app.take_batches();

	app.list_range(LIST, 1, 0..1);
	assert_eq!(ops(&mut app), [
		"Create { node: NodeId(2), kind: Container }",
		"ListRows { node: NodeId(1), start: 0, rows: [NodeId(2)] }",
	]);

	app.update(|cx| {
		feed.update(cx, |feed, cx| {
			feed.carded = true;
			cx.notify();
		});
	});
	assert_eq!(ops(&mut app), [
		"Create { node: NodeId(3), kind: Container }",
		"SetProps { node: NodeId(3), props: [Set(Opacity(0.9))] }",
		"Enter { node: NodeId(3), from: [Opacity(0.0), TranslateY(Dp(20.0))] }",
		"SetChildren { node: NodeId(2), children: [NodeId(3)] }",
	]);
}

#[test]
fn an_element_in_a_row_given_a_node_has_no_entrance() {
	let mut app = TestApp::new();
	open_feed(&mut app, true);
	app.take_batches();

	app.list_range(LIST, 1, 0..1);
	let ops = ops(&mut app);
	assert!(
		ops.iter()
			.any(|op| op.starts_with("Create { node: NodeId(3)")),
		"{ops:?}"
	);
	assert!(ops.iter().all(|op| !op.starts_with("Enter")), "{ops:?}");
}
