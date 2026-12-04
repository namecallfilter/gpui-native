//! A list shows the items of its state: the host is told where items come and go, and the rows
//! around a splice keep their nodes.

mod batches;

use std::mem;

use batches::batches;
use gpui::native::{AttachmentId, BatchSeq, HostEvent, NodeId, TestApp};
use gpui::prelude::*;
use gpui::{Entity, ListAlignment, ListOffset, ListState, Window, WindowOptions, div, list, px};

/// The list of every [`Log`].
const LIST: NodeId = NodeId(1);

/// What was submitted when no batch was.
const NO_BATCHES: [[&str; 0]; 0] = [];

/// Shows a list of the state `above` if it has one, then a list of its state unless it is hidden,
/// and keeps the items that this second list was asked to render. The second list is node 1 if
/// it was shown first.
struct Log {
	above: Option<ListState>,
	hidden: bool,
	state: ListState,
	asked_for: Vec<usize>,
}

impl Render for Log {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let render_item = cx.processor(|log: &mut Self, item: usize, _, _| {
			log.asked_for.push(item);
			format!("item {item}").into_any_element()
		});
		let log = list(self.state.clone(), render_item);
		let above = self.above.clone();
		let above = above.map(|state| list(state, |_, _, _| "above".into_any_element()));
		div()
			.children(above)
			.children((!self.hidden).then_some(log))
	}
}

/// Opens a window that shows a log of `state`.
fn open(app: &mut TestApp, state: &ListState) -> Entity<Log> {
	app.update(|cx| {
		let log = cx.new(|_| Log {
			above: None,
			hidden: false,
			state: state.clone(),
			asked_for: Vec::new(),
		});
		let root = log.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		log
	})
}

/// Changes the log and has it rendered again.
fn change(app: &mut TestApp, log: &Entity<Log>, change: impl FnOnce(&mut Log)) {
	app.update(|cx| {
		log.update(cx, |log, cx| {
			change(log);
			cx.notify();
		});
	});
}

/// The items that the list was asked to render since the last call.
fn asked_for(app: &mut TestApp, log: &Entity<Log>) -> Vec<usize> {
	app.update(|cx| log.update(cx, |log, _| mem::take(&mut log.asked_for)))
}

#[test]
fn a_list_has_the_items_of_its_state_and_renders_each_one_that_the_host_asks_for() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);

	assert_eq!(batches(&mut app), [[
		"Create { node: NodeId(0), kind: Container }",
		"Create { node: NodeId(1), kind: List }",
		"ListSplice { node: NodeId(1), version: 1, start: 0, removed: 0, inserted: 100 }",
		"SetChildren { node: NodeId(0), children: [NodeId(1)] }",
		"SetRoot { node: NodeId(0) }",
	]]);

	app.list_range(LIST, 1, 7..9);
	assert_eq!(asked_for(&mut app, &log), [7, 8]);
	assert_eq!(batches(&mut app), [[
		"Create { node: NodeId(2), kind: Text }",
		"SetProps { node: NodeId(2), props: [Set(Text(\"item 7\"))] }",
		"Create { node: NodeId(3), kind: Text }",
		"SetProps { node: NodeId(3), props: [Set(Text(\"item 8\"))] }",
		"ListRows { node: NodeId(1), start: 7, rows: [NodeId(2), NodeId(3)] }",
	]]);
}

#[test]
fn a_list_that_is_aligned_to_the_bottom_tells_the_host_so() {
	let mut app = TestApp::new();
	let state = ListState::new(3, ListAlignment::Bottom, px(0.));
	open(&mut app, &state);

	assert_eq!(batches(&mut app), [[
		"Create { node: NodeId(0), kind: Container }",
		"Create { node: NodeId(1), kind: List }",
		"SetProps { node: NodeId(1), props: [Set(ListAlignment(Bottom))] }",
		"ListSplice { node: NodeId(1), version: 1, start: 0, removed: 0, inserted: 3 }",
		"SetChildren { node: NodeId(0), children: [NodeId(1)] }",
		"SetRoot { node: NodeId(0) }",
	]]);
}

