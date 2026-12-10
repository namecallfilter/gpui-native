//! The example's buttons move focus through the stops in the order of their indexes: the fields,
//! the drafts that are not locked, and then the mail's own buttons, which are drawn first.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

/// The texts of the batches submitted since the last call, each with its node, and the nodes that
/// the batches focus.
fn changes(app: &mut TestApp) -> (Vec<(NodeId, String)>, Vec<NodeId>) {
	let mut texts = Vec::new();
	let mut focused = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			match op {
				Op::SetProps { node, props } => {
					for change in props {
						if let PropChange::Set(Prop::Text(text)) = change {
							texts.push((node, text.to_owned()));
						}
					}
				}
				Op::Focus { node } => focused.push(node),
				_ => {}
			}
		}
	}
	(texts, focused)
}

#[test]
fn the_buttons_move_focus_through_the_stops() {
	let mut app = TestApp::new();
	app.update(desktop::open)
		.expect("the app has no window yet");
	let (texts, _) = changes(&mut app);
	// A label is the only child of its item, so it is the node after it.
	let item = |label: &str| {
		let found = texts.iter().find(|(_, text)| text == label);
		let (node, _) = found.expect("the screen shows the label");
		NodeId(node.0 - 1)
	};
	let order = [
		"To", "Subject", "Draft 1", "Draft 3", "Draft 4", "Draft 5", "Send", "Discard", "To",
	];
	for label in order {
		app.click(item("Next stop"));
		assert_eq!(changes(&mut app).1, [item(label)], "next, to {label}");
	}
	for label in ["Discard", "Send", "Draft 5"] {
		app.click(item("Previous stop"));
		assert_eq!(changes(&mut app).1, [item(label)], "previous, to {label}");
	}
}
