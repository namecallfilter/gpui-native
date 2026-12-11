//! Continuous and stepped sliders, with what they set shown as they move.

use gpui::components::Slider;
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, material_symbols as symbols, px};

use crate::ui::Ui;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Sliders {
		volume: 60.,
		brightness: 40.,
		rating: 3.,
	})
	.into()
}

struct Sliders {
	volume: f32,
	brightness: f32,
	rating: f32,
}

impl Render for Sliders {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let volume_icon = if self.volume == 0. {
			symbols::VOLUME_OFF
		} else {
			symbols::VOLUME_UP
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Continuous",
					"A continuous slider picks any value of its range.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(8.))
						.child(
							div()
								.flex()
								.items_center()
								.gap_x(px(12.))
								.child(ui.icon(volume_icon))
								.child(
									div().flex_1().child(
										Slider::new("volume", "Volume", self.volume)
											.range(0.0..=100.)
											.on_change(cx.listener(
												|sliders, value: &f32, _, cx| {
													sliders.volume = *value;
													cx.notify();
												},
											)),
									),
								),
						)
						.child(
							div()
								.flex()
								.items_center()
								.gap_x(px(12.))
								.child(ui.icon(symbols::LIGHT_MODE))
								.child(
									div().flex_1().child(
										Slider::new("brightness", "Brightness", self.brightness)
											.range(0.0..=100.)
											.on_change(cx.listener(
												|sliders, value: &f32, _, cx| {
													sliders.brightness = *value;
													cx.notify();
												},
											)),
									),
								),
						)
						.child(ui.status(format!(
							"Volume {:.0} · Brightness {:.0}",
							self.volume, self.brightness
						))),
				),
			)
			.child(
				ui.sample(
					"Stepped",
					"A slider with steps snaps to them, and marks each on its track.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(8.))
						.child(
							Slider::new("rating", "Rating", self.rating)
								.range(1.0..=5.)
								.steps(3)
								.on_change(cx.listener(|sliders, value: &f32, _, cx| {
									sliders.rating = *value;
									cx.notify();
								})),
						)
						.child(ui.status(format!("{:.0} of 5 stars", self.rating))),
				),
			)
			.child(
				ui.sample(
					"Disabled",
					"A disabled slider shows its value but takes no input.",
					Slider::new("disabled", "Disabled", 30.)
						.range(0.0..=100.)
						.disabled(true),
				),
			)
	}
}
