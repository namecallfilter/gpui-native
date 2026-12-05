//! An animation renders its element again for each frame the host draws, for the time of that
//! frame since the first frame after the render that showed it. The host is asked for each frame
//! in a batch, and tells of it once it has applied that batch.

mod batches;
mod support;

use std::time::Duration;

use batches::batches;
use gpui::native::{AttachmentId, BatchSeq, Environment, HostEvent, NodeId, TestApp};
use gpui::prelude::*;
use gpui::{Animation, AnimationExt, AnyElement, Entity, Window, WindowOptions, div, px};

/// When the host draws the first frame that a test tells of.
const START: Duration = Duration::from_secs(100);

const SECOND: Duration = Duration::from_secs(1);

/// The op that asks the host for a frame, which names the root.
const ASK: &str = "RequestFrame { node: NodeId(0) }";

/// A box, node 1 under the root, that fades in over a second.
fn fading() -> AnyElement {
	div()
		.child(
			dot().with_animation("fade", Animation::new(SECOND), |dot, delta| {
				dot.opacity(delta)
			}),
		)
		.into_any_element()
}

/// The box fading in again and again.
fn pulsing() -> AnyElement {
	div()
		.child(
			dot().with_animation("fade", Animation::new(SECOND).repeat(), |dot, delta| {
				dot.opacity(delta)
			}),
		)
		.into_any_element()
}

/// The box fading in to half over a second, and then the rest of the way over another.
fn fading_twice() -> AnyElement {
	let animations = vec![Animation::new(SECOND), Animation::new(SECOND)];
	div()
		.child(
			dot().with_animations("fade", animations, |dot, index, delta| {
				let before = if index == 0 { 0. } else { 0.5 };
				dot.opacity(before + delta / 2.)
			}),
		)
		.into_any_element()
}

fn empty() -> AnyElement {
	div().into_any_element()
}

fn dot() -> gpui::Div {
	div().size(px(10.))
}

/// The box in a row with the id `a`.
fn in_a() -> AnyElement {
	div()
		.child(div().id("a").child(fading()))
		.into_any_element()
}

/// The box in a row with the id `b`, and after it the one in `a`.
fn in_b_and_a() -> AnyElement {
	div()
		.child(div().id("b").child(fading()))
		.child(div().id("a").child(fading()))
		.into_any_element()
}

/// Reports the batch `seq` applied by the first host.
fn applied(seq: u32) -> HostEvent {
	HostEvent::Applied {
		attachment: AttachmentId(1),
		seq: BatchSeq(seq),
	}
}

fn opened(build: fn() -> AnyElement) -> (TestApp, Entity<support::Screen>) {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, build);
	app.take_batches();
	(app, screen)
}

#[test]
fn a_render_shows_an_animation_at_its_start_and_asks_the_host_for_a_frame() {
	let mut app = TestApp::new();
	support::open(&mut app, fading);
	let shown = batches(&mut app).concat();
	let faded_out = |op: &String| {
		op.starts_with("SetProps { node: NodeId(1),") && op.contains("Set(Opacity(0.0))")
	};
	assert!(
		shown.iter().any(faded_out),
		"the box is shown faded out: {shown:#?}"
	);
	assert_eq!(shown.last().map(String::as_str), Some(ASK), "{shown:#?}");
}

#[test]
fn each_frame_shows_the_animation_as_it_is_that_long_after_the_frame_it_started_at() {
	let (mut app, _screen) = opened(fading);

	app.frame(START);
	assert_eq!(
		batches(&mut app),
		[[ASK]],
		"the animation starts at the first frame, where it is as it was shown"
	);

	app.frame(START + SECOND / 4);
	assert_eq!(batches(&mut app), [[
		"SetProps { node: NodeId(1), props: [Set(Opacity(0.25))] }",
		ASK
	]]);

	app.frame(START + SECOND * 5 / 4);
	assert_eq!(
		batches(&mut app),
		[["SetProps { node: NodeId(1), props: [Reset(Opacity)] }"]],
		"the animation ends at its end and asks for no frame"
	);

	app.frame(START + SECOND * 6 / 4);
	assert_eq!(batches(&mut app), Vec::<Vec<String>>::new());
}

#[test]
fn an_animation_that_repeats_starts_again_where_it_ended() {
	let (mut app, _screen) = opened(pulsing);
	app.frame(START);
	app.take_batches();

	app.frame(START + SECOND * 5 / 4);
	assert_eq!(batches(&mut app), [[
		"SetProps { node: NodeId(1), props: [Set(Opacity(0.25))] }",
		ASK
	]]);
}

#[test]
fn a_chain_of_animations_runs_each_from_the_frame_that_the_one_before_ended_at() {
	let (mut app, _screen) = opened(fading_twice);
	app.frame(START);
	app.take_batches();

	app.frame(START + SECOND / 2);
	assert_eq!(batches(&mut app), [[
		"SetProps { node: NodeId(1), props: [Set(Opacity(0.25))] }",
		ASK
	]]);

	app.frame(START + SECOND * 5 / 4);
	assert_eq!(
		batches(&mut app),
		[[
			"SetProps { node: NodeId(1), props: [Set(Opacity(0.5))] }",
			ASK
		]],
		"the first animation is at its end at the frame that the second starts at"
	);

	app.frame(START + SECOND * 6 / 4);
	assert_eq!(batches(&mut app), [[
		"SetProps { node: NodeId(1), props: [Set(Opacity(0.625))] }",
		ASK
	]]);

	app.frame(START + SECOND * 10 / 4);
	assert_eq!(batches(&mut app), [[
		"SetProps { node: NodeId(1), props: [Reset(Opacity)] }"
	]]);
}

