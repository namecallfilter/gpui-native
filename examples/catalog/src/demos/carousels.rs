//! A multi-browse carousel and a centered hero carousel of expressive tiles.

use gpui::components::{Carousel, MaterialShape, TypeStyleExt};
use gpui::prelude::*;
use gpui::{AnyElement, AnyView, App, ElementId, Rgba, SharedString, Window, div, px};

use crate::ui::{Ui, filled};

/// The items of each carousel, and the shape each shows.
const ITEMS: [(&str, MaterialShape); 8] = [
	("Coast", MaterialShape::Sunny),
	("Forest", MaterialShape::Clover8Leaf),
	("Desert", MaterialShape::Arch),
	("Glacier", MaterialShape::Gem),
	("Meadow", MaterialShape::Flower),
	("Canyon", MaterialShape::Cookie6Sided),
	("Lagoon", MaterialShape::Puffy),
	("Summit", MaterialShape::Triangle),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Carousels { opened: None }).into()
}

struct Carousels {
	opened: Option<SharedString>,
}

impl Carousels {
	fn items(carousel: &'static str, ui: &Ui, cx: &Context<Self>) -> Vec<AnyElement> {
		let colors = [
			(
				ui.scheme.primary_container,
				ui.scheme.primary,
				ui.scheme.on_primary_container,
			),
			(
				ui.scheme.secondary_container,
				ui.scheme.secondary,
				ui.scheme.on_secondary_container,
			),
			(
				ui.scheme.tertiary_container,
				ui.scheme.tertiary,
				ui.scheme.on_tertiary_container,
			),
		];
		ITEMS
			.iter()
			.enumerate()
			.map(|(index, &(name, shape))| {
				let (container, accent, text): (Rgba, Rgba, Rgba) = colors[index % colors.len()];
				div()
					.id(ElementId::Name(format!("{carousel} {name}").into()))
					.relative()
					.size_full()
					.overflow_hidden()
					.bg(container)
					.on_click(cx.listener(move |carousels, _, _, cx| {
						carousels.opened = Some(name.into());
						cx.notify();
					}))
					.child(
						div()
							.absolute()
							.right(px(-30.))
							.top(px(-20.))
							.child(filled(shape, accent).size(px(170.))),
					)
					.child(
						div()
							.absolute()
							.left(px(16.))
							.bottom(px(14.))
							.type_style(ui.type_scale.title_medium_emphasized)
							.text_color(text)
							.child(name),
					)
					.into_any_element()
			})
			.collect()
	}
}

impl Render for Carousels {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let opened = match &self.opened {
			Some(name) => format!("Opened {name}"),
			None => "Tap an item".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Multi-browse",
					"Large, medium and small items at once; items grow and shrink as they scroll.",
					Carousel::multi_browse("browse", px(186.))
						.item_spacing(px(8.))
						.h(px(196.))
						.children(Self::items("browse", &ui, cx)),
				),
			)
			.child(
				ui.sample(
					"Hero",
					"One large item in focus, centered, with a glimpse of the next.",
					div()
						.flex()
						.flex_col()
						.gap_y(px(12.))
						.child(
							Carousel::centered_hero("hero", None)
								.item_spacing(px(8.))
								.h(px(220.))
								.children(Self::items("hero", &ui, cx)),
						)
						.child(ui.status(opened)),
				),
			)
	}
}
