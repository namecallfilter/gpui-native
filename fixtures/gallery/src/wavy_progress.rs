//! Wavy linear and circular progress indicators at none, a quarter, half, three quarters and all
//! of the way, and an indeterminate one of each.

use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};
use gpui_native_components::{CircularWavyProgressIndicator, LinearWavyProgressIndicator};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Wavy progress",
	view,
};

const PROGRESSES: [f32; 5] = [0., 0.25, 0.5, 0.75, 1.];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| WavyProgress).into()
}

struct WavyProgress;

impl Render for WavyProgress {
	fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
		let linear = PROGRESSES.iter().enumerate().map(|(index, &progress)| {
			LinearWavyProgressIndicator::determinate(("linear", index), "Linear", progress)
		});
		let circular = PROGRESSES.iter().enumerate().map(|(index, &progress)| {
			CircularWavyProgressIndicator::determinate(("circular", index), "Circular", progress)
		});
		div()
			.flex()
			.flex_col()
			.gap(px(16.))
			.children(linear)
			.child(LinearWavyProgressIndicator::indeterminate(
				"linear indeterminate",
				"Linear indeterminate",
			))
			.child(
				div()
					.flex()
					.flex_wrap()
					.gap(px(16.))
					.children(circular)
					.child(CircularWavyProgressIndicator::indeterminate(
						"circular indeterminate",
						"Circular indeterminate",
					)),
			)
	}
}
