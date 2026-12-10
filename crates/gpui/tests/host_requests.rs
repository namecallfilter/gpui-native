//! The app calls its own Android code and opens streams of what it tells, through a host that answers
//! in events. A request outlives the host's attachments, and dropping it cancels it.

use std::collections::HashMap;

use gpui::Task;
use gpui::native::{
	AppExt, AttachmentId, Environment, HostError, HostEvent, HostItems, HostMethod, HostRequest,
	HostStream, RequestId, TestApp,
};
use gpui::prelude::*;
use serde::{Deserialize, Serialize};

#[derive(Serialize)]
struct Pick<'a> {
	kind: &'a str,
	limit: u32,
}

#[derive(Debug, PartialEq, Deserialize)]
struct Picked {
	uris: Vec<String>,
}

impl HostMethod for Pick<'_> {
	type Output = Picked;

	const NAME: &'static str = "pick";
}

/// A stream that is opened with no arguments.
#[derive(Serialize)]
struct Levels;

impl HostStream for Levels {
	type Item = u32;

	const NAME: &'static str = "levels";
}

const FIRST: RequestId = RequestId(1);
const SECOND: RequestId = RequestId(2);

/// Has the app call `pick`, which is the first request it makes, and returns what the call returns.
fn pick(app: &mut TestApp) -> Task<Result<Picked, HostError>> {
	let call = app.update(|cx| {
		let call = cx.call_host(&Pick {
			kind: "image",
			limit: 2,
		});
		cx.foreground_executor().spawn(call)
	});
	assert_eq!(app.take_host_requests(), [HostRequest::Call {
		request: FIRST,
		name: "pick",
		arguments: r#"{"kind":"image","limit":2}"#.to_owned(),
	}]);
	call
}

fn reply(request: RequestId, value: &str) -> HostEvent {
	HostEvent::Reply {
		request,
		value: value.to_owned(),
	}
}

fn item(request: RequestId, value: &str) -> HostEvent {
	HostEvent::StreamItem {
		request,
		value: value.to_owned(),
	}
}

