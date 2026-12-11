//! A spinner that `with_animation` turns once every two seconds, and a box that it fades in each
//! time "Fade" is clicked. Each frame of either is a render on the app's thread, for the time of a
//! frame that the host drew: "Block" blocks that thread for a second, in which the spinner stands
//! still, and the frame after shows it where the time says. "Stop" takes the spinner away and
//! "Spin" shows it again. A line says how many times the screen has been rendered, which stops
//! once nothing on it moves, and another says the animator duration scale that the app has.
//!
//! The spinner has its label, "Spinner", and the box "Fade box", by which the example's tests find
//! them, in a color that cannot be seen.

use std::thread;
use std::time::Duration;

use gpui::native::{StyledExt, WindowExt};
use gpui::prelude::*;
use gpui::{
	Animation, AnimationExt, App, Application, Result, Window, WindowHandle, WindowOptions, div,
	px, rgb, transparent_black, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const RED: u32 = 0xc0_3030;
const BLUE: u32 = 0x3b_6ea5;

/// How wide and tall the spinner and the box are, in dp.
const SIZE: f32 = 40.;

/// How long the spinner takes to turn once.
const TURN: Duration = Duration::from_secs(2);

/// How long the box takes to fade in.
const FADE: Duration = Duration::from_secs(1);

/// How long "Block" blocks the app's thread for.
const BLOCKED: Duration = Duration::from_secs(1);

/// The app's one screen.
#[derive(Debug)]
pub struct Animations {
	renders: u32,
	fades: u32,
	spinning: bool,
}

impl Render for Animations {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		let spinner = div()
			.size(px(SIZE))
			.bg(rgb(BLUE))
			.text_color(transparent_black())
			.child("Spinner")
			.with_animation("spin", Animation::new(TURN).repeat(), |spinner, delta| {
				spinner.rotate(delta * 360.)
			});
		let faded = div()
			.size(px(SIZE))
			.bg(rgb(RED))
			.text_color(transparent_black())
			.child("Fade box")
			.with_animation(("fade", self.fades), Animation::new(FADE), Styled::opacity);
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.p(px(16.))
			.bg(white())
			.text_xs()
			.child(
				div()
					.flex()
					.gap_x(px(16.))
					.h(px(SIZE))
					.children(self.spinning.then_some(spinner))
					.children((self.fades > 0).then_some(faded)),
			)
			.child(format!("Renders: {}", self.renders))
			.child(div().id("fade").child("Fade").on_click(cx.listener(
				|this: &mut Self, _, _, cx| {
					this.fades += 1;
					cx.notify();
				},
			)))
			.child(
				div()
					.id("block")
					.child("Block")
					.on_click(|_, _, _| thread::sleep(BLOCKED)),
			)
			.child(div().id("stop").child("Stop").on_click(cx.listener(
				|this: &mut Self, _, _, cx| {
					this.spinning = false;
					cx.notify();
				},
			)))
			.child(div().id("spin").child("Spin").on_click(cx.listener(
				|this: &mut Self, _, _, cx| {
					this.spinning = true;
					cx.notify();
				},
			)))
			.child(format!(
				"Duration scale: {}",
				window.animator_duration_scale()
			))
	}
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Animations>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Animations {
			renders: 0,
			fades: 0,
			spinning: true,
		})
	})
}
