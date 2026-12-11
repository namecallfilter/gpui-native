//! Cards of each kind, a card with media and actions, and a disabled card.

use gpui::components::{Button, Card, MaterialShape, TypeStyleExt};
use gpui::prelude::*;
use gpui::{
	AnyView, App, ClickEvent, Div, ElementId, SharedString, Window, div,
	material_symbols as symbols, px,
};

use crate::component::Category;
use crate::ui::{Ui, emblem, filled};

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Cards { opened: None }).into()
}

struct Cards {
	opened: Option<SharedString>,
}

impl Cards {
	fn open(
		title: &'static str, cx: &Context<Self>,
	) -> impl Fn(&ClickEvent, &mut Window, &mut App) + 'static {
		cx.listener(move |cards, _, _, cx| {
			cards.opened = Some(title.into());
			cx.notify();
		})
	}

	/// The content of a card in the list of kinds: an emblem beside `title` and `text`.
	fn row(ui: &Ui, shape: MaterialShape, title: &'static str, text: &'static str) -> Div {
		let accent = ui.accent(Category::Containment);
		div()
			.flex()
			.items_center()
			.gap_x(px(16.))
			.p(px(16.))
			.child(emblem(
				shape,
				symbols::IMAGE,
				accent.container,
				accent.on_container,
				px(56.),
			))
			.child(
				div()
					.flex()
					.flex_col()
					.flex_1()
					.min_w_0()
					.child(div().type_style(ui.type_scale.title_medium).child(title))
					.child(
						div()
							.type_style(ui.type_scale.body_medium)
							.text_color(ui.scheme.on_surface_variant)
							.child(text),
					),
			)
	}

	fn media(ui: &Ui, cx: &Context<Self>) -> Card {
		let art =
			div()
				.relative()
				.h(px(160.))
				.overflow_hidden()
				.rounded(ui.shapes.medium)
				.bg(ui.scheme.tertiary_container)
				.child(
					div()
						.absolute()
						.left(px(-24.))
						.top(px(-32.))
						.child(filled(MaterialShape::Sunny, ui.scheme.tertiary).size(px(140.))),
				)
				.child(
					div().absolute().right(px(24.)).bottom(px(-40.)).child(
						filled(MaterialShape::Clover4Leaf, ui.scheme.primary).size(px(150.)),
					),
				)
				.child(
					div()
						.absolute()
						.right(px(150.))
						.top(px(64.))
						.child(filled(MaterialShape::Pill, ui.scheme.secondary).size(px(48.))),
				);
		Card::elevated("media")
			.on_click(Self::open("Glass studio", cx))
			.child(div().p(px(8.)).child(art))
			.child(
				div()
					.flex()
					.flex_col()
					.gap_y(px(4.))
					.px(px(16.))
					.pt(px(8.))
					.child(
						div()
							.type_style(ui.type_scale.title_large)
							.child("Glass studio"),
					)
					.child(
						div()
							.type_style(ui.type_scale.body_medium)
							.text_color(ui.scheme.on_surface_variant)
							.child(
								"Hand-blown pieces in the colors of the coast. Workshops every weekend.",
							),
					),
			)
			.child(
				div()
					.flex()
					.justify_end()
					.gap_x(px(8.))
					.p(px(16.))
					.child(
						Button::outlined("share", "Share")
							.icon(symbols::SHARE.svg())
							.on_click(Self::open("Share", cx)),
					)
					.child(Button::filled("book", "Book").on_click(Self::open("Book", cx))),
			)
	}
}

impl Render for Cards {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let kind = |id: &'static str, card: fn(ElementId) -> Card, shape, title, text| {
			card(id.into())
				.on_click(Self::open(title, cx))
				.child(Self::row(&ui, shape, title, text))
		};
		let opened = match &self.opened {
			Some(card) => format!("Opened {card}"),
			None => "Tap a card".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Kinds",
				"Filled cards sit on a tonal surface, elevated ones cast a shadow, and outlined ones draw a border.",
				div()
					.flex()
					.flex_col()
					.gap_y(px(12.))
					.child(kind("filled", Card::filled, MaterialShape::Cookie9Sided, "Filled", "Subtle separation from the background"))
					.child(kind("elevated", Card::elevated, MaterialShape::Gem, "Elevated", "More separation, with a shadow"))
					.child(kind("outlined", Card::outlined, MaterialShape::Arch, "Outlined", "A boundary that draws no attention"))
					.child(ui.status(opened)),
			))
			.child(ui.sample("Media and actions", "A card can hold media, text and buttons; the whole card opens it.", Self::media(&ui, cx)))
			.child(ui.sample(
				"Disabled",
				"A disabled card takes no touches and fades its content.",
				Card::outlined("disabled")
					.disabled(true)
					.on_click(Self::open("Disabled", cx))
					.child(Self::row(&ui, MaterialShape::Ghostish, "Unavailable", "This one can't be opened")),
			))
	}
}
