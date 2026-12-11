//! A row of cards, each of which enters as a render adds it and exits as one removes it, with no
//! frame from the app: it rises from below where it is laid out by a fraction of its height and
//! fades in, turning from red to its own blue, and leaves the way it came. "Add" adds a card after
//! the others, and "Add and block" adds one and then blocks the app's thread for two seconds. The
//! row holds the five cards added last, so a card added to a full row has the first one exit.
//! "Undo" takes the last card added away again, which then exits, unless it is the only one. The
//! first card is there from the first render, which runs no entrance. Lines say how many cards have
//! been added and how many times the app has woken from being blocked.
//!
//! Each card has a white stripe along its bottom, inset in a box of its own, which stays as it is
//! in the card as it exits. The box would fade in, but is there at once, since it has no
//! transition. Under each card is its badge, an overlay declared in the card. A badge would fade
//! out as it goes, but goes at once when its card exits, since only the exit of the outermost
//! element runs. "Note" shows a note at the bottom of the window, an overlay that fades out when
//! "Note" hides it.
//!
//! Each card has its label, "Card" and its number, and each badge "Badge" and the number, by which
//! the example's tests find them, in a color that cannot be seen.

use std::thread;
use std::time::Duration;

use gpui::native::{
	AnchorAlign, AnchorSide, Animated, CubicBezier, StyledExt, Timing, TransitionElement, overlay,
};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Application, Div, Result, Stateful, StyleRefinement, Window, WindowHandle,
	WindowOptions, black, div, px, relative, rgb, transparent_black, white,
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

/// How far below where it is laid out a card's entrance starts it, and its exit takes it, in dp.
const RISE: f32 = 24.;

/// How tall the stripe along the bottom of each card is, in dp.
const STRIPE: f32 = 8.;

/// How long a card takes to enter and to exit, and the note to fade out.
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
	noted: bool,
}

impl Presence {
	fn add(&mut self, cx: &mut Context<Self>) {
		self.added += 1;
		cx.notify();
	}

	fn undo(&mut self, cx: &mut Context<Self>) {
		self.added = (self.added - 1).max(1);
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
		let note = cx.listener(|presence: &mut Self, _, _, cx| {
			presence.noted = !presence.noted;
			cx.notify();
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
				div().w(px(300.)).h(px(SIZE + RISE)).bg(rgb(GRAY)).child(
					div()
						.flex()
						.items_start()
						.gap_x(px(8.))
						.h_full()
						.children((first..=self.added).map(card)),
				),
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
			.child(div().id("note").child("Note").on_click(note))
			.children(self.noted.then(note_overlay))
			.child(
				div()
					.id("undo")
					.child("Undo")
					.on_click(cx.listener(|presence: &mut Self, _, _, cx| presence.undo(cx))),
			)
	}
}

/// The card numbered `number`, which enters from below where it is laid out, faded out and red, and
/// exits there, with its badge under it.
fn card(number: u32) -> Stateful<Div> {
	let tween = Timing::tween(TWEEN, CubicBezier::LINEAR);
	let away = |style: StyleRefinement| {
		style
			.opacity(0.)
			.translate_y(relative(RISE / SIZE))
			.bg(rgb(RED))
	};
	div()
		.id(("card", number))
		.size(px(SIZE))
		.bg(rgb(BLUE))
		.text_color(transparent_black())
		.child(format!("Card {number}"))
		.child(
			div()
				.absolute()
				.left(px(0.))
				.bottom(px(0.))
				.w(px(SIZE))
				.h(px(STRIPE))
				.p(px(2.))
				.child(div().size_full().bg(white()))
				.entrance(|style| style.opacity(0.)),
		)
		.child(
			overlay()
				.anchor(AnchorSide::Bottom, AnchorAlign::Start)
				.child(
					div()
						.size(px(8.))
						.bg(black())
						.text_color(transparent_black())
						.child(format!("Badge {number}")),
				)
				.exit(|style| style.opacity(0.))
				.transition(Animated::Opacity, tween),
		)
		.entrance(away)
		.exit(away)
		.transition(Animated::Opacity, tween)
		.transition(Animated::Translate, tween)
		.transition(Animated::Background, tween)
}

/// The note at the bottom of the window, which fades out as it goes.
fn note_overlay() -> AnyElement {
	overlay()
		.flex()
		.flex_col()
		.justify_end()
		.p(px(16.))
		.child(
			div()
				.p(px(12.))
				.bg(black())
				.text_color(white())
				.child("A note"),
		)
		.exit(|style| style.opacity(0.))
		.transition(Animated::Opacity, Timing::tween(TWEEN, CubicBezier::LINEAR))
		.into_any_element()
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Presence>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Presence {
			added: 1,
			woken: 0,
			noted: false,
		})
	})
}
