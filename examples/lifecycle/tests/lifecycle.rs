//! The line at the top says when the Activity is resumed and paused, and the lines under the note when
//! it is started and stopped and what Android last asked the app to free of its memory.

use gpui::native::{HostEvent, HostRequest, NodeId, TestApp};
use gpui_native_wire::Batch;

/// The line at the top, which is the first node after the root.
const STATUS: NodeId = NodeId(1);
/// The line under the note, which says when the Activity is started and stopped.
const STARTS: NodeId = NodeId(3);
/// The line under that, which says what Android last asked the app to free of its memory.
const TRIM: NodeId = NodeId(4);

/// The ops of the batches submitted since the last call, as text.
fn ops(app: &mut TestApp) -> Vec<String> {
	let mut ops = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		ops.extend(batch.ops().map(|op| format!("{op:?}")));
	}
	ops
}

/// The op that shows `text` in `node`.
fn shows(node: NodeId, text: &str) -> String {
	format!("SetProps {{ node: {node:?}, props: [Set(Text({text:?}))] }}")
}

#[test]
fn the_top_line_says_when_the_activity_is_resumed_and_paused() {
	let mut app = TestApp::new();
	app.update(lifecycle::open)
		.expect("the app has no window yet");
	let opened = ops(&mut app);
	assert!(
		opened.contains(&shows(STATUS, "Paused: resumed 0 times, paused 0 times")),
		"{opened:?}"
	);
	app.activity_started(true);
	ops(&mut app);

	app.activity_resumed(true);
	assert_eq!(ops(&mut app), [shows(
		STATUS,
		"Resumed: resumed 1 times, paused 0 times"
	)]);
	app.activity_resumed(false);
	assert_eq!(ops(&mut app), [shows(
		STATUS,
		"Paused: resumed 1 times, paused 1 times"
	)]);
}

#[test]
fn the_lines_under_the_note_say_when_the_activity_is_started_and_stopped_and_what_to_free() {
	let mut app = TestApp::new();
	app.update(lifecycle::open)
		.expect("the app has no window yet");
	let opened = ops(&mut app);
	for shown in [
		shows(STARTS, "Stopped: started 0 times, stopped 0 times"),
		shows(TRIM, "Last memory trim: none"),
	] {
		assert!(opened.contains(&shown), "{shown} in {opened:?}");
	}
	let [HostRequest::OpenStream { request, name, .. }] = &app.take_host_requests()[..] else {
		panic!("the app opens only the stream of memory trims");
	};
	assert_eq!(*name, "gpui.memory_trims");
	let request = *request;

	app.activity_started(true);
	assert_eq!(ops(&mut app), [shows(
		STARTS,
		"Started: started 1 times, stopped 0 times"
	)]);
	app.activity_started(false);
	assert_eq!(ops(&mut app), [shows(
		STARTS,
		"Stopped: started 1 times, stopped 1 times"
	)]);
	app.send(HostEvent::StreamItem {
		request,
		value: r#""ui_hidden""#.to_owned(),
	});
	assert_eq!(ops(&mut app), [shows(TRIM, "Last memory trim: UiHidden")]);
}
