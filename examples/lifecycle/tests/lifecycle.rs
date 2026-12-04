//! The line at the top says when the Activity is resumed and paused.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::Batch;

/// The line at the top, which is the first node after the root.
const STATUS: NodeId = NodeId(1);

/// The ops of the batches submitted since the last call, as text.
fn ops(app: &mut TestApp) -> Vec<String> {
	let mut ops = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		ops.extend(batch.ops().map(|op| format!("{op:?}")));
	}
	ops
}

fn status(text: &str) -> String {
	format!("SetProps {{ node: {STATUS:?}, props: [Set(Text({text:?}))] }}")
}

#[test]
fn the_top_line_says_when_the_activity_is_resumed_and_paused() {
	let mut app = TestApp::new();
	app.update(lifecycle::open)
		.expect("the app has no window yet");
	let opened = ops(&mut app);
	assert!(
		opened.contains(&status("Paused: resumed 0 times, paused 0 times")),
		"{opened:?}"
	);

	app.activity_resumed(true);
	assert_eq!(ops(&mut app), [status(
		"Resumed: resumed 1 times, paused 0 times"
	)]);
	app.activity_resumed(false);
	assert_eq!(ops(&mut app), [status(
		"Paused: resumed 1 times, paused 1 times"
	)]);
}
