// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/FloatingActionButton.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Surface.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ElevationTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ExtendedFabLargeTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ExtendedFabMediumTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ExtendedFabPrimaryTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ExtendedFabSmallTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabBaselineTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabLargeTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabMediumTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabPrimaryContainerTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabSmallTokens.kt`.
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

//! Material's floating action buttons and extended floating action buttons.

use std::fmt;

use gpui::native::{AccessibleElement, RippleElement, Role, StyledExt, TouchTargetElement};
use gpui::prelude::*;
use gpui::{
	App, ClickEvent, Div, ElementId, Hsla, Pixels, ReadGlobal, SharedString, Stateful,
	StyleRefinement, Svg, Window, div, px,
};

use crate::interactive::{MINIMUM_INTERACTIVE_SIZE, interactive_box};
use crate::{ColorScheme, Shapes, Theme, TypeStyle, TypeStyleExt, Typography, state};

/// How far a FAB's or an extended FAB's container is above its parent, in dp, whether or not it is
/// pressed: `Level3`.
const CONTAINER_ELEVATION: f32 = 6.;

/// [Material Design floating action
/// button](https://m3.material.io/components/floating-action-button/overview).
///
/// The FAB represents the most important action on a screen. It puts key actions within reach.
///
/// - See [`FloatingActionButton::new`] for a FAB 56 dp square.
/// - See [`FloatingActionButton::small`], [`FloatingActionButton::medium`] and
///   [`FloatingActionButton::large`] for one 40, 80 or 96 dp square.
///
/// A FAB's container is centered in a box at least 48 dp wide and tall, and takes touches in at
/// least the 48 dp around it. The style the app gives the FAB is the box's, as [the crate's
/// docs](crate) say.
///
/// An accessibility service is told the FAB is a button, and reads its label.
#[derive(IntoElement)]
#[must_use]
pub struct FloatingActionButton {
	id: ElementId,
	size: Size,
	label: SharedString,
	icon: Svg,
	on_click: Option<ClickHandler>,
	style: StyleRefinement,
}

type ClickHandler = Box<dyn Fn(&ClickEvent, &mut Window, &mut App)>;

impl fmt::Debug for FloatingActionButton {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("FloatingActionButton")
			.field("id", &self.id)
			.field("size", &self.size)
			.field("label", &self.label)
			.finish_non_exhaustive()
	}
}

/// How big a [`FloatingActionButton`] or an [`ExtendedFloatingActionButton`] is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Size {
	Baseline,
	Small,
	Medium,
	Large,
}

impl FloatingActionButton {
	/// A FAB, which shows `icon` and whose `label` accessibility services read.
	pub fn new(id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg) -> Self {
		Self::sized(id, Size::Baseline, label, icon)
	}

	/// A small FAB, which shows `icon` and whose `label` accessibility services read.
	pub fn small(id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg) -> Self {
		Self::sized(id, Size::Small, label, icon)
	}

	/// A medium FAB, which shows `icon` and whose `label` accessibility services read.
	pub fn medium(id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg) -> Self {
		Self::sized(id, Size::Medium, label, icon)
	}

	/// A large FAB, which shows `icon` and whose `label` accessibility services read.
	pub fn large(id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg) -> Self {
		Self::sized(id, Size::Large, label, icon)
	}

	fn sized(
		id: impl Into<ElementId>, size: Size, label: impl Into<SharedString>, icon: Svg,
	) -> Self {
		Self {
			id: id.into(),
			size,
			label: label.into(),
			icon,
			on_click: None,
			style: StyleRefinement::default(),
		}
	}

	/// Called when this FAB is clicked.
	pub fn on_click(
		mut self, handler: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		self.on_click = Some(Box::new(handler));
		self
	}
}

impl Styled for FloatingActionButton {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for FloatingActionButton {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let container = raised(self.id, &scheme, self.on_click)
			.flex_none()
			.size(px(self.size.container()))
			.rounded(self.size.shape(&theme.shapes))
			.accessibility(|a| a.role(Role::Button).label(self.label))
			.child(
				self.icon
					.flex_none()
					.size(px(self.size.icon()))
					.text_color(scheme.on_primary_container),
			);
		interactive_box(&self.style, MINIMUM_INTERACTIVE_SIZE, window)
			.justify_center()
			.child(container)
	}
}

/// [Material Design extended floating action
/// button](https://m3.material.io/components/extended-fab/overview).
///
/// Extended FABs help people take primary actions. They're wider than FABs to accommodate a text
/// label and larger target area.
///
/// - See [`ExtendedFloatingActionButton::new`] for an extended FAB 56 dp tall.
/// - See [`ExtendedFloatingActionButton::small`], [`ExtendedFloatingActionButton::medium`] and
///   [`ExtendedFloatingActionButton::large`] for one 56, 80 or 96 dp tall.
///
/// An extended FAB's container fills the width of a box at least as wide as the container's least
/// width, and the style the app gives the extended FAB is the box's, as [the crate's docs](crate)
/// say. Its text wraps where the box is narrower than the extended FAB.
///
/// An accessibility service is told the extended FAB is a button, and reads its text.
#[derive(IntoElement)]
#[must_use]
pub struct ExtendedFloatingActionButton {
	id: ElementId,
	size: Size,
	text: SharedString,
	icon: Svg,
	on_click: Option<ClickHandler>,
	style: StyleRefinement,
}

impl fmt::Debug for ExtendedFloatingActionButton {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("ExtendedFloatingActionButton")
			.field("id", &self.id)
			.field("size", &self.size)
			.field("text", &self.text)
			.finish_non_exhaustive()
	}
}

