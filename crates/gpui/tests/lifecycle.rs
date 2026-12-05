//! The window is resumed while the Activity that shows it is, as its host says, and observers hear
//! of each change.

use std::mem;

use gpui::native::{AttachmentId, ContextExt, Environment, HostEvent, TestApp, WindowExt};
use gpui::prelude::*;
use gpui::{Entity, Subscription, Window, WindowOptions, div};

/// Keeps what the window says of its Activity each time an observer hears of it.
struct Screen {
	heard: Vec<bool>,
	_resumption: Subscription,
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div()
	}
}

fn open(app: &mut TestApp) -> Entity<Screen> {
	app.update(|cx| {
		let mut screen = None;
		cx.open_window(WindowOptions::default(), |window, cx| {
			let entity = cx.new(|cx: &mut Context<Screen>| Screen {
				heard: Vec::new(),
				_resumption: cx.observe_activity_resumption(window, |screen, window, _| {
					screen.heard.push(window.is_activity_resumed());
				}),
			});
			screen = Some(entity.clone());
			entity
		})
		.expect("the app has no window yet");
		screen.expect("`open_window` builds the root view")
	})
}

/// What the observer heard since the last call.
fn heard(app: &mut TestApp, screen: &Entity<Screen>) -> Vec<bool> {
	app.update(|cx| screen.update(cx, |screen, _| mem::take(&mut screen.heard)))
}

#[test]
fn the_window_is_resumed_from_when_the_host_says_so_until_it_is_paused_or_detaches() {
	let mut app = TestApp::new();
	let screen = open(&mut app);

	app.activity_resumed(true);
	app.activity_resumed(true);
	app.activity_resumed(false);
	app.activity_resumed(true);
	app.send(HostEvent::Detached {
		attachment: AttachmentId(1),
	});
	assert_eq!(heard(&mut app, &screen), [true, false, true, false]);
}

#[test]
fn a_window_opened_after_its_activity_was_resumed_is_resumed() {
	let mut app = TestApp::new();
	app.activity_resumed(true);

	let screen = open(&mut app);
	app.send(HostEvent::Detached {
		attachment: AttachmentId(1),
	});
	assert_eq!(heard(&mut app, &screen), [false]);
}

#[test]
fn a_new_host_starts_paused_and_a_host_that_is_gone_resumes_and_pauses_nothing() {
	let mut app = TestApp::new();
	let screen = open(&mut app);
	app.activity_resumed(true);

	app.send(HostEvent::Attached {
		attachment: AttachmentId(2),
		environment: Environment::default(),
	});
	app.send(HostEvent::Resumed {
		attachment: AttachmentId(1),
	});
	assert_eq!(
		heard(&mut app, &screen),
		[true, false],
		"the new host has yet to say that its Activity is resumed"
	);

	app.send(HostEvent::Resumed {
		attachment: AttachmentId(2),
	});
	app.send(HostEvent::Detached {
		attachment: AttachmentId(1),
	});
	assert_eq!(heard(&mut app, &screen), [true]);
}
