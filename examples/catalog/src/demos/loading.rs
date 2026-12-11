//! Loading indicators, which morph between shapes: bare and contained, indeterminate and
//! following progress, and one that stands in for content while it refreshes.

use std::time::Duration;

use gpui::components::{Button, LoadingIndicator, Slider};
use gpui::prelude::*;
use gpui::{AnyView, App, Task, Window, div, material_symbols as symbols, px};

use crate::ui::Ui;

/// How long a refresh takes.
const REFRESH: Duration = Duration::from_secs(2);

/// How many rows a refresh moves the feed on by, in turn, before it starts over.
const FEED_STARTS: usize = 5;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Loading {
		progress: 0.6,
		refresh: None,
		refreshes: 0,
	})
	.into()
}

struct Loading {
	progress: f32,
	/// The refresh that is under way.
	refresh: Option<Task<()>>,
	refreshes: usize,
}

impl Loading {
	fn refresh(&mut self, cx: &mut Context<Self>) {
		self.refresh = Some(cx.spawn(async move |loading, cx| {
			cx.background_executor().timer(REFRESH).await;
			loading
				.update(cx, |loading, cx| {
					loading.refresh = None;
					loading.refreshes += 1;
					cx.notify();
				})
				.ok();
		}));
		cx.notify();
	}
}

impl Render for Loading {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let feed = if self.refresh.is_some() {
			div()
				.h(px(216.))
				.flex()
				.items_center()
				.justify_center()
				.child(LoadingIndicator::indeterminate("refreshing", "Refreshing").contained())
		} else {
			let first = self.refreshes % FEED_STARTS;
			div()
				.flex()
				.flex_col()
				.mx(px(-20.))
				.children(ui.rows(first + 3).into_iter().skip(first))
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Indeterminate",
					"For waits shorter than five seconds, bare or on a container.",
					div()
						.flex()
						.justify_around()
						.items_center()
						.child(LoadingIndicator::indeterminate("bare", "Loading"))
						.child(LoadingIndicator::indeterminate("contained", "Loading").contained()),
				),
			)
			.child(
				ui.sample(
					"Determinate",
					"It morphs as progress moves, as when a pull to refresh is dragged.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(16.))
						.child(
							div()
								.flex()
								.justify_around()
								.items_center()
								.child(LoadingIndicator::determinate(
									"progress",
									"Pull",
									self.progress,
								))
								.child(
									LoadingIndicator::determinate(
										"contained progress",
										"Pull",
										self.progress,
									)
									.contained(),
								),
						)
						.child(
							Slider::new("pull", "Pull", self.progress).on_change(cx.listener(
								|loading, value: &f32, _, cx| {
									loading.progress = *value;
									cx.notify();
								},
							)),
						),
				),
			)
			.child(
				ui.sample(
					"Refreshing content",
					"A contained indicator holds the place of content while it loads.",
					div().flex().flex_col().gap_y(px(12.)).child(feed).child(
						div().flex().child(
							Button::tonal("refresh", "Refresh")
								.icon(symbols::REFRESH.svg())
								.disabled(self.refresh.is_some())
								.on_click(cx.listener(|loading, _, _, cx| loading.refresh(cx))),
						),
					),
				),
			)
	}
}
