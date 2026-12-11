//! A player is a stream that the host opens a Media3 player for and closes it with, and its views
//! and methods name it by the id that the plugin gave it.

use std::time::Duration;

use gpui::native::{HostEvent, HostRequest, RequestId, TestApp};
use gpui::prelude::*;
use gpui::{Window, WindowOptions};
use gpui_native_video::{Media, NATIVE_VIEW, Playback, Player};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

const MEDIA: Media<'static> = Media {
	uri: "asset:///quadrants.mp4",
	looping: true,
	playing: false,
};

#[test]
fn a_player_is_open_while_its_playback_is_kept_and_tells_where_it_is() {
	let mut app = TestApp::new();
	let mut playback = app.update(|cx| Player::open(cx, &MEDIA).1);
	assert_eq!(app.take_host_requests(), [HostRequest::OpenStream {
		request: RequestId(1),
		name: "io.github.namecallfilter.gpui.video.playback",
		arguments: r#"{"player":1,"uri":"asset:///quadrants.mp4","looping":true,"playing":false}"#
			.to_owned(),
	}]);

	app.send(HostEvent::StreamItem {
		request: RequestId(1),
		value: r#"{"playing":true,"ended":false,"position_millis":1500}"#.to_owned(),
	});
	let first = app.block_on(async move {
		let first = playback.next().await;
		drop(playback);
		first
	});
	assert_eq!(
		first
			.expect("the stream has not ended")
			.expect("the item is a playback"),
		Playback {
			playing: true,
			ended: false,
			position: Duration::from_millis(1500),
			duration: None,
		}
	);
	assert_eq!(
		app.take_host_requests(),
		[HostRequest::Cancel {
			request: RequestId(1)
		}],
		"the host closes the player as the app drops its playback"
	);
}

#[test]
fn each_player_names_itself_by_its_own_id_in_its_views_and_its_methods() {
	let mut app = TestApp::new();
	let (_first, _second, player) = app.update(|cx| {
		let (_, first) = Player::open(cx, &MEDIA);
		let (player, second) = Player::open(cx, &MEDIA);
		(first, second, player)
	});
	app.take_host_requests();

	let _calls = app.update(|cx| {
		[
			player.set_playing(cx, true),
			player.seek_to(cx, Duration::from_millis(2500)),
			player.set_speed(cx, 1.5),
		]
	});
	let arguments: Vec<_> = app
		.take_host_requests()
		.into_iter()
		.map(|request| match request {
			HostRequest::Call {
				name, arguments, ..
			} => format!("{name} {arguments}"),
			other => panic!("the app made another request: {other:?}"),
		})
		.collect();
	assert_eq!(arguments, [
		r#"io.github.namecallfilter.gpui.video.set_playing {"player":2,"playing":true}"#,
		r#"io.github.namecallfilter.gpui.video.seek_to {"player":2,"millis":2500}"#,
		r#"io.github.namecallfilter.gpui.video.set_speed {"player":2,"speed":1.5}"#,
	]);

	let view = app.update(|cx| {
		cx.open_window(WindowOptions::default(), move |_, cx| {
			cx.new(|_| Shows(player))
		})
	});
	view.expect("the app has no window yet");
	let mut sent = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			if let Op::SetProps { props, .. } = op {
				sent.extend(props.filter_map(|change| match change {
					PropChange::Set(Prop::NativeViewName(name)) => Some(name.to_owned()),
					PropChange::Set(Prop::NativeViewArguments(arguments)) => {
						Some(arguments.to_owned())
					}
					_ => None,
				}));
			}
		}
	}
	assert_eq!(sent, [NATIVE_VIEW, r#"{"player":2}"#]);
}

struct Shows(Player);

impl Render for Shows {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		self.0.view()
	}
}
