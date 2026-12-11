//! Toggle buttons: one of each kind, the filled one with an icon, and a tonal one that is disabled,
//! then a connected group of filled toggle buttons, as wide as each other, to choose one of, and a
//! connected group of outlined ones to choose any of. Lines under them say which toggle buttons are
//! checked, which of the first group is chosen and which of the second are.

use gpui::prelude::*;
use gpui::{AnyView, App, ElementId, SharedString, Window, div, px, svg};
use gpui_native_components::{ConnectedButtonGroup, ToggleButton};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Toggle buttons",
	view,
};

/// What makes a toggle button of one kind, from its id, its label and whether it is checked.
type Kind = fn(ElementId, SharedString, bool) -> ToggleButton;

/// The label and the kind of each toggle button on its own.
const TOGGLES: [(&str, Kind); 5] = [
	("Bold", ToggleButton::filled),
	("Italic", ToggleButton::tonal),
	("Underline", ToggleButton::elevated),
	("Strikethrough", ToggleButton::outlined),
	(DISABLED, ToggleButton::tonal),
];

/// The label of the toggle button that is disabled.
const DISABLED: &str = "Disabled";

/// The label of the toggle button that shows an icon.
const WITH_ICON: &str = "Bold";

/// The toggle buttons of the group to choose one of.
const VIEWS: [&str; 3] = ["Day", "Week", "Month"];

/// The toggle buttons of the group to choose any of.
const FILTERS: [&str; 3] = ["Work", "Food", "Gym"];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| ToggleButtons {
		checked: [false; TOGGLES.len()],
		view: 0,
		filters: [false; FILTERS.len()],
	})
	.into()
}

struct ToggleButtons {
	/// Whether each toggle button on its own is checked, in the order of [`TOGGLES`].
	checked: [bool; TOGGLES.len()],
	/// The index in [`VIEWS`] of the one chosen.
	view: usize,
	/// Whether each of [`FILTERS`] is chosen.
	filters: [bool; FILTERS.len()],
}

/// `label` and the labels of `labels` whose flag is set, joined, or `label` and none.
fn line(label: &str, labels: &[&str], set: &[bool]) -> String {
	let set: Vec<&str> = labels
		.iter()
		.zip(set)
		.filter(|&(_, set)| *set)
		.map(|(label, _)| *label)
		.collect();
	if set.is_empty() {
		format!("{label}: none")
	} else {
		format!("{label}: {}", set.join(", "))
	}
}

impl Render for ToggleButtons {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let toggles = TOGGLES.iter().enumerate().map(|(index, &(label, kind))| {
			kind(label.into(), label.into(), self.checked[index])
				.when(label == WITH_ICON, |toggle| {
					toggle.icon(svg().path("icons/add.svg"))
				})
				.disabled(label == DISABLED)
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
		let filters = ConnectedButtonGroup::new().buttons(FILTERS.iter().enumerate().map(
			|(index, &label)| {
				ToggleButton::outlined(label, label, self.filters[index]).on_change(cx.listener(
					move |toggles, checked: &bool, _, cx| {
						toggles.filters[index] = *checked;
						cx.notify();
					},
				))
			},
		));
		let labels = TOGGLES.map(|(label, _)| label);
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.child(div().flex().flex_wrap().gap(px(8.)).children(toggles))
			.child(views)
			.child(filters)
			.child(line("Checked", &labels, &self.checked))
			.child(format!("View: {}", VIEWS[self.view]))
			.child(line("Filters", &FILTERS, &self.filters))
	}
}
