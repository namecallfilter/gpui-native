//! Short navigation bars, each of which selects the item clicked, at first the first: one with each
//! item's icon above its label, and one with each item's icon before its label, whose last item is
//! disabled. A line under them counts the clicks and says which item was clicked last.

use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px, svg};
use gpui_native_components::{ShortNavigationBar, ShortNavigationBarItem};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Navigation bars",
	view,
};

/// The labels of the items with their icon above their label, and their icons.
const TOP: [(&str, &str); 3] = [
	("Add", "icons/add.svg"),
	("Search", "icons/search.svg"),
	("Close", "icons/close.svg"),
];

/// The label of the disabled item.
const DISABLED: &str = "Disabled";

/// The labels of the items with their icon before their label, and their icons, of which the last
/// is disabled.
const START: [(&str, &str); 3] = [
	("New", "icons/add.svg"),
	("Find", "icons/search.svg"),
	(DISABLED, "icons/close.svg"),
];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| NavigationBars {
		selected: [0; 2],
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct NavigationBars {
	/// The item selected in each bar, by its place in the bar.
	selected: [usize; 2],
	/// How many times the items were clicked.
	clicks: u32,
	/// The label of the item clicked last.
	clicked: Option<&'static str>,
}

impl NavigationBars {
	/// The items of the bar at `bar`, made from `items`' labels and icons, each of which selects
	/// itself when it is clicked.
	fn items(
		&self, bar: usize, items: [(&'static str, &'static str); 3], cx: &mut Context<Self>,
	) -> Vec<ShortNavigationBarItem> {
		items
			.into_iter()
			.enumerate()
			.map(|(index, (label, icon))| {
				let selected = index == self.selected[bar];
				ShortNavigationBarItem::new(label, label, svg().path(icon), selected)
					.disabled(label == DISABLED)
					.on_click(cx.listener(move |bars, _, _, cx| {
						bars.selected[bar] = index;
						bars.clicks += 1;
						bars.clicked = Some(label);
						cx.notify();
					}))
			})
			.collect()
	}
}

impl Render for NavigationBars {
	fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let top = self.items(0, TOP, cx);
		let start = self
			.items(1, START, cx)
			.into_iter()
			.map(ShortNavigationBarItem::icon_at_start);
		let line = match self.clicked {
			Some(label) => format!("Clicks: {}, the last on {label}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.child(ShortNavigationBar::new().items(top))
			.child(ShortNavigationBar::new().items(start))
			.child(line)
	}
}
