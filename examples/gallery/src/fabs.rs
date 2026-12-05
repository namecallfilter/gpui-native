//! A FAB of each size, which its size labels, each showing the gallery's icon. A line under them
//! counts the clicks and says which FAB was clicked last, by its label.

use gpui::prelude::*;
use gpui::{AnyView, App, ElementId, SharedString, Svg, Window, div, px, svg};
use gpui_native_components::FloatingActionButton;

use crate::Section;

pub(crate) const SECTION: Section = Section { name: "FABs", view };

/// What makes a FAB of one size, from its id, its label and its icon.
type Size = fn(ElementId, SharedString, Svg) -> FloatingActionButton;

/// The sizes of FAB, by label.
const SIZES: [(&str, Size); 4] = [
	("FAB", FloatingActionButton::new),
	("Small FAB", FloatingActionButton::small),
	("Medium FAB", FloatingActionButton::medium),
	("Large FAB", FloatingActionButton::large),
];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Fabs {
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct Fabs {
	/// How many times the FABs were clicked.
	clicks: u32,
	/// The label of the FAB that was clicked last.
	clicked: Option<&'static str>,
}

impl Render for Fabs {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let fabs = SIZES.map(|(label, fab)| {
			fab(label.into(), label.into(), svg().path("icons/add.svg")).on_click(cx.listener(
				move |fabs, _, _, cx| {
					fabs.clicks += 1;
					fabs.clicked = Some(label);
					cx.notify();
				},
			))
		});
		let clicked = match self.clicked {
			Some(label) => format!("Clicks: {}, the last on {label}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.child(div().flex().items_center().gap_x(px(16.)).children(fabs))
			.child(clicked)
	}
}
