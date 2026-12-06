//! Rows of tabs, each of which selects the tab clicked, at first the first: a primary row, a
//! primary row with an icon above each tab's text, a secondary row, a primary row with an icon
//! before each tab's text whose last tab is disabled, and a secondary row whose unselected tabs are
//! in the theme's on surface variant color. A line under them counts the clicks and says which tab
//! was clicked last.

use gpui::prelude::*;
use gpui::{AnyView, App, ReadGlobal, Window, div, px, svg};
use gpui_native_components::{Tab, TabRow, Theme};

use crate::Section;

pub(crate) const SECTION: Section = Section { name: "Tabs", view };

/// The texts of the primary row's tabs.
const PRIMARY: [&str; 3] = ["Flights", "Trips", "Explore"];

/// The texts of the tabs with an icon above their text, and their icons.
const ICONS: [(&str, &str); 3] = [
	("New", "icons/add.svg"),
	("More", "icons/arrow_down.svg"),
	("Close", "icons/close.svg"),
];

/// The texts of the secondary row's tabs.
const SECONDARY: [&str; 3] = ["Overview", "Specifications", "Reviews"];

/// The text of the disabled tab.
const DISABLED: &str = "Disabled";

/// The texts of the tabs with an icon before their text, and their icons, of which the last is
/// disabled.
const LEADING: [(&str, &str); 3] = [
	("Add", "icons/add.svg"),
	("Expand", "icons/arrow_down.svg"),
	(DISABLED, "icons/close.svg"),
];

/// The texts of the tabs whose unselected ones are in on surface variant.
const VARIANT: [&str; 3] = ["Day", "Week", "Month"];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Tabs {
		selected: [0; 5],
		clicks: 0,
		clicked: None,
	})
	.into()
}

struct Tabs {
	/// The tab selected in each row, by its place in the row.
	selected: [usize; 5],
	/// How many times the tabs were clicked.
	clicks: u32,
	/// The text of the tab clicked last.
	clicked: Option<&'static str>,
}

/// `tabs`, each with its text, as the row at `row` shows them, each of which selects itself when it
/// is clicked.
fn selecting(
	row: usize, tabs: impl IntoIterator<Item = (&'static str, Tab)>, cx: &mut Context<Tabs>,
) -> Vec<Tab> {
	tabs.into_iter()
		.enumerate()
		.map(|(index, (text, tab))| {
			tab.on_click(cx.listener(move |tabs, _, _, cx| {
				tabs.selected[row] = index;
				tabs.clicks += 1;
				tabs.clicked = Some(text);
				cx.notify();
			}))
		})
		.collect()
}

impl Render for Tabs {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let variant = Theme::global(cx).colors.scheme(window).on_surface_variant;
		let text = |text: &'static str| (text, Tab::new(text, text));
		let primary = selecting(0, PRIMARY.map(text), cx);
		let with_icons =
			ICONS.map(|(text, icon)| (text, Tab::new(text, text).icon(svg().path(icon))));
		let with_icons = selecting(1, with_icons, cx);
		let secondary = selecting(2, SECONDARY.map(text), cx);
		let leading = LEADING.map(|(text, icon)| {
			let tab = Tab::leading_icon(text, text, svg().path(icon));
			(text, tab.disabled(text == DISABLED))
		});
		let leading = selecting(3, leading, cx);
		let in_variant =
			VARIANT.map(|text| (text, Tab::new(text, text).unselected_content_color(variant)));
		let in_variant = selecting(4, in_variant, cx);
		let line = match self.clicked {
			Some(text) => format!("Clicks: {}, the last on {text}", self.clicks),
			None => "Clicks: 0".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.child(TabRow::primary(self.selected[0]).tabs(primary))
			.child(TabRow::primary(self.selected[1]).tabs(with_icons))
			.child(TabRow::secondary(self.selected[2]).tabs(secondary))
			.child(TabRow::primary(self.selected[3]).tabs(leading))
			.child(TabRow::secondary(self.selected[4]).tabs(in_variant))
			.child(line)
	}
}
