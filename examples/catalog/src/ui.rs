//! The catalog's own visual vocabulary, built from the theme's roles alone: the panels that hold a
//! demo's samples, the shaped tiles that stand for components, and a full-screen frame for demos
//! that need the whole window.

use std::rc::Rc;

use gpui::components::{ColorScheme, MaterialShape, Shapes, Theme, TypeStyleExt, Typography};
use gpui::material_symbols::Symbol;
use gpui::native::{Overlay, StyledExt, overlay};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Canvas, Div, PathBuilder, Pixels, ReadGlobal, Rgba, SharedString, Svg, Window,
	canvas, div, px,
};

use crate::component::{Category, Component};

/// The theme's roles as a render reads them, with the catalog's way of laying them out.
pub(crate) struct Ui {
	pub(crate) scheme: Rc<ColorScheme>,
	pub(crate) type_scale: Typography,
	pub(crate) shapes: Shapes,
}

/// The space between a sample panel's edge and the samples in it.
const PANEL_PADDING: Pixels = px(20.);

/// The colors of a category's tiles: a container, the shape on it and the icon on the shape.
#[derive(Debug, Clone, Copy)]
pub(crate) struct Accent {
	pub(crate) container: Rgba,
	pub(crate) on_container: Rgba,
	pub(crate) shape: Rgba,
	pub(crate) on_shape: Rgba,
}

impl Ui {
	pub(crate) fn of(window: &Window, cx: &App) -> Self {
		let theme = Theme::global(cx);
		Self {
			scheme: theme.colors.scheme(window),
			type_scale: theme.typography.clone(),
			shapes: theme.shapes,
		}
	}

	/// A block of a demo: `title` and `caption` over a panel that holds `samples`, in a column.
	pub(crate) fn sample(
		&self, title: impl Into<SharedString>, caption: impl Into<SharedString>,
		samples: impl IntoElement,
	) -> Div {
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.child(
				div()
					.px(px(4.))
					.text_color(self.scheme.on_surface)
					.type_style(self.type_scale.title_medium_emphasized)
					.child(title.into()),
			)
			.child(self.caption(caption).px(px(4.)))
			.child(
				div()
					.mt(px(4.))
					.p(PANEL_PADDING)
					.flex()
					.flex_col()
					.gap_y(px(16.))
					.rounded(self.shapes.extra_large)
					.bg(self.scheme.surface)
					.border(px(1.))
					.border_overlay()
					.border_color(self.scheme.outline_variant)
					.text_color(self.scheme.on_surface)
					.type_style(self.type_scale.body_medium)
					.child(samples),
			)
	}

	/// A line of supporting text.
	/// A column as wide as the sample panel it is in, for rows that reach the panel's edges as list
	/// items do.
	pub(crate) fn full_width() -> Div {
		div().flex().flex_col().mx(-PANEL_PADDING)
	}

	/// A full-width column that also reaches the panel's top edge, cut to its corners, for samples
	/// with a surface of their own.
	pub(crate) fn flush_top(&self) -> Div {
		Self::full_width()
			.mt(-PANEL_PADDING)
			.rounded_t(self.shapes.extra_large)
			.overflow_hidden()
	}

	pub(crate) fn caption(&self, text: impl Into<SharedString>) -> Div {
		div()
			.text_color(self.scheme.on_surface_variant)
			.type_style(self.type_scale.body_medium)
			.child(text.into())
	}

	/// A small label over a group of samples in a panel.
	pub(crate) fn label(&self, text: impl Into<SharedString>) -> Div {
		div()
			.text_color(self.scheme.on_surface_variant)
			.type_style(self.type_scale.label_large)
			.child(text.into())
	}

	/// A pill that reads out what a demo last heard, such as the button clicked last.
	pub(crate) fn status(&self, text: impl Into<SharedString>) -> Div {
		div().flex().child(
			div()
				.px(px(12.))
				.py(px(6.))
				.rounded_full()
				.bg(self.scheme.secondary_container)
				.text_color(self.scheme.on_secondary_container)
				.type_style(self.type_scale.label_large)
				.child(text.into()),
		)
	}

	/// `symbol` at 24 dp in the on surface variant color, as a list item's leading icon is.
	pub(crate) fn icon(&self, symbol: Symbol) -> Svg {
		symbol
			.svg()
			.size(px(24.))
			.text_color(self.scheme.on_surface_variant)
	}

	/// The colors of `category`'s tiles.
	pub(crate) fn accent(&self, category: Category) -> Accent {
		let scheme = &self.scheme;
		match category {
			Category::Actions | Category::Communication | Category::Foundations => Accent {
				container: scheme.primary_container,
				on_container: scheme.on_primary_container,
				shape: scheme.primary,
				on_shape: scheme.on_primary,
			},
			Category::Containment | Category::Navigation => Accent {
				container: scheme.secondary_container,
				on_container: scheme.on_secondary_container,
				shape: scheme.secondary,
				on_shape: scheme.on_secondary,
			},
			Category::Selection | Category::TextInputs => Accent {
				container: scheme.tertiary_container,
				on_container: scheme.on_tertiary_container,
				shape: scheme.tertiary,
				on_shape: scheme.on_tertiary,
			},
		}
	}

