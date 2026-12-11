//! Checkboxes on their own and in list items that toggle them, and disabled ones.

use gpui::components::{Checkbox, ListItem};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};

use crate::ui::Ui;

/// The tasks of the checklist.
const TASKS: [&str; 4] = [
	"Water the plants",
	"Book the flights",
	"Pick up the parcel",
	"Call the bank",
];

/// The settings that toggleable list items check: a label, a line of supporting text and an icon.
const SETTINGS: [(&str, &str, Symbol); 3] = [
	(
		"Notifications",
		"Alerts for new messages",
		symbols::NOTIFICATIONS,
	),
	("Back up photos", "Over Wi-Fi only", symbols::CLOUD),
	("Location", "Used by maps and weather", symbols::LOCATION_ON),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Checkboxes {
		tasks: [true, false, true, false],
		settings: [true, true, false],
	})
	.into()
}

struct Checkboxes {
	tasks: [bool; TASKS.len()],
	settings: [bool; SETTINGS.len()],
}

impl Render for Checkboxes {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let tasks = TASKS.iter().enumerate().map(|(index, &task)| {
			div()
				.flex()
				.items_center()
				.gap_x(px(4.))
				.child(
					Checkbox::new(("task", index), task, self.tasks[index]).on_change(cx.listener(
						move |checkboxes, checked: &bool, _, cx| {
							checkboxes.tasks[index] = *checked;
							cx.notify();
						},
					)),
				)
				.child(task)
		});
		let done = self.tasks.iter().filter(|&&done| done).count();
		let settings = SETTINGS
			.iter()
			.enumerate()
			.map(|(index, &(label, line, icon))| {
				let checked = self.settings[index];
				ListItem::toggleable(("setting", index), label, checked)
					.leading(ui.icon(icon))
					.supporting(line)
					.trailing(Checkbox::new(("setting box", index), label, checked))
					.on_change(cx.listener(move |checkboxes, checked: &bool, _, cx| {
						checkboxes.settings[index] = *checked;
						cx.notify();
					}))
			});
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Checklist",
				"Each checkbox turns its own option on or off.",
				div()
					.flex()
					.flex_col()
					.child(div().flex().flex_col().mx(px(-12.)).children(tasks))
					.child(div().mt(px(8.)).child(ui.status(format!("{done} of {} done", TASKS.len())))),
			))
			.child(ui.sample(
				"In list items",
				"A tap anywhere on the item toggles its checkbox, and screen readers read the item as one checkbox.",
				div().flex().flex_col().mx(px(-20.)).children(settings),
			))
			.child(ui.sample(
				"Disabled",
				"Disabled checkboxes keep their state but take no input.",
				div()
					.flex()
					.mx(px(-12.))
					.child(Checkbox::new("disabled on", "Disabled, checked", true).on_change(|_, _, _| {}).disabled(true))
					.child(Checkbox::new("disabled off", "Disabled", false).on_change(|_, _, _| {}).disabled(true)),
			))
	}
}
