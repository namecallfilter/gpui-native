//! A list of items: one of one line with a leading icon, one of two lines with trailing text, one
//! of three lines that is clicked, two selectable items of which one is chosen, a toggleable item
//! and a disabled one. A line under them counts the clicks and says which item was clicked last.

use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, ReadGlobal, Window, div, px, svg};
use gpui_native_components::{ListItem, Theme};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "List items",
	view,
};

/// The selectable items' contents.
const SIZES: [&str; 2] = ["Small", "Large"];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| ListItems {
		clicks: 0,
		clicked: None,
		size: 0,
		wifi: false,
	})
	.into()
}

struct ListItems {
	/// How many times the items that are clicked were clicked.
	clicks: u32,
	/// The main content of the item that was clicked last.
	clicked: Option<&'static str>,
	/// The selectable item that is chosen, by its place in [`SIZES`].
	size: usize,
	/// Whether the toggleable item is checked.
	wifi: bool,
}

impl Render for ListItems {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let icon = Theme::global(cx).colors.scheme(window).on_surface_variant;
		let sizes = SIZES.iter().enumerate().map(|(index, size)| {
			ListItem::selectable(("size", index), *size, self.size == index).on_click(cx.listener(
				move |items, _, _, cx| {
					items.size = index;
					cx.notify();
				},
			))
		});
		div()
			.flex()
			.flex_col()
			.child(
				ListItem::new("one", "One line")
					.leading(svg().path("icons/add.svg").size(px(24.)).text_color(icon)),
			)
			.child(
				ListItem::new("two", "Two lines")
					.supporting("Supporting text")
					.trailing("100+"),
			)
			.child(
				ListItem::new("three", "Three lines")
					.overline("Overline")
					.supporting("Supporting text")
					.on_click(cx.listener(count("Three lines"))),
			)
			.children(sizes)
			.child(
				ListItem::toggleable("wifi", "Wi-Fi", self.wifi).on_change(cx.listener(
					|items, checked: &bool, _, cx| {
						items.wifi = *checked;
						cx.notify();
					},
				)),
			)
			.child(
				ListItem::new("disabled", "Disabled")
					.disabled(true)
					.on_click(cx.listener(count("Disabled"))),
			)
			.child(match self.clicked {
				Some(item) => format!("Clicks: {}, the last on {item}", self.clicks),
				None => "Clicks: 0".to_owned(),
			})
	}
}

/// Counts a click on the item whose main content is `item`.
fn count(
	item: &'static str,
) -> impl Fn(&mut ListItems, &ClickEvent, &mut Window, &mut Context<ListItems>) + 'static {
	move |items, _, _, cx| {
		items.clicks += 1;
		items.clicked = Some(item);
		cx.notify();
	}
}
