//! The example's buttons change the count the host is shown, and it is shown what clicked them.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

/// The texts set by the batches submitted since the last call.
fn texts(app: &mut TestApp) -> Vec<String> {
	let mut texts = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			let Op::SetProps { props, .. } = op else {
				continue;
			};
			for change in props {
				if let PropChange::Set(Prop::Text(text)) = change {
					texts.push(text.to_owned());
				}
			}
		}
	}
	texts
}

#[test]
fn the_buttons_add_one_to_the_count_and_reset_it() {
	// The root is node 0 and the count is nodes 1 and 2. Each button is followed by its label.
	const ADD_ONE: NodeId = NodeId(3);
	const RESET: NodeId = NodeId(6);

	let mut app = TestApp::new();
	app.update(counter::open)
		.expect("the app has no window yet");
	assert_eq!(texts(&mut app), [
		"Count: 0",
		"Add one",
		"Reset",
		"Last click: none"
	]);

	app.click(ADD_ONE);
	app.click(ADD_ONE);
	assert_eq!(texts(&mut app), [
		"Count: 1",
		"Last click: touch",
		"Count: 2"
	]);

	app.click(RESET);
	assert_eq!(texts(&mut app), ["Count: 0"]);
}
