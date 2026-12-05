//! Boxes that the host moves to each new place and look over time, with no frame from the app: a box
//! that a tween moves across its stage by four times its width as it turns from red to blue, and a
//! box that a spring moves across its stage, overshooting, as it fades in. One button moves both
//! boxes, and another moves them and then blocks the app's thread for two seconds. Lines say where
//! the boxes are going and how many times the app has woken from being blocked.
//!
//! Each box has its label, by which the example's tests find it, in a color that cannot be seen.

use std::thread;
use std::time::Duration;

use gpui::native::{Animated, CubicBezier, StyledExt, Timing, TransitionElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Result, Window, WindowHandle, WindowOptions, div, px, relative, rgb,
	transparent_black, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const GRAY: u32 = 0xdd_dddd;
const RED: u32 = 0xc0_3030;
const BLUE: u32 = 0x3b_6ea5;
const GREEN: u32 = 0x30_a050;

/// How wide and tall each box is, in dp.
const SIZE: f32 = 40.;

/// How far right of its frame each box is drawn once moved, in dp.
const MOVED: f32 = 160.;

/// How long the tweened box takes to move and to change color.
const TWEEN: Duration = Duration::from_secs(1);

/// How long the app's thread is blocked for, after it has sent the render that moves the boxes.
const BLOCKED: Duration = Duration::from_secs(2);

/// The app's one screen.
#[derive(Debug, Default)]
pub struct Transitions {
	moved: bool,
	woken: u32,
}

impl Transitions {
	fn toggle(&mut self, cx: &mut Context<Self>) {
		self.moved = !self.moved;
		cx.notify();
	}

	fn wake(&mut self, cx: &mut Context<Self>) {
		self.woken += 1;
		cx.notify();
	}
}

impl Render for Transitions {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let moved = self.moved;
		let bounce = Timing::spring(16., 0.4);
		let tweened = labelled("Tweened", if moved { BLUE } else { RED })
			.size(px(SIZE))
			.when(moved, |tweened| tweened.translate_x(relative(MOVED / SIZE)))
			.transition(
				Animated::Translate,
				Timing::tween(TWEEN, CubicBezier::LINEAR),
			)
			.transition(
				Animated::Background,
				Timing::tween(TWEEN, CubicBezier::LINEAR),
			);
		let sprung = labelled("Sprung", GREEN)
			.size(px(SIZE))
			.translate_x(px(if moved { MOVED } else { 0. }))
			.opacity(if moved { 1. } else { 0.5 })
			.transition(Animated::Translate, bounce)
			.transition(Animated::Opacity, bounce);
		let block = cx.listener(|transitions: &mut Self, _, _, cx| {
			transitions.toggle(cx);
			let timers = cx.background_executor().clone();
			cx.spawn(async move |transitions, cx| {
				// The render that moves the boxes reaches the host first.
				timers.timer(Duration::from_millis(50)).await;
				thread::sleep(BLOCKED);
				// Nothing is woken once the window is gone.
				transitions.update(cx, Self::wake).ok();
			})
			.detach();
		});
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.p(px(16.))
			.bg(white())
			.text_xs()
			.child(stage().child(tweened))
			.child(stage().child(sprung))
			.child(format!("Moved: {}", if moved { "yes" } else { "no" }))
			.child(format!("Woken: {}", self.woken))
			.child(div().id("move").child("Move").on_click(cx.listener(
				|transitions: &mut Self, _, _, cx| {
					transitions.toggle(cx);
				},
			)))
			.child(div().id("block").child("Move and block").on_click(block))
	}
}

/// A gray area 300 dp wide, which a moved box overshooting stays inside.
fn stage() -> Div {
	div().flex().w(px(300.)).bg(rgb(GRAY))
}

/// A box of `color` with the text `label` in it, drawn in no color.
fn labelled(label: &'static str, color: u32) -> Div {
	div()
		.bg(rgb(color))
		.text_color(transparent_black())
		.child(label)
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Transitions>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Transitions::default())
	})
}
