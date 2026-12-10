//! A video that the app's own Android code plays in a view that it makes, [`LARGE`] dp wide at the
//! video's ratio or [`SMALL`] dp wide, with buttons under it: one changes its width, one shows a
//! poster in its place, as wide as the video and as high as the poster's view measures, and one
//! frames it with [`FRAME`] dp of padding inside the room it takes. Under them is a caption that the
//! app's Android code also makes, as large as it measures inside its padding, which a keyboard can
//! focus, a line that says whether it has focus, and a button that focuses it.
//!
//! The last buttons play and pause the video, show it in picture-in-picture, where it is alone, and
//! have the app go there as the user leaves it while the video plays. Android's media session tells
//! of the video, which the user can also play, pause and seek with the controls that Android has for
//! that, and the screen stays on while it plays.
//!
//! The example's Android code registers the factories of the views named "player", "poster" and
//! "caption", and the methods and the stream of the player.

use std::time::Duration;

use gpui::native::{
	AppExt, HostItems, HostMethod, HostStream, MediaAction, MediaSession, PlaybackState,
	SafeAreaElement, native_view,
};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, FocusHandle, Result, Task, Window, WindowHandle, WindowOptions,
	div, px, rgb, white,
};
use serde::de::DeserializeOwned;
use serde::{Deserialize, Serialize};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The width of the video while it is large, in dp, which with the padding around it fits a
/// phone screen 320 dp wide.
pub const LARGE: f32 = 240.;
/// The width of the video while it is small, in dp.
pub const SMALL: f32 = 200.;
/// The padding that frames the video, in dp.
pub const FRAME: f32 = 8.;
/// How many times as wide as it is high the video is.
const RATIO: f32 = 16. / 9.;

#[derive(Serialize)]
struct SetPlaying {
	playing: bool,
}

impl HostMethod for SetPlaying {
	type Output = ();

	const NAME: &'static str = "video.set_playing";
}

#[derive(Serialize)]
struct SeekTo {
	millis: u128,
}

impl HostMethod for SeekTo {
	type Output = ();

	const NAME: &'static str = "video.seek_to";
}

/// Opens a stream of what the player does, now and at each change.
#[derive(Serialize)]
struct PlaybackChanges;

#[derive(Clone, Copy, Deserialize)]
struct Playback {
	playing: bool,
	position_millis: u64,
	/// It is not known until the player has read the video.
	duration_millis: Option<u64>,
}

impl HostStream for PlaybackChanges {
	type Item = Playback;

	const NAME: &'static str = "video.playback";
}

/// What the app knows of the player and has it do.
struct Player {
	playing: bool,
	in_picture_in_picture: bool,
	/// Whether the app goes into picture-in-picture as the user leaves it while the video plays.
	pops_out_on_leaving: bool,
	_followed: [Task<()>; 3],
}

/// The app's one screen.
pub struct Video {
	large: bool,
	poster: bool,
	framed: bool,
	/// The handle that the caption's element tracks.
	caption: FocusHandle,
	player: Player,
}

impl Video {
	fn new(cx: &mut Context<Self>) -> Self {
		let playback = cx.open_host_stream(&PlaybackChanges);
		let picture_in_picture = cx.picture_in_picture_changes();
		let actions = cx.media_actions();
		Self {
			large: true,
			poster: false,
			framed: false,
			caption: cx.focus_handle(),
			player: Player {
				playing: false,
				in_picture_in_picture: false,
				pops_out_on_leaving: false,
				_followed: [
					follow(cx, playback, Self::played),
					follow(cx, picture_in_picture, |video, shown, _| {
						video.player.in_picture_in_picture = shown;
					}),
					follow(cx, actions, |_, action, cx| match action {
						MediaAction::Play => tell(cx, &SetPlaying { playing: true }),
						MediaAction::Pause | MediaAction::Stop => {
							tell(cx, &SetPlaying { playing: false });
						}
						MediaAction::SeekTo(position) => tell(cx, &SeekTo {
							millis: position.as_millis(),
						}),
						// There is one video, and its session offers neither.
						MediaAction::SkipToNext | MediaAction::SkipToPrevious | _ => {}
					}),
				],
			},
		}
	}

	fn played(&mut self, playback: Playback, cx: &mut Context<Self>) {
		self.player.playing = playback.playing;
		cx.set_media_session(Some(&MediaSession {
			title: "Quadrants".into(),
			artist: "gpui-native".into(),
			duration: playback.duration_millis.map(Duration::from_millis),
			state: if playback.playing {
				PlaybackState::Playing
			} else {
				PlaybackState::Paused
			},
			position: Duration::from_millis(playback.position_millis),
			..MediaSession::default()
		}));
		cx.set_keep_screen_on(playback.playing);
		self.pop_out_on_leaving(cx);
	}

