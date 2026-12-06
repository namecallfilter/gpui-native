//! Sliders, each under the text it is labelled with: one from 0 to 1 that starts at 0.5 and one
//! from 0 to 100 with four stops that starts at 40, which the app moves, one at 0.3 that the app is
//! told of and does not move, and a disabled one at 0.7. A line under them counts the changes and
//! says what was changed last, and to what, and "Block" blocks the app thread for three seconds.

use std::thread;
use std::time::Duration;

use gpui::prelude::*;
use gpui::{AnyView, App, Window, div};
use gpui_native_components::{Button, Slider};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Sliders",
	view,
};

/// The slider from 0 to 1.
const SLIDER: &str = "Slider";

/// The slider from 0 to 100 with stops.
const STEPS: &str = "Slider with stops";

/// The slider that the app does not move.
const FIXED: &str = "Unmoved slider";

/// The disabled slider.
const DISABLED: &str = "Disabled slider";

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Sliders {
		value: 0.5,
		stepped: 40.,
		changes: 0,
		changed: None,
	})
	.into()
}

struct Sliders {
	/// The value of [`SLIDER`].
	value: f32,
	/// The value of [`STEPS`].
	stepped: f32,
	/// How many times the sliders were changed.
	changes: u32,
	/// The label of what was changed last, and the value it was to have.
	changed: Option<(&'static str, f32)>,
}

impl Sliders {
	fn change(&mut self, label: &'static str, value: f32, cx: &mut Context<Self>) {
		self.changes += 1;
		self.changed = Some((label, value));
		cx.notify();
	}
}

impl Render for Sliders {
	fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let slider = Slider::new(SLIDER, SLIDER, self.value).on_change(cx.listener(
			|sliders, value: &f32, _, cx| {
				sliders.value = *value;
				sliders.change(SLIDER, *value, cx);
			},
		));
		let stepped = Slider::new(STEPS, STEPS, self.stepped)
			.range(0.0..=100.)
			.steps(4)
			.on_change(cx.listener(|sliders, value: &f32, _, cx| {
				sliders.stepped = *value;
				sliders.change(STEPS, *value, cx);
			}));
		let fixed = Slider::new(FIXED, FIXED, 0.3).on_change(
			cx.listener(|sliders, value: &f32, _, cx| sliders.change(FIXED, *value, cx)),
		);
		let disabled = Slider::new(DISABLED, DISABLED, 0.7)
			.on_change(cx.listener(|sliders, value: &f32, _, cx| {
				sliders.change(DISABLED, *value, cx);
			}))
			.disabled(true);
		let line = match self.changed {
			Some((label, value)) => {
				format!(
					"Changes: {}, the last to {value:.2} on {label}",
					self.changes
				)
			}
			None => "Changes: 0".to_owned(),
		};
		let block = Button::tonal("block", "Block")
			.on_click(|_, _, _| thread::sleep(Duration::from_secs(3)));
		let block = div().flex().child(block);
		div()
			.flex()
			.flex_col()
			.child(SLIDER)
			.child(slider)
			.child(STEPS)
			.child(stepped)
			.child(FIXED)
			.child(fixed)
			.child(DISABLED)
			.child(disabled)
			.child(line)
			.child(block)
	}
}
