//! Split buttons: one of each kind, the filled one with an icon, and a tonal one that is disabled.
//! Each trailing button opens and closes, and turns its arrow over while it is open. Lines under
//! them count the clicks on the leading buttons, say which was clicked last, and say which are
//! open.

use gpui::native::{Animated, StyledExt, TransitionElement};
use gpui::prelude::*;
use gpui::{AnyView, App, ElementId, ReadGlobal, SharedString, Window, div, px, svg};
use gpui_native_components::{Button, SplitButton, Theme};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Split buttons",
	view,
};

/// What makes a button of one kind, from its id and its label.
type Kind = fn(ElementId, SharedString) -> Button;

/// The label and the kind of each split button's leading button.
const SPLITS: [(&str, Kind); 5] = [
	("Save", Button::filled),
	("Share", Button::tonal),
	("Reply", Button::elevated),
	("Edit", Button::outlined),
	(DISABLED, Button::tonal),
];

/// The label of the leading button of the split button that is disabled.
const DISABLED: &str = "Disabled";

/// The label of the leading button that shows an icon.
const WITH_ICON: &str = "Save";

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| SplitButtons {
		clicks: 0,
		clicked: None,
		open: [false; SPLITS.len()],
	})
	.into()
}

struct SplitButtons {
	/// How many times the leading buttons were clicked.
	clicks: u32,
	/// The label of the leading button that was clicked last.
	clicked: Option<&'static str>,
	/// Whether each split button's trailing button is open, in the order of [`SPLITS`].
	open: [bool; SPLITS.len()],
}

impl Render for SplitButtons {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let motion = Theme::global(cx).motion.default_effects;
		let splits = SPLITS.iter().enumerate().map(|(index, &(label, kind))| {
			let open = self.open[index];
			let leading = kind(label.into(), label.into())
				.when(label == WITH_ICON, |button| {
					button.icon(svg().path("icons/add.svg"))
				})
				.disabled(label == DISABLED)
				.on_click(cx.listener(move |splits, _, _, cx| {
					splits.clicks += 1;
					splits.clicked = Some(label);
					cx.notify();
				}));
			let arrow = svg()
				.path("icons/arrow_down.svg")
				.rotate(if open { 180. } else { 0. })
				.transition(Animated::Rotation, motion);
			SplitButton::new(leading, format!("{label} options"), arrow, open).on_change(
				cx.listener(move |splits, open: &bool, _, cx| {
					splits.open[index] = *open;
					cx.notify();
				}),
			)
		});
		let clicked = match self.clicked {
			Some(label) => format!("Clicks: {}, the last on {label}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		let open: Vec<&str> = SPLITS
			.iter()
			.zip(self.open)
			.filter(|&(_, open)| open)
			.map(|(&(label, _), _)| label)
			.collect();
		let open = if open.is_empty() {
			"Open: none".to_owned()
		} else {
			format!("Open: {}", open.join(", "))
		};
		div()
			.flex()
			.flex_col()
			.items_start()
			.gap_y(px(8.))
			.children(splits)
			.child(clicked)
			.child(open)
	}
}
