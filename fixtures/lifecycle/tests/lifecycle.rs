//! The line at the top says when the Activity is resumed and paused, and the lines under the note when
//! it is started and stopped and what Android last asked the app to free of its memory. The note is
//! kept as it changes, and put back as it was kept.

use gpui::native::{HostEvent, HostRequest, NodeId, RequestId, TestApp};
use gpui_native_wire::Batch;

/// The line at the top, which is the first node after the root.
const STATUS: NodeId = NodeId(1);
/// The line that shows the note.
const NOTE: NodeId = NodeId(2);
/// The line under the note, which says when the Activity is started and stopped.
const STARTS: NodeId = NodeId(3);
/// The line under that, which says what Android last asked the app to free of its memory.
const TRIM: NodeId = NodeId(4);
/// The input of the note.
const INPUT: NodeId = NodeId(5);

/// The ops of the batches submitted since the last call, as text.
fn ops(app: &mut TestApp) -> Vec<String> {
	let mut ops = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		ops.extend(batch.ops().map(|op| format!("{op:?}")));
	}
	ops
}

/// Opens the app's window, and returns the request that it made of the host for `name` as it opened.
fn opened_request(app: &mut TestApp, name: &str) -> RequestId {
	app.update(fixture_lifecycle::open)
		.expect("the app has no window yet");
	let requests = app.take_host_requests();
	requests
		.iter()
		.find_map(|request| match request {
			HostRequest::Call {
				request,
				name: called,
				..
			}
			| HostRequest::OpenStream {
				request,
				name: called,
				..
			} if *called == name => Some(*request),
			_ => None,
		})
		.unwrap_or_else(|| panic!("the app asks for {name} as it opens, of {requests:?}"))
}

/// The op that shows `text` in `node`.
fn shows(node: NodeId, text: &str) -> String {
	format!("SetProps {{ node: {node:?}, props: [Set(Text({text:?}))] }}")
}

#[test]
fn the_top_line_says_when_the_activity_is_resumed_and_paused() {
	let mut app = TestApp::new();
	app.update(fixture_lifecycle::open)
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
	let request = opened_request(&mut app, "gpui.memory_trims");
	let opened = ops(&mut app);
	for shown in [
		shows(STARTS, "Stopped: started 0 times, stopped 0 times"),
		shows(TRIM, "Last memory trim: none"),
	] {
		assert!(opened.contains(&shown), "{shown} in {opened:?}");
	}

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

#[test]
fn the_note_is_put_back_as_the_app_kept_it_before_android_killed_its_process() {
	let mut app = TestApp::new();
	let restored = opened_request(&mut app, "gpui.restored_state");
	ops(&mut app);

	app.send(HostEvent::Reply {
		request: restored,
		value: r#""kept""#.to_owned(),
	});
	let shown = ops(&mut app);
	assert!(shown.contains(&shows(NOTE, "Note: kept")), "{shown:?}");
	assert_eq!(
		app.take_host_requests(),
		[],
		"a note put back is kept already"
	);
}

#[test]
fn the_note_is_kept_as_the_user_changes_it() {
	let mut app = TestApp::new();
	let restored = opened_request(&mut app, "gpui.restored_state");
	app.send(HostEvent::Reply {
		request: restored,
		value: "null".to_owned(),
	});

	app.edit_text(INPUT, 1, "a");
	app.edit_text(INPUT, 2, "ab");
	let kept: Vec<String> = app
		.take_host_requests()
		.into_iter()
		.filter_map(|request| match request {
			HostRequest::Call {
				name: "gpui.save_state",
				arguments,
				..
			} => Some(arguments),
			_ => None,
		})
		.collect();
	assert_eq!(kept, [r#"{"state":"a"}"#, r#"{"state":"ab"}"#]);
}
