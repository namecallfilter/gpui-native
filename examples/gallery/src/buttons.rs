//! A row of each kind of button: one that shows its kind, one with an icon before that and one that
//! is disabled. A line under them counts the clicks and says which button was clicked last.

use gpui::prelude::*;
use gpui::{AnyView, App, ElementId, SharedString, Window, div, px, svg};
use gpui_native_components::Button;

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Buttons",
	view,
};

/// What makes a button of one kind, from its id and its label.
type Kind = fn(ElementId, SharedString) -> Button;

/// The kinds of button, by name.
const KINDS: [(&str, Kind); 5] = [
	("Elevated", Button::elevated),
	("Filled", Button::filled),
	("Tonal", Button::tonal),
	("Outlined", Button::outlined),
	("Text", Button::text),
];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Buttons {
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct Buttons {
	/// How many times the buttons were clicked.
	clicks: u32,
	/// The label of the button that was clicked last.
	clicked: Option<SharedString>,
}

impl Render for Buttons {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let rows = KINDS.map(|(kind, button)| {
			let clickable = |label: SharedString| {
				let clicked = label.clone();
				button(label.clone().into(), label).on_click(cx.listener(
					move |buttons, _, _, cx| {
						buttons.clicks += 1;
						buttons.clicked = Some(clicked.clone());
						cx.notify();
					},
				))
			};
			div()
				.flex()
				.flex_wrap()
				.gap_x(px(8.))
				.child(clickable(kind.into()))
				.child(
					clickable(format!("{kind} with icon").into()).icon(svg().path("icons/add.svg")),
				)
				.child(clickable(format!("{kind} disabled").into()).disabled(true))
		});
		let clicked = match &self.clicked {
			Some(label) => format!("Clicks: {}, the last on {label}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		div().flex().flex_col().children(rows).child(clicked)
	}
}
