// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButton.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/IconButtonDefaults.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Surface.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledIconButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledTonalIconButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/IconButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/OutlinedIconButtonTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/SmallIconButtonTokens.kt`.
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

//! Material's icon buttons.

use std::fmt;

use gpui::native::{
	AccessibleElement, Animated, RippleElement, Role, TouchTargetElement, TransitionElement,
};
use gpui::prelude::*;
use gpui::{
	App, ClickEvent, ElementId, Hsla, ReadGlobal, SharedString, StyleRefinement, Svg, Window, div,
	px, transparent_black,
};

use crate::interactive::{MINIMUM_INTERACTIVE_SIZE, interactive_box};
use crate::{ColorScheme, Theme, state};

/// The width and the height of an icon button's container, in dp: its icon and 8 dp on each side.
const CONTAINER_SIZE: f32 = 40.;

/// The size of an icon button's icon, in dp.
const ICON_SIZE: f32 = 24.;

/// The width of an outlined icon button's outline, in dp.
const OUTLINED_OUTLINE_WIDTH: f32 = 1.;

/// The opacity of a disabled icon button's icon, and of a disabled outlined icon button's outline.
const DISABLED_OPACITY: f32 = 0.38;

/// The opacity of a disabled filled or filled tonal icon button's container.
const DISABLED_CONTAINER_OPACITY: f32 = 0.1;

/// [Material Design icon button](https://m3.material.io/components/icon-button/overview).
///
/// Icon buttons help people take supplementary actions with a single tap. They’re used when a
/// compact button is required, such as in a toolbar or image list. An icon button's corners
/// square while it is pressed.
///
/// - See [`IconButton::standard`] for an icon button with no container.
/// - See [`IconButton::filled`], [`IconButton::tonal`] and [`IconButton::outlined`] for one in a
///   container.
///
/// An icon button takes up a box at least 48 dp wide and tall. Its container, 40 dp square, is
/// centered in the box, and takes touches in the 48 dp around it. The style the app gives the icon
/// button is the box's, as [the crate's docs](crate) say.
///
/// An accessibility service is told the icon button is a button, and reads its label.
#[derive(IntoElement)]
#[must_use]
pub struct IconButton {
	id: ElementId,
	variant: Variant,
	label: SharedString,
	icon: Svg,
	on_click: Option<ClickHandler>,
	disabled: bool,
	style: StyleRefinement,
}

type ClickHandler = Box<dyn Fn(&ClickEvent, &mut Window, &mut App)>;

impl fmt::Debug for IconButton {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("IconButton")
			.field("id", &self.id)
			.field("variant", &self.variant)
			.field("label", &self.label)
			.field("disabled", &self.disabled)
			.finish_non_exhaustive()
	}
}

/// What kind of icon button an [`IconButton`] is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Variant {
	Standard,
	Filled,
	Tonal,
	Outlined,
}

impl IconButton {
	/// A standard icon button, which shows `icon` and whose `label` accessibility services read.
	pub fn standard(id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg) -> Self {
		Self::new(id, Variant::Standard, label, icon)
	}

	/// A filled icon button, which shows `icon` and whose `label` accessibility services read.
	pub fn filled(id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg) -> Self {
		Self::new(id, Variant::Filled, label, icon)
	}

	/// A filled tonal icon button, which shows `icon` and whose `label` accessibility services
	/// read.
	///
	/// A filled tonal icon button is a medium-emphasis icon button that is an alternative middle
	/// ground between the default [`IconButton::filled`] and [`IconButton::outlined`]. They can be
	/// used in contexts where the lower-priority icon button requires slightly more emphasis than an
	/// outline would give.
	pub fn tonal(id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg) -> Self {
		Self::new(id, Variant::Tonal, label, icon)
	}

