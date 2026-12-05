// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Surface.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ButtonSmallTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ElevatedButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ElevationTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledTonalButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/OutlinedButtonTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/TextButtonTokens.kt`.
//
// Copyright 2021 The Android Open Source Project
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

//! Material's buttons.

use std::fmt;

use gpui::native::{
	AccessibleElement, Animated, RippleElement, Role, StyledExt, TouchTargetElement,
	TransitionElement, WindowExt,
};
use gpui::prelude::*;
use gpui::{
	App, ClickEvent, ElementId, Hsla, Pixels, ReadGlobal, Refineable, Rgba, SharedString,
	StyleRefinement, Svg, Window, div, px, transparent_black,
};

use crate::{ColorScheme, Theme, TypeStyle, TypeStyleExt, state};

/// The height of a button's container, in dp.
const CONTAINER_HEIGHT: f32 = 40.;

/// The least width of a button, in dp.
const MIN_WIDTH: f32 = 58.;

/// The space between a button's container and its content at the start, in dp.
const LEADING_SPACE: f32 = 16.;

/// The space between a button's container and its content at the end, in dp.
const TRAILING_SPACE: f32 = 16.;

/// The space between a button's container and its content at the top and the bottom, in dp.
const VERTICAL_PADDING: f32 = 10.;

/// The size of a button's icon, in dp.
const ICON_SIZE: f32 = 20.;

/// The space between a button's icon and its label, in dp.
const ICON_LABEL_SPACE: f32 = 8.;

/// The width of an outlined button's outline, in dp.
const OUTLINED_OUTLINE_WIDTH: f32 = 1.;

/// The least width and height, in dp, of the box that a component that can be clicked takes up
/// and takes touches in.
const MINIMUM_INTERACTIVE_SIZE: f32 = 48.;

/// The opacity of a disabled button's content.
const DISABLED_CONTENT_OPACITY: f32 = 0.38;

/// How far an elevated button's container is above its parent, in dp, while it is enabled.
const ELEVATED_CONTAINER_ELEVATION: f32 = 1.;

/// The opacity of a disabled elevated button's container.
const ELEVATED_DISABLED_CONTAINER_OPACITY: f32 = 0.1;

/// The opacity of a disabled filled button's container.
const FILLED_DISABLED_CONTAINER_OPACITY: f32 = 0.1;

/// The opacity of a disabled filled tonal button's container.
const TONAL_DISABLED_CONTAINER_OPACITY: f32 = 0.12;

/// The opacity of a disabled outlined button's outline.
const OUTLINED_DISABLED_OUTLINE_OPACITY: f32 = 0.1;

/// [Material Design button](https://m3.material.io/components/buttons/overview).
///
/// Buttons help people initiate actions, from sending an email, to sharing a document, to liking
/// a post. A button's corners square while it is pressed.
///
/// Choose the best button for an action based on the amount of emphasis it needs. The more
/// important an action is, the higher emphasis its button should be.
/// - See [`Button::filled`] for a high-emphasis button without a shadow.
/// - See [`Button::elevated`] for a [`Button::tonal`] with a shadow.
/// - See [`Button::tonal`] for a middle ground between [`Button::outlined`] and
///   [`Button::filled`].
/// - See [`Button::outlined`] for a medium-emphasis button with a border.
/// - See [`Button::text`] for a low-emphasis button with no border.
///
/// A button takes up a box at least 58 dp wide and 48 dp tall. Its container, 40 dp tall, is
/// centered in the box and fills its width, and takes touches in the 48 dp of the box's height
/// around it. The style the app gives the button is the box's, as [the crate's docs](crate) say.
///
/// An accessibility service is told the button is a button, and reads its label.
#[derive(IntoElement)]
#[must_use]
pub struct Button {
	id: ElementId,
	variant: Variant,
	label: SharedString,
	icon: Option<Svg>,
	on_click: Option<ClickHandler>,
	disabled: bool,
	style: StyleRefinement,
}

type ClickHandler = Box<dyn Fn(&ClickEvent, &mut Window, &mut App)>;