#[test]
fn a_splice_reaches_the_host_without_a_notification_and_the_rows_around_it_keep_their_nodes() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);
	app.list_range(LIST, 1, 0..3);
	app.take_batches();
	asked_for(&mut app, &log);

	app.update(|_| state.splice(1..2, 3));

	assert_eq!(state.item_count(), 102);
	assert_eq!(
		asked_for(&mut app, &log),
		[0, 1, 2, 3, 4],
		"the item that was third is now fifth"
	);
	assert_eq!(batches(&mut app), [[
		"ListSplice { node: NodeId(1), version: 2, start: 1, removed: 1, inserted: 3 }",
		"Create { node: NodeId(5), kind: Text }",
		"SetProps { node: NodeId(5), props: [Set(Text(\"item 1\"))] }",
		"Create { node: NodeId(6), kind: Text }",
		"SetProps { node: NodeId(6), props: [Set(Text(\"item 2\"))] }",
		"Create { node: NodeId(7), kind: Text }",
		"SetProps { node: NodeId(7), props: [Set(Text(\"item 3\"))] }",
		"SetProps { node: NodeId(4), props: [Set(Text(\"item 4\"))] }",
		"ListRows { node: NodeId(1), start: 1, rows: [NodeId(5), NodeId(6), NodeId(7)] }",
		"Delete { node: NodeId(3) }",
	]]);
}

#[test]
fn the_splices_of_one_turn_reach_the_host_in_the_order_they_were_made() {
	let mut app = TestApp::new();
	let state = ListState::new(10, ListAlignment::Top, px(0.));
	open(&mut app, &state);
	app.take_batches();

	app.update(|_| {
		state.splice(10..10, 5);
		state.splice(0..2, 0);
		state.splice(3..3, 0);
	});

	assert_eq!(batches(&mut app), [[
		"ListSplice { node: NodeId(1), version: 2, start: 10, removed: 0, inserted: 5 }",
		"ListSplice { node: NodeId(1), version: 2, start: 0, removed: 2, inserted: 0 }",
	]]);
}

#[test]
fn the_rows_asked_for_before_the_host_ran_a_batch_are_those_that_its_splices_leave_in_turn() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);
	app.hold_acknowledgements();
	app.update(|_| {
		state.splice(2..3, 1);
		state.splice(1..1, 5);
	});
	app.take_batches();

	app.list_range(LIST, 1, 0..6);
	app.send(HostEvent::Applied {
		attachment: AttachmentId(1),
		seq: BatchSeq(2),
	});

	assert_eq!(
		asked_for(&mut app, &log),
		[0, 1, 2, 3],
		"the first splice leaves three rows, and the second one row and three that it inserts"
	);
}

#[test]
fn a_splice_leaves_the_rows_before_it_wanted_and_as_many_new_ones_as_were_wanted() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);
	app.list_range(LIST, 1, 10..13);
	asked_for(&mut app, &log);

	app.update(|_| state.splice(13..13, 5));
	assert_eq!(
		asked_for(&mut app, &log),
		[10, 11, 12, 13, 14, 15],
		"the splice starts right after the three wanted rows"
	);

	app.update(|_| state.splice(17..17, 1));
	assert_eq!(
		asked_for(&mut app, &log),
		[10, 11, 12, 13, 14, 15],
		"the splice starts after a row that is not wanted"
	);

	app.update(|_| state.splice(5..5, 20));
	assert_eq!(
		asked_for(&mut app, &log),
		[30, 31, 32, 33, 34, 35],
		"the splice starts before the wanted rows, which the host has nodes for"
	);
	app.list_range(LIST, 4, 30..36);
	assert_eq!(
		asked_for(&mut app, &log),
		[30, 31, 32, 33, 34, 35],
		"that the host wants them is news, so the list is rendered again"
	);
}

#[test]
fn a_state_that_was_spliced_while_no_list_showed_it_is_shown_as_it_is() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);
	change(&mut app, &log, |log| log.hidden = true);
	app.take_batches();

	app.update(|_| state.splice(0..90, 0));
	assert_eq!(batches(&mut app), NO_BATCHES);

	change(&mut app, &log, |log| log.hidden = false);
	assert_eq!(batches(&mut app), [[
		"Create { node: NodeId(1), kind: List }",
		"ListSplice { node: NodeId(1), version: 1, start: 0, removed: 0, inserted: 10 }",
		"SetChildren { node: NodeId(0), children: [NodeId(1)] }",
	]]);
}