	/// An outlined icon button, which shows `icon` and whose `label` accessibility services read.
	///
	/// Use this "contained" icon button when the component requires more visual separation from
	/// the background.
	pub fn outlined(id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg) -> Self {
		Self::new(id, Variant::Outlined, label, icon)
	}

	fn new(
		id: impl Into<ElementId>, variant: Variant, label: impl Into<SharedString>, icon: Svg,
	) -> Self {
		Self {
			id: id.into(),
			variant,
			label: label.into(),
			icon,
			on_click: None,
			disabled: false,
			style: StyleRefinement::default(),
		}
	}

	/// Called when this icon button is clicked.
	pub fn on_click(
		mut self, handler: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		self.on_click = Some(Box::new(handler));
		self
	}

	/// Whether this icon button does nothing for now. A disabled icon button does not respond to
	/// user input, and it appears visually disabled and disabled to accessibility services.
	pub fn disabled(mut self, disabled: bool) -> Self {
		self.disabled = disabled;
		self
	}
}

impl Styled for IconButton {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for IconButton {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let colors = self
			.variant
			.colors(&theme.colors.scheme(window), self.disabled);
		let container = div()
			.id(self.id)
			.flex()
			.flex_none()
			.items_center()
			.justify_center()
			.size(px(CONTAINER_SIZE))
			.rounded(px(CONTAINER_SIZE / 2.))
			.bg(colors.container)
			.when_some(colors.outline, |container, outline| {
				container
					.border(px(OUTLINED_OUTLINE_WIDTH))
					.border_color(outline)
			})
			.touch_target(px(MINIMUM_INTERACTIVE_SIZE))
			.accessibility(|a| {
				a.role(Role::Button)
					.label(self.label)
					.disabled(self.disabled)
			})
			.when(!self.disabled, |container| {
				container
					.ripple(state::ripple(colors.content))
					.active(|style| style.rounded(theme.shapes.small))
					.transition(Animated::CornerRadii, theme.motion.default_effects)
					.when_some(self.on_click, |container, on_click| {
						container.on_click(on_click)
					})
			})
			.child(
				self.icon
					.flex_none()
					.size(px(ICON_SIZE))
					.text_color(colors.content),
			);
		interactive_box(&self.style, MINIMUM_INTERACTIVE_SIZE, window)
			.justify_center()
			.child(container)
	}
}

/// The colors of an icon button.
struct Colors {
	container: Hsla,
	content: Hsla,
	outline: Option<Hsla>,
}

impl Variant {
	/// The colors of an icon button of this kind in `scheme`, disabled or not.
	fn colors(self, scheme: &ColorScheme, disabled: bool) -> Colors {
		let disabled_content = Hsla::from(scheme.on_surface).alpha(DISABLED_OPACITY);
		match (self, disabled) {
			(Self::Standard, false) => Colors {
				container: transparent_black(),
				content: scheme.on_surface_variant.into(),
				outline: None,
			},
			(Self::Standard, true) => Colors {
				container: transparent_black(),
				content: disabled_content,
				outline: None,
			},
			(Self::Filled, false) => Colors {
				container: scheme.primary.into(),
				content: scheme.on_primary.into(),
				outline: None,
			},
			(Self::Tonal, false) => Colors {
				container: scheme.secondary_container.into(),
				content: scheme.on_secondary_container.into(),
				outline: None,
			},
			(Self::Filled | Self::Tonal, true) => Colors {
				container: Hsla::from(scheme.on_surface).alpha(DISABLED_CONTAINER_OPACITY),
				content: disabled_content,
				outline: None,
			},
			(Self::Outlined, false) => Colors {
				container: transparent_black(),
				content: scheme.on_surface_variant.into(),
				outline: Some(scheme.outline_variant.into()),
			},
			(Self::Outlined, true) => Colors {
				container: transparent_black(),
				content: disabled_content,
				outline: Some(Hsla::from(scheme.outline_variant).alpha(DISABLED_OPACITY)),
			},
		}
	}
}