	/// `component`'s icon on its shape, `size` across, in its category's colors.
	pub(crate) fn emblem(&self, component: Component, size: Pixels) -> Div {
		let accent = self.accent(component.category());
		emblem(
			component.shape(),
			component.icon(),
			accent.shape,
			accent.on_shape,
			size,
		)
	}

	/// A frame of `height` for a demo that shows a piece of a screen, such as a bar over content,
	/// rounded and outlined as a small window is.
	pub(crate) fn frame(&self, height: Pixels) -> Div {
		div()
			.relative()
			.w_full()
			.h(height)
			.flex()
			.flex_col()
			.overflow_hidden()
			.rounded(self.shapes.large)
			.border_1()
			.border_color(self.scheme.outline_variant)
			.bg(self.scheme.surface)
			.text_color(self.scheme.on_surface)
	}

	/// A screen over the whole window, for a demo of a component that belongs at its edges, such as
	/// a navigation bar, which back closes as a screen's own back does.
	pub(crate) fn full_screen(&self) -> Overlay {
		overlay()
			.modal()
			.bg(self.scheme.surface)
			.text_color(self.scheme.on_surface)
			.type_style(self.type_scale.body_large)
	}

	/// Placeholder content for a frame or a full screen: `count` rows of a headline and a line of
	/// supporting text, each with an avatar of the theme's containers.
	pub(crate) fn rows(&self, count: usize) -> Vec<AnyElement> {
		let containers = [
			(
				self.scheme.primary_container,
				self.scheme.on_primary_container,
			),
			(
				self.scheme.secondary_container,
				self.scheme.on_secondary_container,
			),
			(
				self.scheme.tertiary_container,
				self.scheme.on_tertiary_container,
			),
		];
		(0..count)
			.map(|row| {
				let (container, on_container) = containers[row % containers.len()];
				let (title, line) = SAMPLE_ROWS[row % SAMPLE_ROWS.len()];
				div()
					.flex()
					.items_center()
					.gap_x(px(16.))
					.px(px(16.))
					.py(px(12.))
					.child(
						div()
							.flex()
							.flex_none()
							.items_center()
							.justify_center()
							.size(px(40.))
							.rounded_full()
							.bg(container)
							.text_color(on_container)
							.type_style(self.type_scale.title_medium)
							.child(&title[..1]),
					)
					.child(
						div()
							.flex()
							.flex_col()
							.min_w_0()
							.child(
								div()
									.type_style(self.type_scale.body_large)
									.text_color(self.scheme.on_surface)
									.child(title),
							)
							.child(
								div()
									.truncate()
									.type_style(self.type_scale.body_medium)
									.text_color(self.scheme.on_surface_variant)
									.child(line),
							),
					)
					.into_any_element()
			})
			.collect()
	}
}

/// The rows of placeholder content.
const SAMPLE_ROWS: [(&str, &str); 8] = [
	(
		"Ali Connors",
		"Brunch this weekend? I'll be in your neighborhood",
	),
	(
		"Summer BBQ",
		"Wish I could come, but I'm out of town this weekend",
	),
	(
		"Sandra Adams",
		"Do you have Paris recommendations? Have you ever been?",
	),
	(
		"Trevor Hansen",
		"Have any ideas about what we should get Heidi?",
	),
	(
		"Britta Holt",
		"We should eat this: grate, squash, corn and tomatillo tacos",
	),
	(
		"Oui oui",
		"Thinking of a trip to France, any must-see spots?",
	),
	(
		"Birthday gift",
		"Ideas on what to get for the party next week",
	),
	("Recipe to try", "A slow-cooked ragu that is worth the wait"),
];

/// `symbol` in `on_shape` on `shape` in `color`, `size` across.
pub(crate) fn emblem(
	shape: MaterialShape, symbol: Symbol, color: Rgba, on_shape: Rgba, size: Pixels,
) -> Div {
	div()
		.relative()
		.flex_none()
		.size(size)
		.child(filled(shape, color).absolute().inset_0())
		.child(
			div()
				.absolute()
				.inset_0()
				.flex()
				.items_center()
				.justify_center()
				.child(symbol.svg().size(size * 0.45).text_color(on_shape)),
		)
}

/// A canvas that fills `shape` in `color` across its bounds.
pub(crate) fn filled(shape: MaterialShape, color: Rgba) -> Canvas<()> {
	let polygon = shape.polygon();
	canvas(
		|_, _, _| (),
		move |bounds, (), window, _| {
			let mut builder = PathBuilder::fill();
			polygon.add_to(&mut builder, bounds);
			let path = builder
				.build()
				.expect("Material's shapes have finite points");
			window.paint_path(path, color);
		},
	)
}