	fn pop_out_on_leaving(&self, cx: &App) {
		let pops_out = self.player.playing && self.player.pops_out_on_leaving;
		cx.set_picture_in_picture_on_leave(pops_out.then_some(RATIO));
	}

	fn player_buttons(&self, cx: &mut Context<Self>) -> impl IntoElement + use<> {
		let Player {
			playing,
			pops_out_on_leaving,
			..
		} = self.player;
		div()
			.flex()
			.gap_x(px(16.))
			.child(button(
				cx,
				"play",
				if playing { "Pause" } else { "Play" },
				|video, cx| {
					tell(cx, &SetPlaying {
						playing: !video.player.playing,
					});
				},
			))
			.child(button(cx, "pop-out", "Pop out", |_, cx| {
				cx.foreground_executor()
					.spawn(cx.enter_picture_in_picture(RATIO))
					.detach_and_log_err(cx);
			}))
			.child(button(
				cx,
				"on-leaving",
				if pops_out_on_leaving {
					"Stay on leaving"
				} else {
					"Pop out on leaving"
				},
				|video, cx| {
					video.player.pops_out_on_leaving ^= true;
					video.pop_out_on_leaving(cx);
				},
			))
	}
}

/// Has the view do `on_item` with each of `items` until the task is dropped.
fn follow<T: DeserializeOwned + 'static>(
	cx: &mut Context<Video>, mut items: HostItems<T>,
	on_item: fn(&mut Video, T, &mut Context<Video>),
) -> Task<()> {
	cx.spawn(async move |video, cx| {
		while let Some(item) = items.next().await {
			let item = item.expect("the app's Android code gives what the app reads");
			let followed = video.update(cx, |video, cx| {
				on_item(video, item, cx);
				cx.notify();
			});
			if followed.is_err() {
				return;
			}
		}
	})
}

/// Has the app's Android code do `method`.
fn tell(cx: &App, method: &impl HostMethod<Output = ()>) {
	cx.foreground_executor()
		.spawn(cx.call_host(method))
		.detach_and_log_err(cx);
}

impl Render for Video {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let mut video = native_view(if self.poster { "poster" } else { "player" });
		if !self.poster {
			video.style().aspect_ratio = Some(RATIO);
		}
		if self.player.in_picture_in_picture {
			// The video is where it is in the tree on the whole screen, which keeps its Android view.
			return div().size_full().child(div().child(video.w_full()));
		}
		let video = video.w(px(if self.large { LARGE } else { SMALL }));
		let frame = px(if self.framed { FRAME } else { 0. });
		div()
			.flex()
			.flex_col()
			.items_start()
			.gap_y(px(16.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			// The frame is the video's background showing through its padding. The device tests check
			// that a change of padding alone lays the video's view out again, so nothing else may: the
			// video is in a block, which does not measure a view whose size its style decides, and always
			// has its background, as a view's first background asks for a layout.
			.child(div().child(video.p(frame).bg(white())))
			.child(
				div()
					.flex()
					.gap_x(px(16.))
					.child(button(
						cx,
						"resize",
						if self.large { "Shrink" } else { "Grow" },
						|video, _| video.large ^= true,
					))
					.child(button(
						cx,
						"poster",
						if self.poster { "Video" } else { "Poster" },
						|video, _| video.poster ^= true,
					))
					.child(button(
						cx,
						"frame",
						if self.framed { "Unframe" } else { "Frame" },
						|video, _| video.framed ^= true,
					)),
			)
			.child(
				native_view("caption")
					.px(px(16.))
					.py(px(8.))
					.bg(rgb(0x2b_2d31))
					.track_focus(&self.caption),
			)
			.child(if self.caption.is_focused(window) {
				"Caption: focused"
			} else {
				"Caption: not focused"
			})
			.child(
				div()
					.id("focus-caption")
					.p(px(12.))
					.bg(rgb(0x58_65f2))
					.child("Focus caption")
					.on_click(cx.listener(|video: &mut Video, _: &ClickEvent, window, _| {
						video.caption.focus(window);
					})),
			)
			.child(self.player_buttons(cx))
	}
}

/// A button labelled `label` that has the view do `click`.
fn button(
	cx: &mut Context<Video>, id: &'static str, label: &'static str,
	click: fn(&mut Video, &mut Context<Video>),
) -> impl IntoElement + use<> {
	let on_click = cx.listener(move |video: &mut Video, _: &ClickEvent, _, cx| {
		click(video, cx);
		cx.notify();
	});
	div()
		.id(id)
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.child(label)
		.on_click(on_click)
}

/// Opens the app's window, with the video large and neither a poster nor framed.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Video>> {
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(Video::new))
}
