//! The theme's type scale, from display to label, in its baseline or its emphasized styles, at
//! the text size that the theme sheet picks.

use gpui::components::{ListItem, Switch, TypeStyleExt};
use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};

use crate::theme;
use crate::ui::Ui;

/// The text that each style shows, by the first word of its name.
const SAMPLES: [(&str, &str); 5] = [
	("Display", "Aa 123"),
	("Headline", "Weekend in Lisbon"),
	("Title", "Flights and stays"),
	(
		"Body",
		"Book a table for two near the river, with a view of the bridge at sunset.",
	),
	("Label", "BOOK NOW · 4 SEATS LEFT"),
];

/// How many baseline styles there are, which the emphasized ones follow.
const BASELINE: usize = 15;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Typography { emphasized: false }).into()
}

struct Typography {
	emphasized: bool,
}

impl Render for Typography {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let mut typography = ui.type_scale.clone();
		let styles = theme::type_scale(&mut typography)
			.into_iter()
			.skip(if self.emphasized { BASELINE } else { 0 })
			.take(BASELINE)
			.map(|(name, style)| {
				let style = *style;
				let sample = SAMPLES
					.iter()
					.find_map(|&(group, sample)| name.starts_with(group).then_some(sample))
					.expect("each style's name starts with its group");
				div()
					.flex()
					.flex_col()
					.gap_y(px(4.))
					.py(px(12.))
					.border_b_1()
					.border_color(ui.scheme.outline_variant)
					.child(
						div()
							.flex()
							.justify_between()
							.gap_x(px(8.))
							.text_color(ui.scheme.primary)
							.type_style(ui.type_scale.label_medium)
							.child(name)
							.child(format!(
								"{:.0}/{:.0} · {:.0}",
								f32::from(style.size),
								f32::from(style.line_height),
								style.weight.0
							)),
					)
					.child(
						div()
							.text_color(ui.scheme.on_surface)
							.type_style(style)
							.child(sample),
					)
			});
		let emphasized = ListItem::toggleable("emphasized", "Emphasized", self.emphasized)
			.supporting("Heavier weights, for moments that matter")
			.trailing(Switch::new(
				"emphasized switch",
				"Emphasized",
				self.emphasized,
			))
			.on_change(cx.listener(|typography, checked: &bool, _, cx| {
				typography.emphasized = *checked;
				cx.notify();
			}));
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(div().mx(px(-16.)).child(emphasized))
			.child(ui.sample(
				"Type scale",
				"Size / line height · weight. The theme sheet's text size scales them all.",
				div().flex().flex_col().children(styles),
			))
	}
}
