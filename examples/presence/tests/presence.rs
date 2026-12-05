//! A card in the first render has no entrance, and a click on "Add" adds one whose entrance starts
//! it faded out, below where it is laid out and red.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::Batch;

// The root is node 0 and the row of cards node 1, with the first card and its label. Two lines
// follow, and then the "Add" button.
const ADD: NodeId = NodeId(6);

fn ops(app: &mut TestApp) -> Vec<String> {
	let mut ops = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		ops.extend(batch.ops().map(|op| format!("{op:?}")));
	}
	ops
}

#[test]
fn only_a_card_that_a_render_adds_enters() {
	let mut app = TestApp::new();
	app.update(presence::open)
		.expect("the app has no window yet");
	let shown = ops(&mut app);
	assert!(
		shown.iter().all(|op| !op.starts_with("Enter")),
		"the first card is there from the first render: {shown:#?}"
	);

	app.click(ADD);
	let added = ops(&mut app);
	let entrance = "Enter { node: NodeId(10), from: [Background(Rgba(0xc03030ff)), Opacity(0.0), \
	                TranslateY(Fraction(0.6))] }";
	assert!(
		added.iter().any(|op| op == entrance),
		"the added card enters: {added:#?}"
	);
	assert_eq!(
		added.iter().filter(|op| op.starts_with("Enter")).count(),
		1,
		"the first card does not enter again: {added:#?}"
	);
}