#[test]
fn a_list_that_is_given_another_state_is_another_list() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);
	app.list_range(LIST, 1, 0..1);
	app.take_batches();

	let other = ListState::new(7, ListAlignment::Top, px(0.));
	change(&mut app, &log, |log| log.state = other.clone());
	assert_eq!(batches(&mut app), [[
		"Create { node: NodeId(3), kind: List }",
		"ListSplice { node: NodeId(3), version: 1, start: 0, removed: 0, inserted: 7 }",
		"SetChildren { node: NodeId(0), children: [NodeId(3)] }",
		"Delete { node: NodeId(1) }",
		"Delete { node: NodeId(2) }",
	]]);

	app.update(|_| {
		state.splice(0..1, 0);
		other.splice(7..7, 1);
	});
	assert_eq!(batches(&mut app), [[
		"ListSplice { node: NodeId(3), version: 2, start: 7, removed: 0, inserted: 1 }",
	]]);
}

#[test]
fn a_list_keeps_its_node_and_its_rows_when_another_list_comes_before_it() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);
	app.list_range(LIST, 1, 50..51);
	app.take_batches();

	let other = ListState::new(3, ListAlignment::Top, px(0.));
	change(&mut app, &log, |log| log.above = Some(other.clone()));

	assert_eq!(batches(&mut app), [[
		"Create { node: NodeId(3), kind: List }",
		"ListSplice { node: NodeId(3), version: 1, start: 0, removed: 0, inserted: 3 }",
		"SetChildren { node: NodeId(0), children: [NodeId(3), NodeId(1)] }",
	]]);
}

#[test]
fn lists_that_show_one_state_are_each_told_of_its_splices() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);
	change(&mut app, &log, |log| log.above = Some(state.clone()));
	app.take_batches();

	app.update(|_| state.splice(0..1, 0));
	assert_eq!(batches(&mut app), [[
		"ListSplice { node: NodeId(1), version: 2, start: 0, removed: 1, inserted: 0 }",
		"ListSplice { node: NodeId(2), version: 2, start: 0, removed: 1, inserted: 0 }",
	]]);

	// The two lists have one key, so the first of them has the node that the only list had.
	app.list_range(LIST, 2, 80..81);
	assert_eq!(batches(&mut app), [[
		"Create { node: NodeId(3), kind: Text }",
		"SetProps { node: NodeId(3), props: [Set(Text(\"above\"))] }",
		"ListRows { node: NodeId(1), start: 80, rows: [NodeId(3)] }",
	]]);
}

#[test]
fn lists_that_show_one_state_are_each_scrolled_to_where_it_is_asked_to_scroll_to() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	let log = open(&mut app, &state);
	change(&mut app, &log, |log| log.above = Some(state.clone()));
	app.take_batches();

	let scroll_top = ListOffset {
		item_ix: 40,
		offset_in_item: px(0.),
	};
	app.update(|_| state.scroll_to(scroll_top));
	assert_eq!(batches(&mut app), [[
		"ListScrollTo { node: NodeId(1), version: 2, row: 40, offset: 0.0 }",
		"ListScrollTo { node: NodeId(2), version: 2, row: 40, offset: 0.0 }",
	]]);
}

#[test]
fn a_state_that_is_reset_replaces_every_item() {
	let mut app = TestApp::new();
	let state = ListState::new(100, ListAlignment::Top, px(0.));
	open(&mut app, &state);
	app.take_batches();

	app.update(|_| state.reset(5));

	assert_eq!(state.item_count(), 5);
	assert_eq!(batches(&mut app), [[
		"ListSplice { node: NodeId(1), version: 2, start: 0, removed: 100, inserted: 5 }",
		"ListScrollTo { node: NodeId(1), version: 3, row: 0, offset: 0.0 }",
	]]);
}

#[test]
#[should_panic(expected = "a list of 3 items has no items 2..4 to replace")]
fn a_splice_of_items_that_the_list_does_not_have_panics() {
	let state = ListState::new(3, ListAlignment::Top, px(0.));
	state.splice(2..4, 1);
}

#[test]
#[should_panic(expected = "a list has at most `i32::MAX` items")]
fn a_state_of_more_items_than_a_number_can_count_panics() {
	let state = ListState::new(1, ListAlignment::Top, px(0.));
	state.splice(1..1, usize::MAX);
}

#[test]
#[should_panic(expected = "a list has at most `i32::MAX` items")]
fn a_state_of_more_items_than_a_host_can_count_panics() {
	let state = ListState::new(0, ListAlignment::Top, px(0.));
	state.splice(0..0, 1 << 31);
}
