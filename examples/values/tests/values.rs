//! One value drives the scrim and the panel, and a click on "Half" sends only the value's number,
//! with no render. The spinner turns on a looping value that the app observes.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::Batch;

// The root is node 0, the stage, the scrim and the panel follow, each with its label after it, then
// the line that counts renders, and then the buttons, each with its label after it.
const PANEL: NodeId = NodeId(4);
const HALF: NodeId = NodeId(9);

fn ops(app: &mut TestApp) -> Vec<String> {
	let mut ops = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		ops.extend(batch.ops().map(|op| format!("{op:?}")));
	}
	ops
}

#[test]
fn the_scrim_and_the_panel_follow_one_value_that_a_click_moves_without_a_render() {
	let mut app = TestApp::new();
	app.update(values::open).expect("the app has no window yet");
	let shown = ops(&mut app);
	assert_eq!(
		shown[0], "CreateValue { value: ValueId(0), number: 0.0, source: Free }",
		"{shown:#?}"
	);
	let bound = |node: u32| {
		let prefix = format!("SetProps {{ node: NodeId({node}),");
		shown
			.iter()
			.find(|op| op.starts_with(&prefix))
			.expect("the node is given its props")
			.matches("Bind(Binding { value: ValueId(0)")
			.count()
	};
	assert_eq!(bound(2), 1, "the scrim's opacity follows the value");
	assert_eq!(
		bound(PANEL.0),
		3,
		"the panel's translation, background and visibility follow it"
	);

	for op in [
		"CreateValue { value: ValueId(1), number: 0.0, source: Looping { period: 1000.0, repeat: \
		 Restart } }",
		"ObserveValue { value: ValueId(1), observed: true }",
	] {
		assert!(shown.iter().any(|shown| shown == op), "{shown:#?}");
	}

	app.click(HALF);
	assert_eq!(ops(&mut app), [
		"SetValue { value: ValueId(0), number: 0.5 }"
	]);
}
