//! The example's boxes have their transitions, and a click on "Move" gives them only their targets.
//! The tweened box is moved by a fraction of its width.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::Batch;

// The root is node 0, each box is in its stage after it, the two lines follow, and then the
// "Move" button, its label in a node of its own.
const MOVE: NodeId = NodeId(9);

fn ops(app: &mut TestApp) -> Vec<String> {
	let mut ops = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		ops.extend(batch.ops().map(|op| format!("{op:?}")));
	}
	ops
}

#[test]
fn the_boxes_move_with_their_transitions_and_the_app_sends_only_where_they_go() {
	let mut app = TestApp::new();
	app.update(transition::open)
		.expect("the app has no window yet");
	let shown = ops(&mut app);
	for transition in [
		"Transition { prop: TranslateX, kind: Tween, duration: 1000.0",
		"Transition { prop: Background, kind: Tween, duration: 1000.0",
		"Transition { prop: Opacity, kind: Spring, duration: 0.0, x1: 0.0, y1: 0.0, x2: 0.0, y2: \
		 0.0, stiffness: 16.0, damping_ratio: 0.4 }",
	] {
		assert!(
			shown.iter().any(|op| op.contains(transition)),
			"a box moves with {transition}: {shown:#?}"
		);
	}

	app.click(MOVE);
	let moved = ops(&mut app);
	for target in [
		"Set(TranslateX(Fraction(4.0)))",
		"Set(TranslateX(Dp(160.0)))",
	] {
		assert!(
			moved.iter().any(|op| op.contains(target)),
			"a box is given where it goes, {target}: {moved:#?}"
		);
	}
	assert!(
		moved.iter().all(|op| !op.contains("Transitions")),
		"the boxes keep their transitions: {moved:#?}"
	);
}
