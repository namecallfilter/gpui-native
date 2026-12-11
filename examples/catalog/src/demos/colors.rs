//! The color roles of the theme's scheme as it is now: each pair of a color and the color of what
//! goes on it, and the surfaces from the dimmest to the brightest.

use gpui::components::{ColorScheme, TypeStyleExt};
use gpui::prelude::*;
use gpui::{AnyView, App, Div, Rgba, Window, div, px};

use crate::ui::Ui;

/// A role that content goes on: its name, and its color and that of its content in a scheme.
type Pair = (&'static str, fn(&ColorScheme) -> (Rgba, Rgba));

/// The accent roles, in groups of a color and its container.
const ACCENTS: [(&str, [Pair; 2]); 4] = [
	("Primary", [
		("Primary", |s| (s.primary, s.on_primary)),
		("Primary container", |s| {
			(s.primary_container, s.on_primary_container)
		}),
	]),
	("Secondary", [
		("Secondary", |s| (s.secondary, s.on_secondary)),
		("Secondary container", |s| {
			(s.secondary_container, s.on_secondary_container)
		}),
	]),
	("Tertiary", [
		("Tertiary", |s| (s.tertiary, s.on_tertiary)),
		("Tertiary container", |s| {
			(s.tertiary_container, s.on_tertiary_container)
		}),
	]),
	("Error", [
		("Error", |s| (s.error, s.on_error)),
		("Error container", |s| {
			(s.error_container, s.on_error_container)
		}),
	]),
];

/// The surfaces, from the dimmest to the brightest, each with the color of text on it.
const SURFACES: [Pair; 8] = [
	("Surface dim", |s| (s.surface_dim, s.on_surface)),
	("Surface", |s| (s.surface, s.on_surface)),
	("Surface bright", |s| (s.surface_bright, s.on_surface)),
	("Container lowest", |s| {
		(s.surface_container_lowest, s.on_surface)
	}),
	("Container low", |s| (s.surface_container_low, s.on_surface)),
	("Container", |s| (s.surface_container, s.on_surface)),
	("Container high", |s| {
		(s.surface_container_high, s.on_surface)
	}),
	("Container highest", |s| {
		(s.surface_container_highest, s.on_surface)
	}),
];

/// The roles that are the same in light and dark themes, and the inverse roles.
const OTHERS: [Pair; 6] = [
	("Primary fixed", |s| (s.primary_fixed, s.on_primary_fixed)),
	("Secondary fixed", |s| {
		(s.secondary_fixed, s.on_secondary_fixed)
	}),
	("Tertiary fixed", |s| {
		(s.tertiary_fixed, s.on_tertiary_fixed)
	}),
	("Inverse surface", |s| {
		(s.inverse_surface, s.inverse_on_surface)
	}),
	("Outline", |s| (s.outline, s.surface)),
	("Outline variant", |s| (s.outline_variant, s.on_surface)),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Colors).into()
}

struct Colors;

/// `color` as a hex code.
fn hex(color: Rgba) -> String {
	format!("#{:06X}", u32::from(color) >> 8)
}

/// A tile of `pair`'s color, with its name and hex code in the color of its content, `height`
/// tall.
fn swatch(ui: &Ui, (name, colors): Pair, height: f32) -> Div {
	let (color, on_color) = colors(&ui.scheme);
	div()
		.flex_1()
		.min_w_0()
		.h(px(height))
		.p(px(12.))
		.flex()
		.flex_col()
		.justify_between()
		.bg(color)
		.text_color(on_color)
		.child(div().type_style(ui.type_scale.label_large).child(name))
		.child(
			div()
				.type_style(ui.type_scale.label_small)
				.child(hex(color)),
		)
}

impl Render for Colors {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let accents = ACCENTS.map(|(_, [color, container])| {
			div()
				.flex()
				.overflow_hidden()
				.rounded(ui.shapes.large)
				.child(swatch(&ui, color, 88.))
				.child(swatch(&ui, container, 88.))
		});
		let surfaces = SURFACES.chunks(2).map(|pair| {
			div()
				.flex()
				.children(pair.iter().map(|&surface| swatch(&ui, surface, 64.)))
		});
		let others = OTHERS.chunks(2).map(|pair| {
			div()
				.flex()
				.children(pair.iter().map(|&other| swatch(&ui, other, 72.)))
		});
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Accent colors",
				"Each color comes with the color of what goes on it. Change the theme to see every role follow.",
				div().flex().flex_col().gap_y(px(8.)).children(accents),
			))
			.child(ui.sample(
				"Surfaces",
				"Containers of rising emphasis, the same hue and further from the background.",
				div()
					.flex()
					.flex_col()
					.overflow_hidden()
					.rounded(ui.shapes.large)
					.border_1()
					.border_color(ui.scheme.outline_variant)
					.children(surfaces),
			))
			.child(ui.sample(
				"Fixed, inverse and outlines",
				"Fixed colors stay the same in light and dark themes; inverse ones stand out from them.",
				div().flex().flex_col().overflow_hidden().rounded(ui.shapes.large).children(others),
			))
	}
}
