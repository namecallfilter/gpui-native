//! Horizontal dividers between items of a list, and vertical ones between figures in a row.

use gpui::components::{Divider, ListItem, TypeStyleExt};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};

use crate::ui::Ui;

/// The list's items.
const ITEMS: [(&str, &str, Symbol); 3] = [
	("Wi-Fi", "Home network", symbols::CLOUD),
	("Bluetooth", "2 devices connected", symbols::SYNC),
	("Location", "On, for 3 apps", symbols::LOCATION_ON),
];

/// The figures of the row.
const FIGURES: [(&str, &str); 3] = [("2.4k", "Followers"), ("318", "Posts"), ("96%", "Replies")];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Dividers).into()
}

struct Dividers;

impl Render for Dividers {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let mut list = div().flex().flex_col().mx(px(-20.));
		for (index, (title, line, icon)) in ITEMS.into_iter().enumerate() {
			if index > 0 {
				list = list.child(div().px(px(16.)).child(Divider::horizontal()));
			}
			list = list.child(
				ListItem::new(title, title)
					.leading(ui.icon(icon))
					.supporting(line),
			);
		}
		let mut figures = div().flex().items_center().justify_around().h(px(64.));
		for (index, (figure, name)) in FIGURES.into_iter().enumerate() {
			if index > 0 {
				figures = figures.child(Divider::vertical().h(px(40.)));
			}
			figures = figures.child(
				div()
					.flex()
					.flex_col()
					.items_center()
					.child(
						div()
							.type_style(ui.type_scale.headline_small_emphasized)
							.child(figure),
					)
					.child(ui.caption(name)),
			);
		}
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Horizontal",
				"Inset dividers separate the items of a list.",
				list,
			))
			.child(ui.sample(
				"Vertical",
				"Vertical dividers separate content side by side.",
				figures,
			))
	}
}
