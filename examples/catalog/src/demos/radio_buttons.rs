//! Radio buttons that choose one option of a set, on their own and in list items.

use gpui::components::{ListItem, RadioButton};
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};

use crate::ui::Ui;

/// The speeds that the bare radio buttons choose from.
const SPEEDS: [&str; 3] = ["0.75×", "1×", "1.5×"];

/// The delivery options that the list items choose from, with a line of supporting text each.
const DELIVERY: [(&str, &str); 3] = [
	("Standard", "3 to 5 days · Free"),
	("Express", "1 to 2 days · $9.99"),
	("Pick up", "Ready tomorrow at the store"),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| RadioButtons {
		speed: 1,
		delivery: 0,
	})
	.into()
}

struct RadioButtons {
	/// The chosen speed, by its place in [`SPEEDS`].
	speed: usize,
	/// The chosen delivery, by its place in [`DELIVERY`].
	delivery: usize,
}

impl Render for RadioButtons {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let speeds = SPEEDS.iter().enumerate().map(|(index, &speed)| {
			div()
				.flex()
				.items_center()
				.child(
					RadioButton::new(("speed", index), speed, self.speed == index).on_click(
						cx.listener(move |radios, _, _, cx| {
							radios.speed = index;
							cx.notify();
						}),
					),
				)
				.child(speed)
		});
		let delivery = DELIVERY.iter().enumerate().map(|(index, &(label, line))| {
			let selected = self.delivery == index;
			ListItem::selectable(("delivery", index), label, selected)
				.leading(RadioButton::new(("delivery radio", index), label, selected))
				.supporting(line)
				.on_click(cx.listener(move |radios, _, _, cx| {
					radios.delivery = index;
					cx.notify();
				}))
		});
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Playback speed",
					"Selecting one radio button clears the others of its set.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(8.))
						.child(
							div()
								.flex()
								.flex_wrap()
								.mx(px(-12.))
								.gap_x(px(8.))
								.children(speeds),
						)
						.child(ui.status(format!("Playing at {}", SPEEDS[self.speed]))),
				),
			)
			.child(ui.sample(
				"In list items",
				"The whole item selects its option.",
				div().flex().flex_col().mx(px(-20.)).children(delivery),
			))
			.child(
				ui.sample(
					"Disabled",
					"Disabled radio buttons keep their state but take no input.",
					div()
						.flex()
						.mx(px(-12.))
						.child(
							RadioButton::new("disabled on", "Disabled, selected", true)
								.on_click(|_, _, _| {})
								.disabled(true),
						)
						.child(
							RadioButton::new("disabled off", "Disabled", false)
								.on_click(|_, _, _| {})
								.disabled(true),
						),
				),
			)
	}
}
