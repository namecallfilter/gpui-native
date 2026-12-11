//! Toggle buttons on their own, and connected in groups that choose one option or several.

use gpui::components::{ConnectedButtonGroup, ToggleButton};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, ElementId, SharedString, Window, div, px};

use crate::ui::Ui;

/// What makes a toggle button of one kind, from its id, its label and whether it is checked.
type Kind = fn(ElementId, SharedString, bool) -> ToggleButton;

/// The toggle buttons on their own: a label, a kind and an icon each.
const TOGGLES: [(&str, Kind, Symbol); 4] = [
	("Favorite", ToggleButton::filled, symbols::FAVORITE),
	("Bookmark", ToggleButton::tonal, symbols::BOOKMARK),
	("Notify", ToggleButton::elevated, symbols::NOTIFICATIONS),
	("Star", ToggleButton::outlined, symbols::STAR),
];

/// The options of the group that chooses one.
const VIEWS: [&str; 3] = ["Day", "Week", "Month"];

/// The options of the group that chooses any.
const TAGS: [(&str, Symbol); 3] = [
	("Work", symbols::FOLDER),
	("Travel", symbols::MAP),
	("Home", symbols::HOME),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| ToggleButtons {
		checked: [true, false, false, true],
		view: 1,
		tags: [true, false, true],
	})
	.into()
}

struct ToggleButtons {
	checked: [bool; TOGGLES.len()],
	/// The chosen view, by its place in [`VIEWS`].
	view: usize,
	tags: [bool; TAGS.len()],
}

impl Render for ToggleButtons {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let toggles = TOGGLES
			.iter()
			.enumerate()
			.map(|(index, &(label, kind, icon))| {
				kind(label.into(), label.into(), self.checked[index])
					.icon(icon.svg())
					.on_change(cx.listener(move |toggles, checked: &bool, _, cx| {
						toggles.checked[index] = *checked;
						cx.notify();
					}))
			});
		let views =
			ConnectedButtonGroup::new().buttons(VIEWS.iter().enumerate().map(|(index, &label)| {
				ToggleButton::filled(label, label, self.view == index)
					.flex_1()
					.on_change(cx.listener(move |toggles, _, _, cx| {
						toggles.view = index;
						cx.notify();
					}))
			}));
		let tags = ConnectedButtonGroup::new().buttons(TAGS.iter().enumerate().map(
			|(index, &(label, icon))| {
				ToggleButton::outlined(label, label, self.tags[index])
					.icon(icon.svg())
					.on_change(cx.listener(move |toggles, checked: &bool, _, cx| {
						toggles.tags[index] = *checked;
						cx.notify();
					}))
			},
		));
		let chosen: Vec<&str> = TAGS
			.iter()
			.zip(self.tags)
			.filter_map(|(&(label, _), chosen)| chosen.then_some(label))
			.collect();
		let chosen = if chosen.is_empty() {
			"No tags".to_owned()
		} else {
			chosen.join(", ")
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Toggle buttons",
				"Each kind changes its shape and color as it is checked.",
				div().flex().flex_wrap().gap(px(8.)).children(toggles),
			))
			.child(
				ui.sample(
					"Connected, choose one",
					"A connected group of filled toggle buttons, as wide as each other, picks one view.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(12.))
						.child(views)
						.child(ui.status(format!("{} view", VIEWS[self.view]))),
				),
			)
			.child(
				ui.sample(
					"Connected, choose any",
					"Outlined toggle buttons with icons, any number of them checked.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(12.))
						.child(tags)
						.child(ui.status(chosen)),
				),
			)
	}
}
