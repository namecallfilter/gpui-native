//! The example draws its boxes moved, turned and grown, and a press of the moved box reaches the
//! box and its stage.

use gpui::native::{NodeId, PointerPhase, TestApp};
use gpui_native_wire::Batch;

/// The ops of the batches submitted since the last call, as text.
fn ops(app: &mut TestApp) -> Vec<String> {
	let mut ops = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		ops.extend(batch.ops().map(|op| format!("{op:?}")));
	}
	ops
}

#[test]
fn the_boxes_are_drawn_transformed_and_a_press_of_the_moved_box_reaches_its_stage_too() {
	// The root is node 0, the stage of the moved box node 1, and that box node 2.
	const MOVED: Option<NodeId> = Some(NodeId(2));

	let mut app = TestApp::new();
	app.update(transform::open)
		.expect("the app has no window yet");
	let shown = ops(&mut app);
	for transform in [
		"Set(TranslateX(Fraction(1.0)))",
		"Set(Rotation(45.0))",
		"Set(ScaleX(1.5)), Set(ScaleY(1.5))",
		"Set(TranslateY(Dp(20.0)))",
	] {
		assert!(
			shown.iter().any(|op| op.contains(transform)),
			"a box is drawn with {transform}: {shown:#?}"
		);
	}

	app.pointer(MOVED, PointerPhase::Down, 60., 20.);
	assert!(
		ops(&mut app)
			.iter()
			.any(|op| op.contains("Pressed: box 1, stage 1")),
		"the box and its stage count the press"
	);
}
