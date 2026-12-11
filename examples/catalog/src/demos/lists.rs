//! List items of one, two and three lines, selectable and toggleable items, and items that a swipe
//! dismisses.

use gpui::components::{
	Button, ListItem, SwipeToDismissBox, SwipeToDismissBoxState, SwipeToDismissBoxValue, Switch,
};
use gpui::prelude::*;
use gpui::{AnyView, App, Div, Entity, Window, div, material_symbols as symbols, px};

use crate::ui::Ui;

/// The messages that a swipe archives.
const MESSAGES: [(&str, &str); 4] = [
	("Ali Connors", "Brunch this weekend?"),
	("Sandra Adams", "Paris recommendations"),
	("Trevor Hansen", "Ideas for Heidi's gift"),
	("Britta Holt", "Taco night on Friday"),
];

/// The sizes that the selectable items choose from.
const SIZES: [&str; 3] = ["Compact", "Comfortable", "Spacious"];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx| Lists {
		size: 1,
		wifi: true,
		messages: messages(cx),
	})
	.into()
}

/// A swipe state for each message, with the message's place in [`MESSAGES`].
fn messages(cx: &mut App) -> Vec<(usize, Entity<SwipeToDismissBoxState>)> {
	(0..MESSAGES.len())
		.map(|index| {
			(
				index,
				cx.new(|cx| SwipeToDismissBoxState::new(SwipeToDismissBoxValue::Settled, cx)),
			)
		})
		.collect()
}

struct Lists {
	/// The chosen size, by its place in [`SIZES`].
	size: usize,
	wifi: bool,
	/// The messages not yet archived.
	messages: Vec<(usize, Entity<SwipeToDismissBoxState>)>,
}

impl Lists {
	fn kinds(ui: &Ui) -> Div {
		div()
			.flex()
			.flex_col()
			.mx(px(-20.))
			.child(
				ListItem::new("one", "One line")
					.leading(ui.icon(symbols::PERSON))
					.trailing(ui.icon(symbols::CHEVRON_RIGHT)),
			)
			.child(
				ListItem::new("two", "Two lines")
					.leading(ui.icon(symbols::MAIL))
					.supporting("Supporting text")
					.trailing(ui.caption("9:41")),
			)
			.child(
				ListItem::new("three", "Three lines")
					.overline("Overline")
					.leading(ui.icon(symbols::EVENT))
					.supporting("Supporting text that is long enough to need a second line to fit")
					.trailing(ui.icon(symbols::MORE_VERT)),
			)
	}

	fn swipeable(&self, ui: &Ui, cx: &Context<Self>) -> Div {
		let rows = self.messages.iter().map(|(index, state)| {
			let (name, line) = MESSAGES[*index];
			let index = *index;
			let background = div()
				.size_full()
				.flex()
				.items_center()
				.justify_between()
				.px(px(24.))
				.bg(ui.scheme.tertiary_container)
				.text_color(ui.scheme.on_tertiary_container)
				.child(
					symbols::ARCHIVE
						.svg()
						.size(px(24.))
						.text_color(ui.scheme.on_tertiary_container),
				)
				.child(
					symbols::ARCHIVE
						.svg()
						.size(px(24.))
						.text_color(ui.scheme.on_tertiary_container),
				);
			SwipeToDismissBox::new(("message", index), state)
				.background_content(background)
				.on_dismiss(cx.listener(move |lists, _, _, cx| {
					lists.messages.retain(|(message, _)| *message != index);
					cx.notify();
				}))
				.child(
					div().bg(ui.scheme.surface_container_low).child(
						ListItem::new(("message item", index), name)
							.leading(ui.icon(symbols::ACCOUNT_CIRCLE))
							.supporting(line),
					),
				)
		});
		let archived = MESSAGES.len() - self.messages.len();
		div()
			.flex()
			.flex_col()
			.gap_y(px(12.))
			.child(div().flex().flex_col().mx(px(-20.)).children(rows))
			.when(archived > 0, |column| {
				column.child(
					div()
						.flex()
						.items_center()
						.justify_between()
						.child(ui.status(format!("{archived} archived")))
						.child(
							Button::text("restore", "Restore")
								.icon(symbols::UNARCHIVE.svg())
								.on_click(cx.listener(|lists, _, _, cx| {
									lists.messages = messages(cx);
									cx.notify();
								})),
						),
				)
			})
	}
}

impl Render for Lists {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let sizes = SIZES.iter().enumerate().map(|(index, &size)| {
			ListItem::selectable(("size", index), size, self.size == index)
				.leading(ui.icon(symbols::SORT))
				.when(self.size == index, |item| {
					item.trailing(ui.icon(symbols::CHECK))
				})
				.on_click(cx.listener(move |lists, _, _, cx| {
					lists.size = index;
					cx.notify();
				}))
		});
		let wifi = ListItem::toggleable("wifi", "Wi-Fi", self.wifi)
			.leading(ui.icon(symbols::CLOUD))
			.supporting(if self.wifi {
				"Connected to Home"
			} else {
				"Off"
			})
			.trailing(Switch::new("wifi switch", "Wi-Fi", self.wifi))
			.on_change(cx.listener(|lists, on: &bool, _, cx| {
				lists.wifi = *on;
				cx.notify();
			}));
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Items",
				"One, two or three lines, with leading and trailing content.",
				Self::kinds(&ui),
			))
			.child(
				ui.sample(
					"Selection",
					"Selectable items choose one; a toggleable item switches a setting.",
					div()
						.flex()
						.flex_col()
						.mx(px(-20.))
						.children(sizes)
						.child(wifi),
				),
			)
			.child(ui.sample(
				"Swipe to dismiss",
				"Swipe a message either way to archive it.",
				self.swipeable(&ui, cx),
			))
	}
}