impl fmt::Debug for Button {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("Button")
			.field("id", &self.id)
			.field("variant", &self.variant)
			.field("label", &self.label)
			.field("disabled", &self.disabled)
			.finish_non_exhaustive()
	}
}

/// What kind of button a [`Button`] is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Variant {
	Elevated,
	Filled,
	Tonal,
	Outlined,
	Text,
}

impl Button {
	/// An elevated button, which shows `label`.
	///
	/// Elevated buttons are high-emphasis buttons that are essentially filled tonal buttons with a
	/// shadow. To prevent shadow creep, only use them when absolutely necessary, such as when the
	/// button requires visual separation from patterned container.
	pub fn elevated(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Variant::Elevated, label)
	}

	/// A filled button, which shows `label`.
	///
	/// Filled buttons are high-emphasis buttons. Filled buttons have the most visual impact after
	/// the floating action button, and should be used for important, final actions that complete
	/// a flow, like "Save", "Join now", or "Confirm".
	pub fn filled(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Variant::Filled, label)
	}

	/// A filled tonal button, which shows `label`.
	///
	/// Filled tonal buttons are medium-emphasis buttons that is an alternative middle ground
	/// between default filled buttons and outlined buttons. They can be used in contexts where
	/// lower-priority button requires slightly more emphasis than an outline would give, such as
	/// "Next" in an onboarding flow. Tonal buttons use the secondary color mapping.
	pub fn tonal(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Variant::Tonal, label)
	}

	/// An outlined button, which shows `label`.
	///
	/// Outlined buttons are medium-emphasis buttons. They contain actions that are important, but
	/// are not the primary action in an app. Outlined buttons pair well with filled buttons to
	/// indicate an alternative, secondary action.
	pub fn outlined(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Variant::Outlined, label)
	}

	/// A text button, which shows `label`.
	///
	/// Text buttons are typically used for less-pronounced actions, including those located in
	/// dialogs and cards. In cards, text buttons help maintain an emphasis on card content. Text
	/// buttons are used for the lowest priority actions, especially when presenting multiple
	/// options.
	pub fn text(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Variant::Text, label)
	}

	fn new(id: impl Into<ElementId>, variant: Variant, label: impl Into<SharedString>) -> Self {
		Self {
			id: id.into(),
			variant,
			label: label.into(),
			icon: None,
			on_click: None,
			disabled: false,
			style: StyleRefinement::default(),
		}
	}

	/// Shows `icon` before the label, at the button's icon size and in the color of its content.
	pub fn icon(mut self, icon: Svg) -> Self {
		self.icon = Some(icon);
		self
	}

	/// Called when this button is clicked.
	pub fn on_click(
		mut self, handler: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		self.on_click = Some(Box::new(handler));
		self
	}

	/// Whether this button does nothing for now. A disabled button does not respond to user
	/// input, and it appears visually disabled and disabled to accessibility services.
	pub fn disabled(mut self, disabled: bool) -> Self {
		self.disabled = disabled;
		self
	}
}

impl Styled for Button {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for Button {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let colors = self
			.variant
			.colors(&theme.colors.scheme(window), self.disabled);
		let container = div()
			.id(self.id)
			.flex()
			.flex_grow()
			.items_center()
			.justify_center()
			.gap_x(px(ICON_LABEL_SPACE))
			.min_h(px(CONTAINER_HEIGHT))
			.pl(px(LEADING_SPACE))
			.pr(px(TRAILING_SPACE))
			.py(px(VERTICAL_PADDING))
			.rounded(full_corner(
				theme.typography.label_large,
				window.font_scale(),
			))
			.bg(colors.container)
			.elevation(px(self.variant.elevation(self.disabled)))
			.when_some(colors.outline, |container, outline| {
				container
					.border(px(OUTLINED_OUTLINE_WIDTH))
					.border_color(outline)
			})
			.text_color(colors.content)
			.type_style(theme.typography.label_large)
			.touch_target(px(MINIMUM_INTERACTIVE_SIZE))
			.accessibility(|a| a.role(Role::Button).disabled(self.disabled))
			.when(!self.disabled, |container| {
				container
					.ripple(state::ripple(colors.content))
					.active(|style| style.rounded(theme.shapes.small))
					.transition(Animated::CornerRadii, theme.motion.default_effects)
					.when_some(self.on_click, |container, on_click| {
						container.on_click(on_click)
					})
			})
			.when_some(self.icon, |container, icon| {
				container.child(
					icon.flex_none()
						.size(px(ICON_SIZE))
						.text_color(colors.content),
				)
			})
			.child(self.label);
		let mut reserved = div();
		reserved.style().refine(&self.style);
		reserved
			.flex()
			.flex_row()
			.items_center()
			.min_w(px(MIN_WIDTH))
			.min_h(px(MINIMUM_INTERACTIVE_SIZE))
			.child(container)
	}
}

