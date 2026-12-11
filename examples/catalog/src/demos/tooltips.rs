//! Plain tooltips that name icon buttons, and a rich tooltip with a title and an action.

use gpui::components::{Button, IconButton, PlainTooltip, RichTooltip, TooltipBox, TooltipState};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, Entity, Window, div, px};

use crate::ui::Ui;

/// The icon buttons with plain tooltips: a label and an icon.
const ACTIONS: [(&str, Symbol); 4] = [
	("Add to favorites", symbols::FAVORITE),
	("Share", symbols::SHARE),
	("Download", symbols::DOWNLOAD),
	("Delete", symbols::DELETE),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx| {
		let plain = ACTIONS.map(|_| cx.new(|_| TooltipState::new(false)));
		let rich = cx.new(|_| TooltipState::new(true));
		for state in plain.iter().chain([&rich]) {
			cx.observe(state, |_, _, cx| cx.notify()).detach();
		}
		Tooltips { plain, rich }
	})
	.into()
}

struct Tooltips {
	plain: [Entity<TooltipState>; ACTIONS.len()],
	rich: Entity<TooltipState>,
}

impl Render for Tooltips {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let plain =
			ACTIONS
				.iter()
				.zip(&self.plain)
				.enumerate()
				.map(|(index, (&(label, icon), state))| {
					TooltipBox::new(state, PlainTooltip::new().child(label))
						.child(IconButton::standard(("action", index), label, icon.svg()))
				});
		let learn = Button::text("got it", "Got it").on_click(cx.listener(|tooltips, _, _, cx| {
			tooltips.rich.update(cx, TooltipState::dismiss);
		}));
		let rich = TooltipBox::new(
			&self.rich,
			RichTooltip::new()
				.title("Smart sorting")
				.action(learn)
				.child("Sorts your inbox by what matters most, learned from what you open first."),
		)
		.child(IconButton::outlined(
			"info",
			"About smart sorting",
			symbols::INFO.svg(),
		));
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Plain",
				"Touch and hold an icon button to see what it does.",
				div().flex().justify_around().pt(px(40.)).children(plain),
			))
			.child(ui.sample(
				"Rich",
				"A rich tooltip explains more, and stays until it is dismissed. Touch and hold, or show it here.",
				div()
					.flex()
					.items_center()
					.justify_between()
					.pt(px(40.))
					.child(rich)
					.child(Button::tonal("show", "Show tooltip").on_click(cx.listener(|tooltips, _, _, cx| {
						tooltips.rich.update(cx, TooltipState::show);
					}))),
			))
	}
}
