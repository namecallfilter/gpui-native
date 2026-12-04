//! The example's log is aligned to its bottom, and its buttons bring older messages before the
//! rest, send one after them and start the log over.

use chat::{OLDER, START};
use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

// The root is node 0. Before the list come a text in an element, and an element of four buttons
// with a text each.
const OLDER_BUTTON: NodeId = NodeId(4);
const SEND_BUTTON: NodeId = NodeId(6);
const RESET_BUTTON: NodeId = NodeId(10);
const LIST: NodeId = NodeId(12);

/// What the batches submitted since the last call did: the texts they set, the end they aligned
/// the list to, the splices of the list and how many rows they gave the host.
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
							PropChange::Set(Prop::ListAlignment(alignment)) => {
								changes.push(format!("aligned to its {alignment:?}"));
							}
							_ => {}
						}
					}
				}
				Op::ListSplice {
					start,
					removed,
					inserted,
					..
				} => changes.push(format!("{removed} rows out and {inserted} in at {start}")),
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
fn the_log_is_aligned_to_its_bottom_and_gets_messages_before_and_after_the_ones_it_has() {
	let mut app = TestApp::new();
	app.update(chat::open).expect("the app has no window yet");
	assert_eq!(changes(&mut app), [
		format!("{START} messages"),
		"Older".to_owned(),
		"Send".to_owned(),
		"Stream".to_owned(),
		"Reset".to_owned(),
		"aligned to its Bottom".to_owned(),
		format!("0 rows out and {START} in at 0"),
	]);

	app.click(OLDER_BUTTON);
	assert_eq!(changes(&mut app), [
		format!("{} messages", START + OLDER),
		format!("0 rows out and {OLDER} in at 0"),
	]);

	let first = u32::try_from(OLDER).expect("a handful of messages");
	app.list_range(LIST, 2, first - 1..first + 1);
	assert_eq!(changes(&mut app), [
		"Earlier message 1".to_owned(),
		"Message 0".to_owned(),
		format!("2 rows from {}", OLDER - 1),
	]);

	app.click(SEND_BUTTON);
	assert_eq!(changes(&mut app), [
		format!("{} messages", START + OLDER + 1),
		format!("0 rows out and 1 in at {}", START + OLDER),
	]);
}

#[test]
fn the_log_starts_over_with_the_messages_it_started_with() {
	let mut app = TestApp::new();
	app.update(chat::open).expect("the app has no window yet");
	app.click(OLDER_BUTTON);
	app.take_batches();

	app.click(RESET_BUTTON);
	assert_eq!(changes(&mut app), [
		format!("{START} messages"),
		format!("{} rows out and {START} in at 0", START + OLDER),
	]);

	app.list_range(LIST, 3, 0..1);
	assert_eq!(changes(&mut app), ["Message 0", "1 rows from 0"]);
}
