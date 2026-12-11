//! Range sliders, whose two handles pick the ends of a range.

use std::ops::RangeInclusive;

use gpui::components::RangeSlider;
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};

use crate::ui::Ui;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| RangeSliders {
		price: 40.0..=160.,
		hours: 9.0..=17.,
	})
	.into()
}

struct RangeSliders {
	price: RangeInclusive<f32>,
	hours: RangeInclusive<f32>,
}

impl Render for RangeSliders {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Continuous",
					"Drag either handle; neither passes the other.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(8.))
						.child(
							RangeSlider::new("price", self.price.clone())
								.range(0.0..=200.)
								.on_change(cx.listener(
									|sliders, value: &RangeInclusive<f32>, _, cx| {
										sliders.price = value.clone();
										cx.notify();
									},
								)),
						)
						.child(ui.status(format!(
							"${:.0} to ${:.0}",
							self.price.start(),
							self.price.end()
						))),
				),
			)
			.child(
				ui.sample(
					"Stepped",
					"Each handle snaps to a whole hour.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(8.))
						.child(
							RangeSlider::new("hours", self.hours.clone())
								.range(0.0..=24.)
								.steps(23)
								.on_change(cx.listener(
									|sliders, value: &RangeInclusive<f32>, _, cx| {
										sliders.hours = value.clone();
										cx.notify();
									},
								)),
						)
						.child(ui.status(format!(
							"Open {:02.0}:00 to {:02.0}:00",
							self.hours.start(),
							self.hours.end()
						))),
				),
			)
			.child(
				ui.sample(
					"Disabled",
					"A disabled range slider shows its range but takes no input.",
					RangeSlider::new("disabled", 20.0..=70.)
						.range(0.0..=100.)
						.disabled(true),
				),
			)
	}
}
