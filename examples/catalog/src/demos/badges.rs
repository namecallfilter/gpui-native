//! Badges on icons: a dot, a count and a count too long to show, and a count that changes.

use gpui::components::{Badge, BadgedBox, Button, IconButton};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};

use crate::ui::Ui;

/// The badged icons: a label, an icon and the badge's text, or none for a dot.
const BADGED: [(&str, Symbol, Option<&str>); 3] = [
	("Updates", symbols::NOTIFICATIONS, None),
	("Mail", symbols::MAIL, Some("8")),
	("Chats", symbols::CHAT, Some("999+")),
];

/// The most unread messages that a badge counts before it shows a plus.
const MOST: u32 = 999;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Badges { unread: 3 }).into()
}

struct Badges {
	unread: u32,
}

impl Badges {
	fn badge(&self) -> Option<Badge> {
		match self.unread {
			0 => None,
			unread if unread > MOST => Some(Badge::new().child(format!("{MOST}+"))),
			unread => Some(Badge::new().child(unread.to_string())),
		}
	}
}

impl Render for Badges {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let badged = BADGED.map(|(label, icon, text)| {
			let badge = text.map_or_else(Badge::new, |text| Badge::new().child(text));
			div()
				.flex()
				.flex_col()
				.items_center()
				.gap_y(px(12.))
				.child(BadgedBox::new(badge, ui.icon(icon)))
				.child(ui.label(label))
		});
		let inbox = IconButton::standard("inbox", "Inbox", symbols::INBOX.svg());
		let inbox = match self.badge() {
			Some(badge) => BadgedBox::new(badge, inbox).into_any_element(),
			None => inbox.into_any_element(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Small and large",
				"A dot says there is something new; a count says how much. Counts past 999 are cut short.",
				div().flex().justify_around().pt(px(8.)).children(badged),
			))
			.child(
				ui.sample(
					"Live count",
					"The badge follows the count, and goes away at zero.",
					div()
						.flex()
						.items_center()
						.justify_between()
						.child(inbox)
						.child(
							div()
								.flex()
								.gap_x(px(8.))
								.child(Button::tonal("one", "+1").on_click(cx.listener(
									|badges, _, _, cx| {
										badges.unread += 1;
										cx.notify();
									},
								)))
								.child(Button::tonal("many", "+500").on_click(cx.listener(
									|badges, _, _, cx| {
										badges.unread += 500;
										cx.notify();
									},
								)))
								.child(Button::text("read", "Clear").on_click(cx.listener(
									|badges, _, _, cx| {
										badges.unread = 0;
										cx.notify();
									},
								))),
						),
				),
			)
	}
}
