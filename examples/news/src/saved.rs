//! The Saved screen: the stories saved for later, the last saved first, or a word on how to save
//! one while there are none.

use gpui::components::{Button, Theme, TypeStyleExt};
use gpui::material_symbols::BOOKMARK;
use gpui::prelude::*;
use gpui::{App, Div, Entity, ReadGlobal, Stateful, Window, div, px};

use crate::article::Article;
use crate::cards::{self, ClickHandler};
use crate::library::Library;

/// The screen, whose rows `open` their stories and whose button, while nothing is saved, goes to
/// the feed with `browse`.
pub fn screen(
	library: &Entity<Library>, shown: Option<&'static Article>,
	open: &dyn Fn(&'static Article) -> ClickHandler, browse: ClickHandler, window: &Window,
	cx: &App,
) -> Stateful<Div> {
	let saved = library.read(cx).saved();
	let count = match saved.len() {
		1 => "1 story for later".to_owned(),
		count => format!("{count} stories for later"),
	};
	let rows = saved.iter().map(|&article| {
		let selected = shown.is_some_and(|shown| shown.slug == article.slug);
		cards::story_row(article, selected, library, open(article), window, cx)
	});
	div()
		.id("saved")
		.size_full()
		.overflow_y_scroll()
		.child(cards::heading("Saved", &count, window, cx))
		.children(rows)
		.when(saved.is_empty(), |screen| {
			screen.child(empty(browse, window, cx))
		})
}

fn empty(browse: ClickHandler, window: &Window, cx: &App) -> Div {
	let theme = Theme::global(cx);
	let scheme = theme.colors.scheme(window);
	div()
		.flex()
		.flex_col()
		.items_center()
		.gap(px(12.))
		.px(px(32.))
		.pt(px(48.))
		.child(
			div()
				.size(px(96.))
				.flex()
				.items_center()
				.justify_center()
				.rounded_full()
				.bg(scheme.secondary_container)
				.child(
					BOOKMARK
						.svg()
						.size(px(40.))
						.text_color(scheme.on_secondary_container),
				),
		)
		.child(
			div()
				.font_family(cards::SERIF)
				.type_style(theme.typography.headline_small)
				.text_color(scheme.on_surface)
				.child("Nothing saved yet"),
		)
		.child(
			div()
				.type_style(theme.typography.body_medium)
				.text_color(scheme.on_surface_variant)
				.text_center()
				.child("Tap the bookmark on any story to keep it here, ready for later."),
		)
		.child(Button::tonal("browse", "Browse stories").on_click(browse))
}
