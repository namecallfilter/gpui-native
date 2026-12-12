//! The app asks the host for picture-in-picture, tells it what it plays, and is told of changes to the
//! one and of what the user asks of the other. The host registers the methods and the streams by these
//! names, reads these arguments and gives these items.

use std::cell::RefCell;
use std::rc::Rc;
use std::time::Duration;

use gpui::App;
use gpui::native::{
	AppExt, HostEvent, HostRequest, MediaAction, MediaSession, PlaybackState, TestApp,
};

/// What `ask` asks the host for, by name and with its arguments.
fn asked(ask: impl FnOnce(&App)) -> Vec<(&'static str, String)> {
	let mut app = TestApp::new();
	app.update(|cx| ask(cx));
	app.take_host_requests()
		.into_iter()
		.map(|request| match request {
			HostRequest::Call {
				name, arguments, ..
			} => (name, arguments),
			HostRequest::OpenStream { .. }
			| HostRequest::Cancel { .. }
			| HostRequest::Reply { .. }
			| HostRequest::Fail { .. } => {
				panic!("the host is asked for calls that go on, not {request:?}")
			}
		})
		.collect()
}

#[test]
fn the_host_is_asked_to_enter_picture_in_picture_on_leaving_or_not() {
	assert_eq!(
		asked(|cx| {
			cx.set_picture_in_picture_on_leave(Some(1.5));
			cx.set_picture_in_picture_on_leave(None);
		}),
		[
			(
				"gpui.set_picture_in_picture_on_leave",
				r#"{"aspect_ratio":1.5}"#.to_owned()
			),
			(
				"gpui.set_picture_in_picture_on_leave",
				r#"{"aspect_ratio":null}"#.to_owned()
			),
		]
	);
}

#[test]
fn entering_picture_in_picture_returns_whether_android_took_the_app_there() {
	let mut app = TestApp::new();
	let entered = Rc::new(RefCell::new(None));
	app.update(|cx| {
		let call = cx.enter_picture_in_picture(1.5);
		let entered = Rc::clone(&entered);
		cx.spawn(async move |_| *entered.borrow_mut() = Some(call.await))
			.detach();
	});
	let requests = app.take_host_requests();
	let [
		HostRequest::Call {
			request,
			name: "gpui.enter_picture_in_picture",
			arguments,
		},
	] = &requests[..]
	else {
		panic!("the host is asked for picture-in-picture, not {requests:?}");
	};
	assert_eq!(arguments, r#"{"aspect_ratio":1.5}"#);

	app.send(HostEvent::Reply {
		request: *request,
		value: "false".to_owned(),
	});

	assert_eq!(*entered.borrow(), Some(Ok(false)));
}

#[test]
fn the_host_is_told_of_the_media_that_plays_and_of_its_end() {
	let film = MediaSession {
		title: "Film".into(),
		artist: "Studio".into(),
		duration: Some(Duration::from_secs(90)),
		state: PlaybackState::Playing,
		position: Duration::from_millis(1_500),
		speed: 2.,
		has_next: true,
		has_previous: false,
	};
	assert_eq!(
		asked(|cx| {
			cx.set_media_session(Some(&film));
			cx.set_media_session(Some(&MediaSession::default()));
			cx.set_media_session(None);
		}),
		[
			concat!(
				r#"{"session":{"title":"Film","artist":"Studio","duration":{"secs":90,"nanos":0},"#,
				r#""state":"playing","position":{"secs":1,"nanos":500000000},"speed":2.0,"#,
				r#""has_next":true,"has_previous":false}}"#
			),
			concat!(
				r#"{"session":{"title":"","artist":"","duration":null,"#,
				r#""state":"paused","position":{"secs":0,"nanos":0},"speed":1.0,"#,
				r#""has_next":false,"has_previous":false}}"#
			),
			r#"{"session":null}"#,
		]
		.map(|arguments| ("gpui.set_media_session", arguments.to_owned()))
	);
}

#[test]
fn the_app_is_told_what_the_user_asks_of_the_media() {
	let mut app = TestApp::new();
	let actions = Rc::new(RefCell::new(Vec::new()));
	app.update(|cx| {
		let mut items = cx.media_actions();
		let actions = Rc::clone(&actions);
		cx.spawn(async move |_| {
			while let Some(action) = items.next().await {
				actions
					.borrow_mut()
					.push(action.expect("the host gives actions"));
			}
		})
		.detach();
	});
	let requests = app.take_host_requests();
	let [
		HostRequest::OpenStream {
			request,
			name: "gpui.media_actions",
			..
		},
	] = requests[..]
	else {
		panic!("the host is asked for the actions, not {requests:?}");
	};

	for value in [
		r#""play""#,
		r#""pause""#,
		r#""stop""#,
		r#""skip_to_next""#,
		r#""skip_to_previous""#,
		r#"{"seek_to":{"secs":2,"nanos":250000000}}"#,
	] {
		app.send(HostEvent::StreamItem {
			request,
			value: value.to_owned(),
		});
	}

	assert_eq!(*actions.borrow(), [
		MediaAction::Play,
		MediaAction::Pause,
		MediaAction::Stop,
		MediaAction::SkipToNext,
		MediaAction::SkipToPrevious,
		MediaAction::SeekTo(Duration::from_millis(2_250)),
	]);
}
