//! The example's lines say what came of its requests and which link opened it last. The test answers
//! in the place of Android.

use gpui::native::{HostEvent, HostRequest, NodeId, RequestId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

// The root is node 0, each line is a node, and each button a node with its label after it.
const LINK: NodeId = NodeId(1);
const CONTACTS: NodeId = NodeId(2);
const ASK: NodeId = NodeId(3);
const PHOTOS: NodeId = NodeId(5);
const PICK_PHOTOS: NodeId = NodeId(6);
const SHARE: NodeId = NodeId(12);

/// The last text that the batches submitted since the last call give `line`.
fn text(app: &mut TestApp, line: NodeId) -> Option<String> {
	let mut text = None;
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			let Op::SetProps { node, props } = op else {
				continue;
			};
			for change in props {
				if let PropChange::Set(Prop::Text(set)) = change
					&& node == line
				{
					text = Some(set.to_owned());
				}
			}
		}
	}
	text
}

/// Clicks `button`, and returns the call that makes, with its arguments.
fn call(app: &mut TestApp, button: NodeId) -> (RequestId, String) {
	app.click(button);
	let requests = app.take_host_requests();
	let [
		HostRequest::Call {
			request, arguments, ..
		},
	] = &requests[..]
	else {
		panic!("the button makes one call, not {requests:?}");
	};
	(*request, arguments.clone())
}

fn reply(request: RequestId, value: &str) -> HostEvent {
	HostEvent::Reply {
		request,
		value: value.to_owned(),
	}
}

/// The app with its window open, and its requests for the permission and for the intents.
fn opened() -> (TestApp, RequestId, RequestId) {
	let mut app = TestApp::new();
	app.update(intents::open)
		.expect("the app has no window yet");
	let requests = app.take_host_requests();
	let [
		HostRequest::Call { request: check, .. },
		HostRequest::OpenStream {
			request: intents, ..
		},
	] = &requests[..]
	else {
		panic!("the app checks the permission and opens the intents, not {requests:?}");
	};
	(app, *check, *intents)
}

#[test]
fn the_contacts_line_says_what_the_permission_is_at_first_and_once_asked_for() {
	let (mut app, check, _) = opened();
	let status = |status: &str| format!(r#"{{"{}":"{status}"}}"#, intents::CONTACTS);
	app.send(reply(check, &status("show_rationale")));
	assert_eq!(
		text(&mut app, CONTACTS).as_deref(),
		Some("Contacts: denied, and to be explained")
	);

	let (ask, _) = call(&mut app, ASK);
	app.send(reply(ask, &status("granted")));
	assert_eq!(
		text(&mut app, CONTACTS).as_deref(),
		Some("Contacts: granted")
	);
}

#[test]
fn the_link_line_follows_the_intents_that_have_a_link() {
	let (mut app, _, intents) = opened();
	for (value, shown) in [
		(
			r#"{"action":"VIEW","data":"gpui-intents://a"}"#,
			Some("Link 1: gpui-intents://a"),
		),
		(r#"{"action":"MAIN","data":null}"#, None),
		(
			r#"{"action":"VIEW","data":"gpui-intents://b"}"#,
			Some("Link 2: gpui-intents://b"),
		),
	] {
		app.take_batches();
		app.send(HostEvent::StreamItem {
			request: intents,
			value: value.to_owned(),
		});
		assert_eq!(text(&mut app, LINK).as_deref(), shown);
	}
}

#[test]
fn the_photos_that_were_picked_are_shared_and_a_text_if_none_were() {
	let (mut app, ..) = opened();
	let (_, shared) = call(&mut app, SHARE);
	assert_eq!(shared, r#"{"text":"Shared from gpui-native"}"#);

	let (pick, _) = call(&mut app, PICK_PHOTOS);
	app.send(reply(pick, r#"["content://a","content://b"]"#));
	assert_eq!(text(&mut app, PHOTOS).as_deref(), Some("Photos: 2 picked"));
	let (_, shared) = call(&mut app, SHARE);
	assert_eq!(
		shared,
		r#"{"files":{"uris":["content://a","content://b"],"mime_type":"image/*"}}"#
	);
}
