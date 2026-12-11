//! Linear and circular progress indicators, flat and wavy, determinate and indeterminate, with a
//! download that fills the determinate ones.

use std::time::Duration;

use gpui::components::{
	Button, CircularProgressIndicator, CircularWavyProgressIndicator, LinearProgressIndicator,
	LinearWavyProgressIndicator, Slider,
};
use gpui::prelude::*;
use gpui::{AnyView, App, Task, Window, div, material_symbols as symbols, px};

use crate::ui::Ui;

/// How often the download moves on, and how far each time.
const TICK: Duration = Duration::from_millis(50);
const STEP: f32 = 0.01;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Progress {
		progress: 0.4,
		download: None,
	})
	.into()
}

struct Progress {
	progress: f32,
	/// The download that is filling the indicators, while it runs.
	download: Option<Task<()>>,
}

impl Progress {
	fn download(&mut self, cx: &mut Context<Self>) {
		self.progress = 0.;
		self.download = Some(cx.spawn(async move |progress, cx| {
			loop {
				cx.background_executor().timer(TICK).await;
				let Ok(done) = progress.update(cx, |progress, cx| {
					progress.progress = (progress.progress + STEP).min(1.);
					cx.notify();
					progress.progress >= 1.
				}) else {
					return;
				};
				if done {
					break;
				}
			}
			progress
				.update(cx, |progress, cx| {
					progress.download = None;
					cx.notify();
				})
				.ok();
		}));
		cx.notify();
	}
}

impl Render for Progress {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let progress = self.progress;
		let downloading = self.download.is_some();
		let controls = div()
			.flex()
			.items_center()
			.gap_x(px(12.))
			.child(
				div().flex_1().child(
					Slider::new("progress", "Progress", progress)
						.disabled(downloading)
						.on_change(cx.listener(|progress, value: &f32, _, cx| {
							progress.progress = *value;
							cx.notify();
						})),
				),
			)
			.child(
				Button::tonal("download", "Run")
					.icon(symbols::DOWNLOAD.svg())
					.disabled(downloading)
					.on_click(cx.listener(|progress, _, _, cx| progress.download(cx))),
			);
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Determinate",
					"Drag the slider or run a download to fill them.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(20.))
						.child(controls)
						.child(ui.label("Linear"))
						.child(LinearProgressIndicator::determinate(
							"linear", "Download", progress,
						))
						.child(ui.label("Linear wavy"))
						.child(LinearWavyProgressIndicator::determinate(
							"linear wavy",
							"Download",
							progress,
						))
						.child(
							div()
								.flex()
								.justify_around()
								.items_center()
								.child(CircularProgressIndicator::determinate(
									"circular", "Download", progress,
								))
								.child(CircularWavyProgressIndicator::determinate(
									"circular wavy",
									"Download",
									progress,
								)),
						)
						.child(ui.status(format!("{:.0}%", progress * 100.))),
				),
			)
			.child(
				ui.sample(
					"Indeterminate",
					"For work whose length is not known; the wavy ones are more expressive.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(20.))
						.child(LinearProgressIndicator::indeterminate(
							"linear busy",
							"Loading",
						))
						.child(LinearWavyProgressIndicator::indeterminate(
							"linear wavy busy",
							"Loading",
						))
						.child(
							div()
								.flex()
								.justify_around()
								.items_center()
								.child(CircularProgressIndicator::indeterminate(
									"circular busy",
									"Loading",
								))
								.child(CircularWavyProgressIndicator::indeterminate(
									"circular wavy busy",
									"Loading",
								)),
						),
				),
			)
	}
}