#[test]
fn an_animation_that_a_render_shows_between_frames_starts_at_the_next_frame() {
	let (mut app, screen) = opened(empty);
	app.frame(START);
	app.take_batches();

	support::show(&mut app, &screen, fading);
	app.take_batches();
	app.frame(START + SECOND * 5);
	assert_eq!(
		batches(&mut app),
		[[ASK]],
		"the frame drawn before the render is not where the animation starts"
	);

	app.frame(START + SECOND * 21 / 4);
	assert_eq!(batches(&mut app), [[
		"SetProps { node: NodeId(1), props: [Set(Opacity(0.25))] }",
		ASK
	]]);
}

#[test]
fn an_animation_that_a_render_after_one_for_a_frame_shows_starts_at_the_next_frame() {
	let (mut app, screen) = opened(in_a);
	app.frame(START);
	app.hold_acknowledgements();
	app.frame(START + SECOND / 4);
	support::show(&mut app, &screen, in_b_and_a);
	app.send(applied(3));
	app.send(applied(4));
	app.take_batches();

	app.frame(START + SECOND / 2);
	assert_eq!(
		batches(&mut app),
		[[
			"SetProps { node: NodeId(3), props: [Set(Opacity(0.5))] }",
			ASK
		]],
		"the box in `b` starts at this frame, not at the one the render before was for"
	);
}

#[test]
fn a_view_rendered_again_before_the_frame_it_asked_for_asks_the_host_once() {
	let (mut app, screen) = opened(fading);
	support::show(&mut app, &screen, fading);
	assert_eq!(batches(&mut app), Vec::<Vec<String>>::new());
}

#[test]
fn two_animations_with_one_id_in_elements_with_other_ids_keep_states_of_their_own() {
	let (mut app, screen) = opened(in_a);
	app.frame(START);
	app.frame(START + SECOND / 2);
	app.take_batches();

	support::show(&mut app, &screen, in_b_and_a);
	let shown = batches(&mut app).concat();
	assert!(
		shown.iter().any(|op| op.contains("Set(Opacity(0.0))")),
		"the box in `b` starts its animation: {shown:#?}"
	);

	app.frame(START + SECOND * 3 / 4);
	assert_eq!(
		batches(&mut app),
		[[
			"SetProps { node: NodeId(3), props: [Set(Opacity(0.75))] }",
			ASK
		]],
		"the box in `a` runs on from where it was, and the one in `b` starts at this frame"
	);
}

#[test]
fn an_animation_that_a_render_takes_away_starts_again_when_one_shows_it() {
	let (mut app, screen) = opened(fading);
	app.frame(START);
	app.frame(START + SECOND / 2);
	support::show(&mut app, &screen, empty);
	app.take_batches();

	support::show(&mut app, &screen, fading);
	let shown = batches(&mut app).concat();
	assert!(
		shown.iter().any(|op| op.contains("Set(Opacity(0.0))")),
		"{shown:#?}"
	);
}

#[test]
fn a_host_that_attaches_while_an_animation_runs_is_asked_for_a_frame_and_it_runs_on() {
	let (mut app, _screen) = opened(fading);
	app.frame(START);
	app.frame(START + SECOND / 4);
	app.send(HostEvent::Detached {
		attachment: AttachmentId(1),
	});
	app.send(HostEvent::Attached {
		attachment: AttachmentId(2),
		environment: Environment::default(),
	});
	let shown = batches(&mut app).concat();
	assert_eq!(shown.last().map(String::as_str), Some(ASK), "{shown:#?}");

	app.frame(START + SECOND / 2);
	assert_eq!(batches(&mut app), [[
		"SetProps { node: NodeId(1), props: [Set(Opacity(0.5))] }",
		ASK
	]]);
}

/// A view that asks for a frame when it is clicked, and counts its renders.
struct Asker {
	renders: u32,
}

impl Render for Asker {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		div()
			.id("ask")
			.on_click(|_, window, _| window.request_animation_frame())
	}
}

#[test]
fn a_frame_asked_for_outside_a_render_renders_the_root_view_again() {
	let mut app = TestApp::new();
	let asker = app.update(|cx| {
		let asker = cx.new(|_| Asker { renders: 0 });
		let root = asker.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		asker
	});
	app.take_batches();

	app.click(NodeId(0));
	assert_eq!(batches(&mut app), [[ASK]]);

	app.frame(START);
	assert_eq!(app.update(|cx| asker.read(cx).renders), 2);
}

/// A view that holds another, and counts its renders.
struct Outer {
	renders: u32,
	inner: Entity<Inner>,
}

impl Render for Outer {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		div().child(self.inner.clone())
	}
}

/// A view that asks for each frame, and counts its renders.
struct Inner {
	renders: u32,
}

impl Render for Inner {
	fn render(&mut self, window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		window.request_animation_frame();
		div()
	}
}

#[test]
fn a_frame_renders_again_only_the_views_that_asked_for_it() {
	let mut app = TestApp::new();
	let outer = app.update(|cx| {
		let inner = cx.new(|_| Inner { renders: 0 });
		let outer = cx.new(|_| Outer { renders: 0, inner });
		let root = outer.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		outer
	});
	app.frame(START);
	app.frame(START + SECOND / 60);
	let renders = app.update(|cx| {
		let outer = outer.read(cx);
		(outer.renders, outer.inner.read(cx).renders)
	});
	assert_eq!(renders, (1, 3));
}
