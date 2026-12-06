//! A row of each kind of card: a filled, an elevated and an outlined card that are not clicked,
//! one of each kind that a tap clicks, and a disabled one of each kind. A card that the app sizes
//! follows, filled with a box in the primary container color that it cuts to its corners, with its
//! text in its middle, and a line under it counts the clicks and says which card was clicked last.

use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, Div, ReadGlobal, Window, div, px};
use gpui_native_components::{Card, Theme};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Cards",
	view,
};

/// The width of each card in the rows, in dp, so that three fit across a phone.
const WIDTH: f32 = 112.;

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Cards {
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct Cards {
	/// How many times the cards were clicked.
	clicks: u32,
	/// The title of the card that was clicked last.
	clicked: Option<&'static str>,
}

impl Render for Cards {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let primary_container = Theme::global(cx).colors.scheme(window).primary_container;
		div()
			.flex()
			.flex_col()
			.items_start()
			.gap_y(px(8.))
			.child(
				row()
					.child(
						Card::filled("filled")
							.w(px(WIDTH))
							.child(content("Filled", "Not clicked")),
					)
					.child(
						Card::elevated("elevated")
							.w(px(WIDTH))
							.child(content("Elevated", "Not clicked")),
					)
					.child(
						Card::outlined("outlined")
							.w(px(WIDTH))
							.child(content("Outlined", "Not clicked")),
					),
			)
			.child(
				row()
					.child(
						Card::filled("clickable-filled")
							.w(px(WIDTH))
							.on_click(cx.listener(count("Clickable filled")))
							.child(content("Clickable filled", "Tap to click")),
					)
					.child(
						Card::elevated("clickable-elevated")
							.w(px(WIDTH))
							.on_click(cx.listener(count("Clickable elevated")))
							.child(content("Clickable elevated", "Tap to click")),
					)
					.child(
						Card::outlined("clickable-outlined")
							.w(px(WIDTH))
							.on_click(cx.listener(count("Clickable outlined")))
							.child(content("Clickable outlined", "Tap to click")),
					),
			)
			.child(
				row()
					.child(
						Card::filled("disabled-filled")
							.w(px(WIDTH))
							.disabled(true)
							.on_click(cx.listener(count("Disabled filled")))
							.child(content("Disabled filled", "Not clicked")),
					)
					.child(
						Card::elevated("disabled-elevated")
							.w(px(WIDTH))
							.disabled(true)
							.on_click(cx.listener(count("Disabled elevated")))
							.child(content("Disabled elevated", "Not clicked")),
					)
					.child(
						Card::outlined("disabled-outlined")
							.w(px(WIDTH))
							.disabled(true)
							.on_click(cx.listener(count("Disabled outlined")))
							.child(content("Disabled outlined", "Not clicked")),
					),
			)
			.child(
				Card::filled("sized").w(px(180.)).h(px(100.)).child(
					div()
						.size_full()
						.bg(primary_container)
						.flex()
						.items_center()
						.justify_center()
						.child(div().child("Sized")),
				),
			)
			.child(match self.clicked {
				Some(card) => format!("Clicks: {}, the last on {card}", self.clicks),
				None => "Clicks: 0".to_owned(),
			})
	}
}

/// A row of cards, which wraps where the screen is too narrow for it.
fn row() -> Div {
	div().flex().flex_wrap().gap(px(8.))
}

/// What a card shows: its `title` over a line of `text`.
fn content(title: &'static str, text: &'static str) -> Div {
	div()
		.p(px(16.))
		.child(div().child(title))
		.child(div().child(text))
}

/// Counts a click on the card titled `card`.
fn count(
	card: &'static str,
) -> impl Fn(&mut Cards, &ClickEvent, &mut Window, &mut Context<Cards>) + 'static {
	move |cards, _, _, cx| {
		cards.clicks += 1;
		cards.clicked = Some(card);
		cx.notify();
	}
}
