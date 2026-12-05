//! Checkboxes, each beside the text it is labelled with: one that starts unchecked and one that
//! starts checked, which the app checks and unchecks, and a disabled one unchecked and checked. A
//! toggleable list item under them shows a checkbox that is only drawn. A line under it counts the
//! changes and says what was changed last, and to what.

use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};
use gpui_native_components::{Checkbox, ListItem};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Checkboxes",
	view,
};

/// The checkboxes that the app checks and unchecks, by label, and whether each starts checked.
const CHANGED: [(&str, bool); 2] = [("Checkbox", false), ("Checked checkbox", true)];

/// The disabled checkboxes, by label, and whether each is checked.
const DISABLED: [(&str, bool); 2] = [
	("Disabled checkbox", false),
	("Disabled checked checkbox", true),
];

/// The toggleable list item's headline.
const ITEM: &str = "Item with a checkbox";

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Checkboxes {
		checked: CHANGED.map(|(_, checked)| checked),
		item: false,
		changes: 0,
		changed: None,
	})
	.into()
}

struct Checkboxes {
	/// Whether each of [`CHANGED`] is checked.
	checked: [bool; 2],
	/// Whether the list item is checked.
	item: bool,
	/// How many times the checkboxes and the list item were changed.
	changes: u32,
	/// The label of what was changed last, and whether it was checked.
	changed: Option<(&'static str, bool)>,
}

impl Checkboxes {
	fn change(&mut self, label: &'static str, checked: bool, cx: &mut Context<Self>) {
		self.changes += 1;
		self.changed = Some((label, checked));
		cx.notify();
	}
}

impl Render for Checkboxes {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let row = |checkbox: Checkbox, label: &'static str| {
			div()
				.flex()
				.items_center()
				.gap_x(px(8.))
				.child(checkbox)
				.child(label)
		};
		let changed = CHANGED.iter().enumerate().map(|(index, &(label, _))| {
			let checkbox = Checkbox::new(label, label, self.checked[index]).on_change(cx.listener(
				move |checkboxes, checked: &bool, _, cx| {
					checkboxes.checked[index] = *checked;
					checkboxes.change(label, *checked, cx);
				},
			));
			row(checkbox, label)
		});
		let disabled = DISABLED.map(|(label, checked)| {
			let checkbox = Checkbox::new(label, label, checked)
				.on_change(cx.listener(move |checkboxes, checked: &bool, _, cx| {
					checkboxes.change(label, *checked, cx);
				}))
				.disabled(true);
			row(checkbox, label)
		});
		let item = ListItem::toggleable("item", ITEM, self.item)
			.trailing(Checkbox::new("item checkbox", ITEM, self.item))
			.on_change(cx.listener(|checkboxes, checked: &bool, _, cx| {
				checkboxes.item = *checked;
				checkboxes.change(ITEM, *checked, cx);
			}));
		let line = match self.changed {
			Some((label, checked)) => {
				let state = if checked { "checked" } else { "unchecked" };
				format!("Changes: {}, the last to {state} on {label}", self.changes)
			}
			None => "Changes: 0".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.children(changed)
			.children(disabled)
			.child(item)
			.child(line)
	}
}
