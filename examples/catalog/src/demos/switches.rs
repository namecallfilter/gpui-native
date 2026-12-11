//! Switches that turn settings on and off, on their own and in list items.

use gpui::components::{ListItem, Switch};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};

use crate::ui::Ui;

/// The settings that list items switch: a label, its line while on and off, and an icon.
const SETTINGS: [(&str, &str, &str, Symbol); 4] = [
	("Wi-Fi", "Connected to Home", "Off", symbols::CLOUD),
	(
		"Do not disturb",
		"Until 7:00 AM",
		"Off",
		symbols::NOTIFICATIONS_OFF,
	),
	(
		"Dark theme",
		"Easier on the eyes at night",
		"Follows the system",
		symbols::DARK_MODE,
	),
	(
		"Location",
		"Apps can ask for it",
		"No app can use it",
		symbols::LOCATION_ON,
	),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Switches {
		airplane: false,
		settings: [true, false, false, true],
	})
	.into()
}

struct Switches {
	airplane: bool,
	settings: [bool; SETTINGS.len()],
}

impl Render for Switches {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let settings = SETTINGS
			.iter()
			.enumerate()
			.map(|(index, &(label, on, off, icon))| {
				let checked = self.settings[index];
				ListItem::toggleable(("setting", index), label, checked)
					.leading(ui.icon(icon))
					.supporting(if checked { on } else { off })
					.trailing(Switch::new(("setting switch", index), label, checked))
					.on_change(cx.listener(move |switches, checked: &bool, _, cx| {
						switches.settings[index] = *checked;
						cx.notify();
					}))
			});
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Switch",
					"The handle grows as it is pressed and slides as the switch turns on.",
					div()
						.flex()
						.items_center()
						.justify_between()
						.child(
							div()
								.flex()
								.flex_col()
								.child("Airplane mode")
								.child(ui.caption(if self.airplane {
									"Radios are off"
								} else {
									"Radios are on"
								})),
						)
						.child(
							Switch::new("airplane", "Airplane mode", self.airplane).on_change(
								cx.listener(|switches, checked: &bool, _, cx| {
									switches.airplane = *checked;
									cx.notify();
								}),
							),
						),
				),
			)
			.child(ui.sample(
				"In list items",
				"A tap anywhere on the item switches its setting.",
				div().flex().flex_col().mx(px(-20.)).children(settings),
			))
			.child(
				ui.sample(
					"Disabled",
					"Disabled switches keep their state but take no input.",
					div()
						.flex()
						.gap_x(px(24.))
						.child(
							Switch::new("disabled on", "Disabled, on", true)
								.on_change(|_, _, _| {})
								.disabled(true),
						)
						.child(
							Switch::new("disabled off", "Disabled", false)
								.on_change(|_, _, _| {})
								.disabled(true),
						),
				),
			)
	}
}