/// The radius of the full corners of a container whose label is one line of `label`: half the
/// container's height, which is more than [`CONTAINER_HEIGHT`] where the font scale makes the line
/// taller than the container leaves room for.
fn full_corner(label: TypeStyle, font_scale: f32) -> Pixels {
	let line = f32::from(label.line_height) * font_scale;
	px((2. * VERTICAL_PADDING + line).max(CONTAINER_HEIGHT) / 2.)
}

/// The colors of a button.
struct Colors {
	container: Hsla,
	content: Hsla,
	outline: Option<Hsla>,
}

impl Variant {
	/// The colors of a button of this kind in `scheme`, disabled or not.
	fn colors(self, scheme: &ColorScheme, disabled: bool) -> Colors {
		let disabled_content = |color: Rgba| Hsla::from(color).alpha(DISABLED_CONTENT_OPACITY);
		match (self, disabled) {
			(Self::Elevated, false) => Colors {
				container: scheme.surface_container_low.into(),
				content: scheme.primary.into(),
				outline: None,
			},
			(Self::Elevated, true) => Colors {
				container: Hsla::from(scheme.on_surface).alpha(ELEVATED_DISABLED_CONTAINER_OPACITY),
				content: disabled_content(scheme.on_surface_variant),
				outline: None,
			},
			(Self::Filled, false) => Colors {
				container: scheme.primary.into(),
				content: scheme.on_primary.into(),
				outline: None,
			},
			(Self::Filled, true) => Colors {
				container: Hsla::from(scheme.on_surface).alpha(FILLED_DISABLED_CONTAINER_OPACITY),
				content: disabled_content(scheme.on_surface_variant),
				outline: None,
			},
			(Self::Tonal, false) => Colors {
				container: scheme.secondary_container.into(),
				content: scheme.on_secondary_container.into(),
				outline: None,
			},
			(Self::Tonal, true) => Colors {
				container: Hsla::from(scheme.on_surface).alpha(TONAL_DISABLED_CONTAINER_OPACITY),
				content: disabled_content(scheme.on_surface),
				outline: None,
			},
			(Self::Outlined, false) => Colors {
				container: transparent_black(),
				content: scheme.on_surface_variant.into(),
				outline: Some(scheme.outline_variant.into()),
			},
			(Self::Outlined, true) => Colors {
				container: transparent_black(),
				content: disabled_content(scheme.on_surface_variant),
				outline: Some(
					Hsla::from(scheme.outline_variant).alpha(OUTLINED_DISABLED_OUTLINE_OPACITY),
				),
			},
			(Self::Text, false) => Colors {
				container: transparent_black(),
				content: scheme.primary.into(),
				outline: None,
			},
			(Self::Text, true) => Colors {
				container: transparent_black(),
				content: disabled_content(scheme.on_surface_variant),
				outline: None,
			},
		}
	}

	/// How far the container of a button of this kind is above its parent, in dp, disabled or not.
	fn elevation(self, disabled: bool) -> f32 {
		match (self, disabled) {
			(Self::Elevated, false) => ELEVATED_CONTAINER_ELEVATION,
			_ => 0.,
		}
	}
}