#[test]
fn a_call_returns_what_the_host_replies_and_is_then_not_cancelled() {
	let mut app = TestApp::new();
	let call = pick(&mut app);

	app.send(reply(FIRST, r#"{"uris":["content://a"]}"#));

	assert_eq!(
		app.block_on(call),
		Ok(Picked {
			uris: vec!["content://a".to_owned()]
		})
	);
	assert_eq!(app.take_host_requests(), []);
}

#[test]
fn a_call_goes_on_while_one_host_detaches_and_another_attaches() {
	let mut app = TestApp::new();
	let call = pick(&mut app);

	app.send(HostEvent::Detached {
		attachment: AttachmentId(1),
	});
	app.send(HostEvent::Attached {
		attachment: AttachmentId(2),
		environment: Environment::default(),
	});
	assert_eq!(app.take_host_requests(), [], "the call goes on as it was");
	app.send(reply(FIRST, r#"{"uris":[]}"#));

	assert_eq!(app.block_on(call), Ok(Picked { uris: Vec::new() }));
}

#[test]
fn a_call_made_and_answered_while_no_host_is_attached_returns() {
	let mut app = TestApp::new();
	app.send(HostEvent::Detached {
		attachment: AttachmentId(1),
	});
	let call = pick(&mut app);

	app.send(reply(FIRST, r#"{"uris":[]}"#));

	assert_eq!(app.block_on(call), Ok(Picked { uris: Vec::new() }));
}

#[test]
fn a_call_that_is_dropped_is_cancelled_and_what_the_host_still_replies_goes_nowhere() {
	let mut app = TestApp::new();
	let call = pick(&mut app);

	drop(call);
	app.run_until_parked();
	assert_eq!(app.take_host_requests(), [HostRequest::Cancel {
		request: FIRST
	}]);

	app.send(reply(FIRST, r#"{"uris":[]}"#));
	assert_eq!(app.take_host_requests(), []);
}

#[test]
fn a_call_fails_as_the_host_says_or_if_the_reply_is_of_another_type() {
	let mut app = TestApp::new();
	let call = pick(&mut app);
	app.send(HostEvent::RequestFailed {
		request: FIRST,
		error: HostError::NoActivity,
	});
	assert_eq!(app.block_on(call), Err(HostError::NoActivity));

	let mut app = TestApp::new();
	let call = pick(&mut app);
	app.send(reply(FIRST, "null"));
	let error = app.block_on(call).unwrap_err();
	assert!(matches!(error, HostError::Value(_)), "{error:?}");
}

#[test]
fn a_call_whose_arguments_have_no_json_fails_and_does_not_reach_the_host() {
	/// JSON has no object whose keys are lists.
	#[derive(Serialize)]
	struct Keyed(HashMap<Vec<u32>, u32>);

	impl HostMethod for Keyed {
		type Output = ();

		const NAME: &'static str = "keyed";
	}

	let mut app = TestApp::new();
	let call = app.update(|cx| cx.call_host(&Keyed(HashMap::from([(vec![1], 1)]))));

	let error = app.block_on(call).unwrap_err();
	assert!(matches!(error, HostError::Arguments(_)), "{error:?}");
	assert_eq!(app.take_host_requests(), []);
}

/// Has the app open the stream `levels`, which is the first request it makes, and collect its items
/// until it ends.
fn levels(app: &mut TestApp) -> Task<Vec<Result<u32, HostError>>> {
	let collected = app.update(|cx| {
		let mut levels = cx.open_host_stream(&Levels);
		cx.foreground_executor().spawn(async move {
			let mut collected = Vec::new();
			while let Some(level) = levels.next().await {
				collected.push(level);
			}
			collected
		})
	});
	assert_eq!(app.take_host_requests(), [HostRequest::OpenStream {
		request: FIRST,
		name: "levels",
		arguments: "null".to_owned(),
	}]);
	collected
}

#[test]
fn a_stream_gives_every_item_in_order_until_it_ends() {
	let mut app = TestApp::new();
	let collected = levels(&mut app);

	for level in ["3", "3", "5"] {
		app.send(item(FIRST, level));
	}
	app.send(HostEvent::StreamEnded { request: FIRST });

	assert_eq!(app.block_on(collected), [Ok(3), Ok(3), Ok(5)]);
	assert_eq!(
		app.take_host_requests(),
		[],
		"a stream that ended is not cancelled"
	);
}

#[test]
fn a_stream_that_fails_gives_the_error_last_and_goes_on_after_an_item_of_another_type() {
	let mut app = TestApp::new();
	let collected = levels(&mut app);

	app.send(item(FIRST, "-1"));
	app.send(item(FIRST, "5"));
	let failed = HostError::Failed("java.io.IOException".to_owned());
	app.send(HostEvent::RequestFailed {
		request: FIRST,
		error: failed.clone(),
	});

	let collected = app.block_on(collected);
	assert!(
		matches!(&collected[..], [Err(HostError::Value(_)), Ok(5), Err(last)] if *last == failed),
		"{collected:?}"
	);
}

#[test]
fn a_stream_is_closed_with_the_entity_that_holds_it_and_no_other_is() {
	let mut app = TestApp::new();
	let open = |app: &mut TestApp| {
		app.update(|cx| {
			let levels: HostItems<u32> = cx.open_host_stream(&Levels);
			cx.new(|_| levels)
		})
	};
	let dropped = open(&mut app);
	let _kept = open(&mut app);
	assert_eq!(app.take_host_requests().len(), 2);

	app.update(|_| drop(dropped));
	assert_eq!(app.take_host_requests(), [HostRequest::Cancel {
		request: FIRST
	}]);

	app.send(item(FIRST, "3"));
	app.send(HostEvent::StreamEnded { request: SECOND });
	assert_eq!(app.take_host_requests(), []);
}