impl ExtendedFloatingActionButton {
	/// An extended FAB, which shows `icon` and then `text`.
	pub fn new(id: impl Into<ElementId>, text: impl Into<SharedString>, icon: Svg) -> Self {
		Self::sized(id, Size::Baseline, text, icon)
	}

	/// A small extended FAB, which shows `icon` and then `text`.
	pub fn small(id: impl Into<ElementId>, text: impl Into<SharedString>, icon: Svg) -> Self {
		Self::sized(id, Size::Small, text, icon)
	}

	/// A medium extended FAB, which shows `icon` and then `text`.
	pub fn medium(id: impl Into<ElementId>, text: impl Into<SharedString>, icon: Svg) -> Self {
		Self::sized(id, Size::Medium, text, icon)
	}

	/// A large extended FAB, which shows `icon` and then `text`.
	pub fn large(id: impl Into<ElementId>, text: impl Into<SharedString>, icon: Svg) -> Self {
		Self::sized(id, Size::Large, text, icon)
	}

	fn sized(
		id: impl Into<ElementId>, size: Size, text: impl Into<SharedString>, icon: Svg,
	) -> Self {
		Self {
			id: id.into(),
			size,
			text: text.into(),
			icon,
			on_click: None,
			style: StyleRefinement::default(),
		}
	}

	/// Called when this extended FAB is clicked.
	pub fn on_click(
		mut self, handler: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		self.on_click = Some(Box::new(handler));
		self
	}
}

impl Styled for ExtendedFloatingActionButton {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for ExtendedFloatingActionButton {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let spaces = self.size.extended_spaces();
		let container = raised(self.id, &scheme, self.on_click)
			.flex_grow()
			.min_w(px(0.))
			.gap_x(px(spaces.icon_label))
			.min_h(px(self.size.extended_height()))
			.pl(px(spaces.leading))
			.pr(px(spaces.trailing))
			.rounded(self.size.extended_shape(&theme.shapes))
			.text_color(scheme.on_primary_container)
			.type_style(self.size.label(&theme.typography))
			.accessibility(|a| a.role(Role::Button))
			.child(
				self.icon
					.flex_none()
					.size(px(self.size.icon()))
					.text_color(scheme.on_primary_container),
			)
			.child(div().min_w(px(0.)).child(self.text));
		interactive_box(&self.style, self.size.extended_min_width(), window).child(container)
	}
}

/// The container of a FAB or an extended FAB with `id`: a row that centers what is in it, in
/// `scheme`'s primary container color and raised, which takes touches in at least 48 dp around it
/// and ripples and runs `on_click` when it is clicked.
fn raised(id: ElementId, scheme: &ColorScheme, on_click: Option<ClickHandler>) -> Stateful<Div> {
	div()
		.id(id)
		.flex()
		.items_center()
		.justify_center()
		.bg(scheme.primary_container)
		.elevation(px(CONTAINER_ELEVATION))
		.touch_target(px(MINIMUM_INTERACTIVE_SIZE))
		.ripple(state::ripple(Hsla::from(scheme.on_primary_container)))
		.when_some(on_click, |container, on_click| container.on_click(on_click))
}

/// The space, in dp, before an extended FAB's icon, between the icon and the text, and after the
/// text.
struct Spaces {
	leading: f32,
	icon_label: f32,
	trailing: f32,
}

impl Size {
	/// The width and the height of the container, in dp.
	fn container(self) -> f32 {
		match self {
			Self::Baseline => 56.,
			Self::Small => 40.,
			Self::Medium => 80.,
			Self::Large => 96.,
		}
	}

	/// The corners of the container among `shapes`.
	fn shape(self, shapes: &Shapes) -> Pixels {
		match self {
			Self::Baseline => shapes.large,
			Self::Small => shapes.medium,
			Self::Medium => shapes.large_increased,
			Self::Large => shapes.extra_large,
		}
	}

	/// The size of the icon, in dp. A large FAB's is 36, which upstream's defaults give in place
	/// of its tokens' 32.
	fn icon(self) -> f32 {
		match self {
			Self::Baseline | Self::Small => 24.,
			Self::Medium => 28.,
			Self::Large => 36.,
		}
	}

	/// The least height of an extended FAB's container, in dp.
	fn extended_height(self) -> f32 {
		match self {
			Self::Baseline | Self::Small => 56.,
			Self::Medium => 80.,
			Self::Large => 96.,
		}
	}

	/// The least width of an extended FAB's container, in dp.
	fn extended_min_width(self) -> f32 {
		match self {
			Self::Baseline | Self::Medium => 80.,
			Self::Small => 56.,
			Self::Large => 96.,
		}
	}

	/// The spaces in an extended FAB's container. A medium or a large one's space between the
	/// icon and the text is 12 or 16 dp, which upstream gives in place of its tokens' 16 and 20.
	fn extended_spaces(self) -> Spaces {
		let (leading, icon_label, trailing) = match self {
			Self::Baseline => (16., 12., 20.),
			Self::Small => (16., 8., 16.),
			Self::Medium => (26., 12., 26.),
			Self::Large => (28., 16., 28.),
		};
		Spaces {
			leading,
			icon_label,
			trailing,
		}
	}

	/// The corners of an extended FAB's container among `shapes`.
	fn extended_shape(self, shapes: &Shapes) -> Pixels {
		match self {
			Self::Baseline | Self::Small => shapes.large,
			Self::Medium => shapes.large_increased,
			Self::Large => shapes.extra_large,
		}
	}

	/// The type style of an extended FAB's text among `typography`.
	fn label(self, typography: &Typography) -> TypeStyle {
		match self {
			Self::Baseline => typography.label_large,
			Self::Small => typography.title_medium,
			Self::Medium => typography.title_large,
			Self::Large => typography.headline_small,
		}
	}
}
