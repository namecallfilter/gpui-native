//! The example's canvases have transitions of their drawings, and a click on "Star" sends the
//! shape's canvas only its new drawing.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::Batch;

// The root is node 0, and the shape's canvas node 1. The box and its canvas follow, then the line
// that counts how often the app has woken, and then the "Turn", "Block", "Star", "Stretch" and
// "Snap" buttons, each with its label.
const SHAPE: NodeId = NodeId(1);
const STAR: NodeId = NodeId(9);

fn ops(app: &mut TestApp) -> Vec<String> {
	let mut ops = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		ops.extend(batch.ops().map(|op| format!("{op:?}")));
	}
	ops
}

#[test]
fn the_canvases_move_their_drawings_and_the_app_sends_only_the_new_one() {
	let mut app = TestApp::new();
	app.update(shapes::open).expect("the app has no window yet");
	let shown = ops(&mut app);
	let transition = "Set(Transitions([Transition { prop: DisplayList, timing: Timing { kind: \
	                  Tween, duration: 2000.0, x1: 0.0, y1: 0.0, x2: 1.0, y2: 1.0, stiffness: 0.0, \
	                  damping_ratio: 0.0 } }]))";
	assert_eq!(
		shown.iter().filter(|op| op.contains(transition)).count(),
		2,
		"each canvas moves its drawing: {shown:#?}"
	);

	app.click(STAR);
	let starred = ops(&mut app);
	assert_eq!(starred.len(), 1, "{starred:#?}");
	assert!(
		starred[0].starts_with(&format!(
			"SetProps {{ node: {SHAPE:?}, props: [Set(DisplayList(DisplayList {{ width: 100.0, \
			 height: 100.0, commands: [Fill {{ rule: EvenOdd, paint: Solid(Rgba(0xffcc00ff))"
		)),
		"{starred:#?}"
	);
}
