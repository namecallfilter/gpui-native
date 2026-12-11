//! Range sliders, each under the text it is labelled with: one from 0 to 100 that starts from 20 to
//! 80, one from 0 to 10 with four stops that starts from 4 to 6, which the app moves, and a disabled
//! one from 0.3 to 0.7. A line under them counts the changes and says what was changed last, and to
//! what.

use std::ops::RangeInclusive;

use gpui::prelude::*;
use gpui::{AnyView, App, Window, div};
use gpui_native_components::RangeSlider;

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Range sliders",
	view,
};

/// The range slider from 0 to 100.
const PRICE: &str = "Price";

/// The range slider from 0 to 10 with stops.
const RATING: &str = "Rating";

/// The disabled range slider.
const DISABLED: &str = "Disabled range slider";

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| RangeSliders {
		price: 20.0..=80.,
		rating: 4.0..=6.,
		changes: 0,
		changed: None,
	})
	.into()
}

struct RangeSliders {
	/// The value of [`PRICE`].
	price: RangeInclusive<f32>,
	/// The value of [`RATING`].
	rating: RangeInclusive<f32>,
	/// How many times the range sliders were changed.
	changes: u32,
	/// The label of what was changed last, and the range it was to have.
	changed: Option<(&'static str, RangeInclusive<f32>)>,
}

impl RangeSliders {
	fn change(&mut self, label: &'static str, value: &RangeInclusive<f32>, cx: &mut Context<Self>) {
		self.changes += 1;
		self.changed = Some((label, value.clone()));
		cx.notify();
	}
}

impl Render for RangeSliders {
	fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let price = RangeSlider::new(PRICE, self.price.clone())
			.range(0.0..=100.)
			.on_change(cx.listener(|sliders, value: &RangeInclusive<f32>, _, cx| {
				sliders.price = value.clone();
				sliders.change(PRICE, value, cx);
			}));
		let rating = RangeSlider::new(RATING, self.rating.clone())
			.range(0.0..=10.)
			.steps(4)
			.on_change(cx.listener(|sliders, value: &RangeInclusive<f32>, _, cx| {
				sliders.rating = value.clone();
				sliders.change(RATING, value, cx);
			}));
		let disabled = RangeSlider::new(DISABLED, 0.3..=0.7)
			.on_change(cx.listener(|sliders, value: &RangeInclusive<f32>, _, cx| {
				sliders.change(DISABLED, value, cx);
			}))
			.disabled(true);
		let line = match &self.changed {
			Some((label, value)) => format!(
				"Changes: {}, the last to {:.2} to {:.2} on {label}",
				self.changes,
				value.start(),
				value.end()
			),
			None => "Changes: 0".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.child(PRICE)
			.child(price)
			.child(RATING)
			.child(rating)
			.child(DISABLED)
			.child(disabled)
			.child(line)
	}
}
