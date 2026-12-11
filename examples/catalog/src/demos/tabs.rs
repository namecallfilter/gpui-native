//! Primary tabs over pages that a swipe moves between, secondary tabs, and tabs that scroll.

use gpui::components::{PagerState, Tab, TabPager, TabRow};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, Entity, Window, div, px};

use crate::ui::Ui;

/// The pages of the pager: a label and an icon each.
const PAGES: [(&str, Symbol); 3] = [
	("Flights", symbols::SEND),
	("Trips", symbols::MAP),
	("Explore", symbols::LANGUAGE),
];

/// The secondary tabs.
const SECTIONS: [&str; 3] = ["Overview", "Specs", "Reviews"];

/// The scrolling tabs.
const GENRES: [&str; 8] = [
	"Home", "Music", "Movies", "Books", "Games", "Podcasts", "News", "Sports",
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx| Tabs {
		pager: cx.new(|cx| PagerState::new(0, cx)),
		section: 0,
		genre: 0,
	})
	.into()
}

struct Tabs {
	pager: Entity<PagerState>,
	/// The selected secondary tab, by its place in [`SECTIONS`].
	section: usize,
	/// The selected scrolling tab, by its place in [`GENRES`].
	genre: usize,
}

impl Render for Tabs {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let pages = (0..PAGES.len()).map(|index| {
			div()
				.id(("page", index))
				.size_full()
				.overflow_y_scroll()
				.children(ui.rows(6 + index).into_iter().skip(index))
		});
		let tab_pager = TabPager::primary("pager", &self.pager)
			.tabs(
				PAGES
					.iter()
					.map(|&(label, icon)| Tab::new(label, label).icon(icon.svg())),
			)
			.children(pages);
		let sections = SECTIONS.iter().enumerate().map(|(index, &section)| {
			Tab::new(section, section).on_click(cx.listener(move |tabs, _, _, cx| {
				tabs.section = index;
				cx.notify();
			}))
		});
		let genres = GENRES.iter().enumerate().map(|(index, &genre)| {
			Tab::new(genre, genre).on_click(cx.listener(move |tabs, _, _, cx| {
				tabs.genre = index;
				cx.notify();
			}))
		});
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Primary, with pages",
				"Tap a tab, or swipe the pages sideways; the indicator follows.",
				ui.frame(px(360.)).child(tab_pager.size_full()),
			))
			.child(
				ui.sample(
					"Secondary",
					"For sections within one destination.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(16.))
						.child(
							div()
								.mx(px(-20.))
								.child(TabRow::secondary("sections", self.section).tabs(sections)),
						)
						.child(ui.caption(format!("Showing {}", SECTIONS[self.section]))),
				),
			)
			.child(
				ui.sample(
					"Scrollable",
					"Tabs that do not fit scroll sideways, and the row keeps the selected one in view.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(16.))
						.child(
							div().mx(px(-20.)).child(
								TabRow::primary_scrollable("genres", self.genre).tabs(genres),
							),
						)
						.child(ui.caption(format!("Showing {}", GENRES[self.genre]))),
				),
			)
	}
}
