//! Button groups: one of three filled buttons, one of a tonal button with an icon, an outlined
//! button and a filled button, and one whose middle button is disabled. A line under them counts
//! the clicks and says which button was clicked last.

use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, ElementId, SharedString, Window, div, px, svg};
use gpui_native_components::{Button, ButtonGroup};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Button groups",
	view,
};

/// What makes a button of one kind, from its id and its label.
type Kind = fn(ElementId, SharedString) -> Button;

/// The buttons of the group of filled buttons.
const FILLED: [&str; 3] = ["One", "Two", "Three"];

/// The buttons of the group of mixed kinds, after its tonal button with an icon, and their kinds.
const MIXED: [(&str, Kind); 2] = [("Edit", Button::outlined), ("Share", Button::filled)];

/// The tonal button with an icon, first in the group of mixed kinds.
const ADD: &str = "Add";

/// The buttons of the group whose middle button is disabled.
const WITH_DISABLED: [&str; 3] = ["Back", "Disabled", "Next"];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| ButtonGroups {
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct ButtonGroups {
	/// How many times the buttons were clicked.
	clicks: u32,
	/// The label of the button that was clicked last.
	clicked: Option<&'static str>,
}

impl ButtonGroups {
	fn clicked(
		label: &'static str, cx: &Context<Self>,
	) -> impl Fn(&ClickEvent, &mut Window, &mut App) + 'static {
		cx.listener(move |groups, _, _, cx| {
			groups.clicks += 1;
			groups.clicked = Some(label);
			cx.notify();
		})
	}
}

impl Render for ButtonGroups {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let filled = ButtonGroup::new("filled").buttons(
			FILLED.map(|label| Button::filled(label, label).on_click(Self::clicked(label, cx))),
		);
		let add = Button::tonal(ADD, ADD)
			.icon(svg().path("icons/add.svg"))
			.on_click(Self::clicked(ADD, cx));
		let mixed = ButtonGroup::new("mixed")
			.button(add)
			.buttons(MIXED.map(|(label, kind)| {
				kind(label.into(), label.into()).on_click(Self::clicked(label, cx))
			}));
		let with_disabled = ButtonGroup::new("with disabled").buttons(WITH_DISABLED.map(|label| {
			Button::tonal(label, label)
				.on_click(Self::clicked(label, cx))
				.disabled(label == "Disabled")
		}));
		let clicked = match self.clicked {
			Some(label) => format!("Clicks: {}, the last on {label}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.child(filled)
			.child(mixed)
			.child(with_disabled)
			.child(clicked)
	}
}
