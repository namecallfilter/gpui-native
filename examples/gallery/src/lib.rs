//! Material's theme: buttons that give the app Material's baseline colors or the system's, a
//! swatch 24 dp square of each color role followed by its name, and each style of the type scale.

use gpui::native::SafeAreaElement;
use gpui::prelude::*;
use gpui::{
	App, Application, Div, ReadGlobal, Result, Rgba, Window, WindowHandle, WindowOptions, div, px,
};
use gpui_native_components::{ColorScheme, Colors, Theme, TypeStyle, TypeStyleExt, Typography};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Gallery;

impl Render for Gallery {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let typography = &theme.typography;
		let button = |id, label| {
			div()
				.id(id)
				.px(px(24.))
				.py(px(10.))
				.rounded_full()
				.bg(scheme.primary)
				.text_color(scheme.on_primary)
				.type_style(typography.label_large)
				.child(label)
		};
		div()
			.id("gallery")
			.size_full()
			.safe_area_padding()
			.overflow_y_scroll()
			.p(px(16.))
			.bg(scheme.surface)
			.text_color(scheme.on_surface)
			.type_style(typography.body_medium)
			.child(
				div()
					.flex()
					.gap_x(px(8.))
					.child(button("baseline", "Baseline colors").on_click(|_, _, cx| {
						let colors = Colors::custom(ColorScheme::light(), ColorScheme::dark());
						Theme::set(
							Theme {
								colors,
								..Theme::default()
							},
							cx,
						);
					}))
					.child(
						button("system", "System colors")
							.on_click(|_, _, cx| Theme::set(Theme::default(), cx)),
					),
			)
			.children(roles(&scheme).map(|(name, color)| swatch(name, color)))
			.children(styles(typography).map(|(name, style)| div().type_style(style).child(name)))
	}
}

/// A swatch of `color`, followed by `name`.
fn swatch(name: &'static str, color: Rgba) -> Div {
	div()
		.flex()
		.items_center()
		.gap_x(px(8.))
		.pt(px(8.))
		.child(div().flex_none().size(px(24.)).bg(color))
		.child(name)
}

/// Each role of `scheme`, by its name.
fn roles(scheme: &ColorScheme) -> [(&'static str, Rgba); 48] {
	[
		("primary", scheme.primary),
		("on_primary", scheme.on_primary),
		("primary_container", scheme.primary_container),
		("on_primary_container", scheme.on_primary_container),
		("inverse_primary", scheme.inverse_primary),
		("secondary", scheme.secondary),
		("on_secondary", scheme.on_secondary),
		("secondary_container", scheme.secondary_container),
		("on_secondary_container", scheme.on_secondary_container),
		("tertiary", scheme.tertiary),
		("on_tertiary", scheme.on_tertiary),
		("tertiary_container", scheme.tertiary_container),
		("on_tertiary_container", scheme.on_tertiary_container),
		("background", scheme.background),
		("on_background", scheme.on_background),
		("surface", scheme.surface),
		("on_surface", scheme.on_surface),
		("surface_variant", scheme.surface_variant),
		("on_surface_variant", scheme.on_surface_variant),
		("surface_tint", scheme.surface_tint),
		("inverse_surface", scheme.inverse_surface),
		("inverse_on_surface", scheme.inverse_on_surface),
		("error", scheme.error),
		("on_error", scheme.on_error),
		("error_container", scheme.error_container),
		("on_error_container", scheme.on_error_container),
		("outline", scheme.outline),
		("outline_variant", scheme.outline_variant),
		("scrim", scheme.scrim),
		("surface_bright", scheme.surface_bright),
		("surface_container", scheme.surface_container),
		("surface_container_high", scheme.surface_container_high),
		(
			"surface_container_highest",
			scheme.surface_container_highest,
		),
		("surface_container_low", scheme.surface_container_low),
		("surface_container_lowest", scheme.surface_container_lowest),
		("surface_dim", scheme.surface_dim),
		("primary_fixed", scheme.primary_fixed),
		("primary_fixed_dim", scheme.primary_fixed_dim),
		("on_primary_fixed", scheme.on_primary_fixed),
		("on_primary_fixed_variant", scheme.on_primary_fixed_variant),
		("secondary_fixed", scheme.secondary_fixed),
		("secondary_fixed_dim", scheme.secondary_fixed_dim),
		("on_secondary_fixed", scheme.on_secondary_fixed),
		(
			"on_secondary_fixed_variant",
			scheme.on_secondary_fixed_variant,
		),
		("tertiary_fixed", scheme.tertiary_fixed),
		("tertiary_fixed_dim", scheme.tertiary_fixed_dim),
		("on_tertiary_fixed", scheme.on_tertiary_fixed),
		(
			"on_tertiary_fixed_variant",
			scheme.on_tertiary_fixed_variant,
		),
	]
}

/// Each style of `typography`, by its name.
fn styles(typography: &Typography) -> [(&'static str, TypeStyle); 30] {
	[
		("display_large", typography.display_large),
		("display_medium", typography.display_medium),
		("display_small", typography.display_small),
		("headline_large", typography.headline_large),
		("headline_medium", typography.headline_medium),
		("headline_small", typography.headline_small),
		("title_large", typography.title_large),
		("title_medium", typography.title_medium),
		("title_small", typography.title_small),
		("body_large", typography.body_large),
		("body_medium", typography.body_medium),
		("body_small", typography.body_small),
		("label_large", typography.label_large),
		("label_medium", typography.label_medium),
		("label_small", typography.label_small),
		(
			"display_large_emphasized",
			typography.display_large_emphasized,
		),
		(
			"display_medium_emphasized",
			typography.display_medium_emphasized,
		),
		(
			"display_small_emphasized",
			typography.display_small_emphasized,
		),
		(
			"headline_large_emphasized",
			typography.headline_large_emphasized,
		),
		(
			"headline_medium_emphasized",
			typography.headline_medium_emphasized,
		),
		(
			"headline_small_emphasized",
			typography.headline_small_emphasized,
		),
		("title_large_emphasized", typography.title_large_emphasized),
		(
			"title_medium_emphasized",
			typography.title_medium_emphasized,
		),
		("title_small_emphasized", typography.title_small_emphasized),
		("body_large_emphasized", typography.body_large_emphasized),
		("body_medium_emphasized", typography.body_medium_emphasized),
		("body_small_emphasized", typography.body_small_emphasized),
		("label_large_emphasized", typography.label_large_emphasized),
		(
			"label_medium_emphasized",
			typography.label_medium_emphasized,
		),
		("label_small_emphasized", typography.label_small_emphasized),
	]
}

/// Gives the app Material's expressive theme with the system's colors, and opens its window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Gallery>> {
	Theme::set(Theme::default(), cx);
	cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Gallery))
}
