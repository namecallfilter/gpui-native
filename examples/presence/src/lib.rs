//! A row of cards, each of which enters as a render adds it, with no frame from the app: it rises
//! from below where it is laid out by a fraction of its height and fades in, turning from red to its
//! own blue. "Add" adds a
//! card after the others, and "Add and block" adds one and then blocks the app's thread for two
//! seconds. The row holds the five cards added last, and the first card is there from the first
//! render, which runs no entrance. Lines say how many cards have been added and how many times the
//! app has woken from being blocked.
//!
//! Each card has its label, "Card" and its number, by which the example's tests find it, in a
//! color that cannot be seen.

use std::thread;
use std::time::Duration;

use gpui::native::{Animated, CubicBezier, StyledExt, Timing, TransitionElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Result, Stateful, Window, WindowHandle, WindowOptions, div, px,
	relative, rgb, transparent_black, white,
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

/// How wide and tall each card is, in dp.
const SIZE: f32 = 40.;

/// How far below where it is laid out a card's entrance starts it, in dp.
const RISE: f32 = 24.;

/// How long a card takes to enter.
const TWEEN: Duration = Duration::from_secs(1);

/// How long the app's thread is blocked for, after it has sent the render that adds a card.
const BLOCKED: Duration = Duration::from_secs(2);

/// How many of the cards added last the row holds.
const SHOWN: u32 = 5;

/// The app's one screen.
#[derive(Debug)]
pub struct Presence {
	added: u32,
	woken: u32,
}

impl Presence {
	fn add(&mut self, cx: &mut Context<Self>) {
		self.added += 1;
		cx.notify();
	}

	fn wake(&mut self, cx: &mut Context<Self>) {
		self.woken += 1;
		cx.notify();
	}
}

impl Render for Presence {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let first = self.added.saturating_sub(SHOWN - 1).max(1);
		let block = cx.listener(|presence: &mut Self, _, _, cx| {
			presence.add(cx);
			let timers = cx.background_executor().clone();
			cx.spawn(async move |presence, cx| {
				// The render that adds the card reaches the host first.
				timers.timer(Duration::from_millis(50)).await;
				thread::sleep(BLOCKED);
				// Nothing is woken once the window is gone.
				presence.update(cx, Self::wake).ok();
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
			.child(
				div()
					.flex()
					.items_start()
					.gap_x(px(8.))
					.w(px(300.))
					.h(px(SIZE + RISE))
					.bg(rgb(GRAY))
					.children((first..=self.added).map(card)),
			)
			.child(format!("Added: {}", self.added))
			.child(format!("Woken: {}", self.woken))
			.child(
				div()
					.id("add")
					.child("Add")
					.on_click(cx.listener(|presence: &mut Self, _, _, cx| presence.add(cx))),
			)
			.child(div().id("block").child("Add and block").on_click(block))
	}
}

/// The card numbered `number`, which enters from below where it is laid out, faded out and red.
fn card(number: u32) -> Stateful<Div> {
	let tween = Timing::tween(TWEEN, CubicBezier::LINEAR);
	div()
		.id(("card", number))
		.size(px(SIZE))
		.bg(rgb(BLUE))
		.text_color(transparent_black())
		.child(format!("Card {number}"))
		.entrance(|style| {
			style
				.opacity(0.)
				.translate_y(relative(RISE / SIZE))
				.bg(rgb(RED))
		})
		.transition(Animated::Opacity, tween)
		.transition(Animated::Translate, tween)
		.transition(Animated::Background, tween)
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Presence>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Presence { added: 1, woken: 0 })
	})
}
