//! A row of each kind of icon button, after the kind's name: one that the kind's name labels and
//! one that is disabled, each showing the gallery's icon. A line under them counts the clicks and
//! says which icon button was clicked last, by its label.

use gpui::prelude::*;
use gpui::{AnyView, App, ElementId, SharedString, Svg, Window, div, px, svg};
use gpui_native_components::IconButton;

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Icon buttons",
	view,
};

/// What makes an icon button of one kind, from its id, its label and its icon.
type Kind = fn(ElementId, SharedString, Svg) -> IconButton;

/// The kinds of icon button, by name.
const KINDS: [(&str, Kind); 4] = [
	("Standard", IconButton::standard),
	("Filled", IconButton::filled),
	("Tonal", IconButton::tonal),
	("Outlined", IconButton::outlined),
];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| IconButtons {
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct IconButtons {
	/// How many times the icon buttons were clicked.
	clicks: u32,
	/// The label of the icon button that was clicked last.
	clicked: Option<SharedString>,
}

impl Render for IconButtons {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let rows = KINDS.map(|(kind, button)| {
			let clickable = |label: SharedString| {
				let clicked = label.clone();
				button(label.clone().into(), label, svg().path("icons/add.svg")).on_click(
					cx.listener(move |buttons, _, _, cx| {
						buttons.clicks += 1;
						buttons.clicked = Some(clicked.clone());
						cx.notify();
					}),
				)
			};
			div()
				.flex()
				.items_center()
				.gap_x(px(8.))
				.child(div().w(px(80.)).child(kind))
				.child(clickable(kind.into()))
				.child(clickable(format!("{kind} disabled").into()).disabled(true))
		});
		let clicked = match &self.clicked {
			Some(label) => format!("Clicks: {}, the last on {label}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		div().flex().flex_col().children(rows).child(clicked)
	}
}
