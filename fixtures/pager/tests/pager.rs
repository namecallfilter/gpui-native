//! The example tells the host that its list is a horizontal pager, is given the first two pages to
//! start with, and says which page the host last told was in sight.

use fixture_pager::PAGES;
use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

// The root is node 0. Before the list come a text in an element, and three buttons with a text
// each in an element.
const LIST: NodeId = NodeId(10);

/// What the batches submitted since the last call did: the texts they set, the list's props
/// that make it a horizontal pager, and the rows they gave the host.
fn changes(app: &mut TestApp) -> Vec<String> {
	let mut changes = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			match op {
				Op::SetProps { props, .. } => {
					for change in props {
						match change {
							PropChange::Set(Prop::Text(text)) => changes.push(text.to_owned()),
							PropChange::Set(prop @ (Prop::ListAxis(_) | Prop::ListPaged(_))) => {
								changes.push(format!("{prop:?}"));
							}
							_ => {}
						}
					}
				}
				Op::ListRows { start, rows, .. } => {
					changes.push(format!("{} rows from {start}", rows.len()));
				}
				_ => {}
			}
		}
	}
	changes
}

#[test]
fn the_pager_starts_with_two_pages_and_says_which_is_in_sight() {
	let mut app = TestApp::new();
	app.update(fixture_pager::open)
		.expect("the app has no window yet");
	assert_eq!(changes(&mut app), [
		format!("Page 0 of {PAGES}"),
		"One above another".to_owned(),
		"Last".to_owned(),
		"Block".to_owned(),
		"ListAxis(Horizontal)".to_owned(),
		"ListPaged(true)".to_owned(),
		"Page 0".to_owned(),
		"Page 1".to_owned(),
		"2 rows from 0".to_owned(),
	]);

	app.list_scroll(LIST, 1, 3..4, 0.);
	assert!(
		changes(&mut app).contains(&format!("Page 3 of {PAGES}")),
		"the app says which page the host shows"
	);
}
