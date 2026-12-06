//! A wide navigation rail, collapsed at first, whose header is a button that expands and collapses
//! it, and each of whose items selects itself when it is clicked, at first the first. Its last item
//! is disabled, and one label is long enough to widen the expanded rail past its least width. Beside
//! the rail, a line counts the clicks and says which item was clicked last.

use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px, svg};
use gpui_native_components::{IconButton, WideNavigationRail, WideNavigationRailItem};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Navigation rails",
	view,
};

/// The label of the disabled item.
const DISABLED: &str = "Disabled";

/// The labels of the items and their icons, of which the last is disabled.
const ITEMS: [(&str, &str); 4] = [
	("Add", "icons/add.svg"),
	("Search all your files", "icons/search.svg"),
	("Close", "icons/close.svg"),
	(DISABLED, "icons/close.svg"),
];

/// How tall the rail is, in dp.
const HEIGHT: f32 = 480.;

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| NavigationRails {
		expanded: false,
		selected: 0,
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct NavigationRails {
	expanded: bool,
	/// The selected item, by its place in the rail.
	selected: usize,
	/// How many times the items were clicked.
	clicks: u32,
	/// The label of the item clicked last.
	clicked: Option<&'static str>,
}

impl Render for NavigationRails {
	fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let toggle = if self.expanded { "Collapse" } else { "Expand" };
		let header = IconButton::standard("toggle", toggle, svg().path("icons/menu.svg")).on_click(
			cx.listener(|rails, _, _, cx| {
				rails.expanded = !rails.expanded;
				cx.notify();
			}),
		);
		let items = ITEMS.into_iter().enumerate().map(|(index, (label, icon))| {
			WideNavigationRailItem::new(label, label, svg().path(icon), index == self.selected)
				.disabled(label == DISABLED)
				.on_click(cx.listener(move |rails, _, _, cx| {
					rails.selected = index;
					rails.clicks += 1;
					rails.clicked = Some(label);
					cx.notify();
				}))
		});
		let line = match self.clicked {
			Some(label) => format!("Clicks: {}, the last on {label}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		div()
			.flex()
			.h(px(HEIGHT))
			.child(
				WideNavigationRail::new("rail")
					.expanded(self.expanded)
					.header(header)
					.items(items),
			)
			.child(div().p(px(16.)).child(line))
	}
}
