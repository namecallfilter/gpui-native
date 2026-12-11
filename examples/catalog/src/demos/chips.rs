//! Assist, filter, input and suggestion chips.

use gpui::components::{AssistChip, FilterChip, InputChip, SuggestionChip, TypeStyleExt};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, SharedString, Window, div, px};

use crate::ui::Ui;

/// The assist chips: a label and an icon each.
const ASSISTS: [(&str, Symbol); 3] = [
	("Add to calendar", symbols::EVENT),
	("Directions", symbols::MAP),
	("Call", symbols::CALL),
];

/// What the filter chips filter by.
const FILTERS: [&str; 5] = [
	"Vegetarian",
	"Under 30 min",
	"Spicy",
	"Budget",
	"Kid friendly",
];

/// The people that input chips stand for.
const PEOPLE: [&str; 4] = ["Ali", "Sandra", "Trevor", "Britta"];

/// The suggested replies.
const SUGGESTIONS: [&str; 3] = ["Sounds good!", "On my way", "Can we talk later?"];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Chips {
		heard: None,
		filters: [true, false, true, false, false],
		people: vec![0, 1, 2],
	})
	.into()
}

struct Chips {
	/// What the assist or suggestion chip clicked last did.
	heard: Option<SharedString>,
	filters: [bool; FILTERS.len()],
	/// The people still in the input, by their places in [`PEOPLE`].
	people: Vec<usize>,
}

impl Chips {
	fn hear(&mut self, what: impl Into<SharedString>, cx: &mut Context<Self>) {
		self.heard = Some(what.into());
		cx.notify();
	}
}

impl Render for Chips {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let assists = ASSISTS.iter().enumerate().map(|(index, &(label, icon))| {
			let chip = if index == 0 {
				AssistChip::elevated(label, label)
			} else {
				AssistChip::new(label, label)
			};
			chip.leading_icon(icon.svg())
				.on_click(cx.listener(move |chips, _, _, cx| chips.hear(label, cx)))
		});
		let filters = FILTERS.iter().enumerate().map(|(index, &filter)| {
			let selected = self.filters[index];
			FilterChip::new(filter, filter, selected)
				.when(selected, |chip| chip.leading_icon(symbols::CHECK.svg()))
				.on_click(cx.listener(move |chips, _, _, cx| {
					chips.filters[index] = !chips.filters[index];
					cx.notify();
				}))
		});
		let people = self.people.iter().map(|&person| {
			let name = PEOPLE[person];
			InputChip::new(name, name, false)
				.avatar(
					div()
						.size_full()
						.flex()
						.items_center()
						.justify_center()
						.bg(ui.scheme.tertiary_container)
						.text_color(ui.scheme.on_tertiary_container)
						.type_style(ui.type_scale.label_medium)
						.child(&name[..1]),
				)
				.trailing_icon(symbols::CLOSE.svg())
				.on_click(cx.listener(move |chips, _, _, cx| {
					chips.people.retain(|&other| other != person);
					cx.notify();
				}))
		});
		let suggestions = SUGGESTIONS.iter().map(|&reply| {
			SuggestionChip::new(reply, reply).on_click(
				cx.listener(move |chips, _, _, cx| chips.hear(format!("Replied “{reply}”"), cx)),
			)
		});
		let chosen = self.filters.iter().filter(|&&chosen| chosen).count();
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Assist",
				"Smart actions that follow from what is on screen; the first is elevated.",
				div().flex().flex_wrap().gap(px(8.)).children(assists),
			))
			.child(
				ui.sample(
					"Filter",
					"Filter chips narrow what is shown, any number at once.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(12.))
						.child(div().flex().flex_wrap().gap(px(8.)).children(filters))
						.child(ui.status(format!("{chosen} filters on"))),
				),
			)
			.child(
				ui.sample(
					"Input",
					"Input chips stand for what the user entered; tap one to remove it.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(12.))
						.child(div().flex().flex_wrap().gap(px(8.)).children(people))
						.when(self.people.len() < PEOPLE.len(), |column| {
							column.child(
								div().flex().child(
									AssistChip::new("restore", "Restore everyone")
										.leading_icon(symbols::UNDO.svg())
										.on_click(cx.listener(|chips, _, _, cx| {
											chips.people = (0..PEOPLE.len()).collect();
											cx.notify();
										})),
								),
							)
						}),
				),
			)
			.child(ui.sample(
				"Suggestion",
				"Suggested replies, made up from what came before.",
				div().flex().flex_wrap().gap(px(8.)).children(suggestions),
			))
			.when_some(self.heard.clone(), |column, heard| {
				column.child(ui.status(heard))
			})
	}
}
