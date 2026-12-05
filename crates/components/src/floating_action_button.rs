// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/FloatingActionButton.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Surface.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ElevationTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabBaselineTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabLargeTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabMediumTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabPrimaryContainerTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FabSmallTokens.kt`.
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

//! Material's floating action buttons.

use std::fmt;

use gpui::native::{AccessibleElement, RippleElement, Role, StyledExt, TouchTargetElement};
use gpui::prelude::*;
use gpui::{
	App, ClickEvent, ElementId, Hsla, Pixels, ReadGlobal, SharedString, StyleRefinement, Svg,
	Window, div, px,
};

use crate::interactive::{MINIMUM_INTERACTIVE_SIZE, interactive_box};
use crate::{Shapes, Theme, state};

/// How far a FAB's container is above its parent, in dp, whether or not it is pressed: `Level3`.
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

/// How big a [`FloatingActionButton`] is.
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
		let content = Hsla::from(scheme.on_primary_container);
		let container = div()
			.id(self.id)
			.flex()
			.flex_none()
			.items_center()
			.justify_center()
			.size(px(self.size.container()))
			.rounded(self.size.shape(&theme.shapes))
			.bg(scheme.primary_container)
			.elevation(px(CONTAINER_ELEVATION))
			.touch_target(px(MINIMUM_INTERACTIVE_SIZE))
			.accessibility(|a| a.role(Role::Button).label(self.label))
			.ripple(state::ripple(content))
			.when_some(self.on_click, |container, on_click| {
				container.on_click(on_click)
			})
			.child(
				self.icon
					.flex_none()
					.size(px(self.size.icon()))
					.text_color(content),
			);
		interactive_box(&self.style, MINIMUM_INTERACTIVE_SIZE, window)
			.justify_center()
			.child(container)
	}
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
}
