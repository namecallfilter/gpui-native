//! Radio buttons, each beside the text it is labelled with: a group of three, of which the app
//! selects the one clicked, at first the first, and a disabled one unselected and selected. Two
//! selectable list items under them, of which the one clicked is chosen, show radio buttons that
//! are only drawn. A line under them counts the clicks and says what was clicked last. The five
//! radio buttons are one selectable group, and the list items another in it. A third selectable
//! group, under the line, has nothing in it to select.

use gpui::native::{Accessibility, AccessibleElement};
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div};
use gpui_native_components::{ListItem, RadioButton};

use crate::{Section, labelled};

pub(crate) const SECTION: Section = Section {
	name: "Radio buttons",
	view,
};

/// The labels of the group of radio buttons that the app selects from.
const COLORS: [&str; 3] = ["Red", "Green", "Blue"];

/// The disabled radio buttons, by label, and whether each is selected.
const DISABLED: [(&str, bool); 2] = [
	("Disabled radio button", false),
	("Disabled selected radio button", true),
];

/// The selectable list items' headlines.
const ITEMS: [&str; 2] = ["First item", "Second item"];

/// The label of the selectable group that has nothing in it to select.
const EMPTY: &str = "Nothing to select";

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| RadioButtons {
		color: 0,
		item: 0,
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct RadioButtons {
	/// The radio button selected, by its place in [`COLORS`].
	color: usize,
	/// The list item chosen, by its place in [`ITEMS`].
	item: usize,
	/// How many times the radio buttons and the list items were clicked.
	clicks: u32,
	/// The label of what was clicked last.
	clicked: Option<&'static str>,
}

impl RadioButtons {
	fn click(&mut self, label: &'static str, cx: &mut Context<Self>) {
		self.clicks += 1;
		self.clicked = Some(label);
		cx.notify();
	}
}

impl Render for RadioButtons {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let colors = COLORS.iter().enumerate().map(|(index, &label)| {
			let radio_button = RadioButton::new(label, label, self.color == index).on_click(
				cx.listener(move |buttons, _, _, cx| {
					buttons.color = index;
					buttons.click(label, cx);
				}),
			);
			labelled(radio_button, label)
		});
		let disabled = DISABLED.map(|(label, selected)| {
			let radio_button = RadioButton::new(label, label, selected)
				.on_click(cx.listener(move |buttons, _, _, cx| buttons.click(label, cx)))
				.disabled(true);
			labelled(radio_button, label)
		});
		let items = ITEMS.iter().enumerate().map(|(index, &item)| {
			let selected = self.item == index;
			ListItem::selectable(("item", index), item, selected)
				.trailing(RadioButton::new(
					("item radio button", index),
					item,
					selected,
				))
				.on_click(cx.listener(move |buttons, _, _, cx| {
					buttons.item = index;
					buttons.click(item, cx);
				}))
		});
		let line = match self.clicked {
			Some(label) => format!("Clicks: {}, the last on {label}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.accessibility(Accessibility::selectable_group)
			.children(colors)
			.children(disabled)
			.child(
				div()
					.flex()
					.flex_col()
					.accessibility(Accessibility::selectable_group)
					.children(items),
			)
			.child(line)
			.child(div().accessibility(|a| a.label(EMPTY).selectable_group()))
	}
}
