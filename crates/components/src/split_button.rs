// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SplitButton.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/HorizontalCenterOptically.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/SplitButtonSmallTokens.kt`.
//
// Copyright 2024 The Android Open Source Project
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

//! Material's split buttons.

use std::fmt;

use gpui::native::{AccessibleElement, Animated, TransitionElement, WindowExt};
use gpui::prelude::*;
use gpui::{App, ReadGlobal, SharedString, StyleRefinement, Svg, Window, div, px};

use crate::button::Button;
use crate::interactive::{ChangeHandler, interactive_box};
use crate::{Theme, state};

/// The least height of each of a split button's two buttons, in dp.
const CONTAINER_HEIGHT: f32 = 40.;

/// The space between a split button's leading and trailing buttons, in dp.
const BETWEEN_SPACE: f32 = 2.;

/// The least width of each of a split button's two buttons, in dp.
const BUTTON_MIN_WIDTH: f32 = 48.;

/// The space between the leading button's container and its content at the start, in dp.
const LEADING_BUTTON_LEADING_SPACE: f32 = 16.;

/// The space between the leading button's container and its content at the end, in dp.
const LEADING_BUTTON_TRAILING_SPACE: f32 = 12.;

/// The space between the trailing button's container and its icon at each side, in dp.
const TRAILING_BUTTON_SPACE: f32 = 13.;

/// The size of the trailing button's icon, in dp.
const TRAILING_ICON_SIZE: f32 = 22.;

/// The radius of the corners where the two buttons meet, in dp.
const INNER_CORNER: f32 = 4.;

/// The radius of the corners where the two buttons meet while one is pressed, in dp.
const INNER_PRESSED_CORNER: f32 = 12.;

/// How far the trailing button's icon moves toward its smaller corners, as a fraction of how much
/// larger the corners at its other side are.
const CENTER_OPTICALLY_COEFFICIENT: f32 = 0.11;

/// [Material Design split button](https://m3.material.io/components/split-button/overview).
///
/// A split button is a pair of buttons 2 dp apart. The leading button performs a primary action,
/// and the trailing button, which shows an icon, performs a secondary action that is contextually
/// related to the primary action, such as opening a menu of more actions.
///
/// The leading button is a [`Button`], whose kind, label, icon, handler and disabled state the
/// split button keeps, and the trailing button is of the same kind and is disabled with it. Each
/// button's corners where they meet round further while it is pressed. The trailing button is
/// checked or not: a checked one has full corners at both sides, as a button has at its ends, is
/// under the state layer of a pressed button, and is told checked to accessibility services, as
/// one whose menu is open is.
///
/// Choose the best split button for an action based on the amount of emphasis it needs: a filled
/// leading button for the highest emphasis, a tonal one for a middle ground, an elevated one for a
/// tonal one with a shadow, and an outlined one for medium emphasis. Material has no split button
/// of text buttons, and a text leading button gives one whose buttons have no containers.
///
/// The split button takes up a box at least 48 dp tall, in which its buttons are centered and as
/// tall as each other, and in which each takes touches in the 48 dp of the box's height around it.
/// The style that the app gives the split button is the box's, as [the crate's docs](crate) say,
/// and a width it gives the box widens the leading button. The style that it gives the leading
/// button is not used.
#[derive(IntoElement)]
#[must_use]
pub struct SplitButton {
	leading: Button,
	label: SharedString,
	icon: Svg,
	checked: bool,
	on_change: Option<ChangeHandler>,
	style: StyleRefinement,
}

impl fmt::Debug for SplitButton {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("SplitButton")
			.field("leading", &self.leading)
			.field("label", &self.label)
			.field("checked", &self.checked)
			.finish_non_exhaustive()
	}
}

impl SplitButton {
	/// A split button whose leading button is `leading` and whose trailing button shows `icon`,
	/// which accessibility services are told is `label`, and is `checked` or not.
	pub fn new(leading: Button, label: impl Into<SharedString>, icon: Svg, checked: bool) -> Self {
		Self {
			leading,
			label: label.into(),
			icon,
			checked,
			on_change: None,
			style: StyleRefinement::default(),
		}
	}

	/// Called when the trailing button is clicked, with whether it is to be checked: the opposite
	/// of whether it is. The trailing button stays as the app renders it.
	pub fn on_change(mut self, handler: impl Fn(&bool, &mut Window, &mut App) + 'static) -> Self {
		self.on_change = Some(Box::new(handler));
		self
	}
}

impl Styled for SplitButton {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for SplitButton {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let motion = theme.motion.default_effects;
		let line = f32::from(theme.typography.label_large.line_height) * window.font_scale();
		let full = line.max(CONTAINER_HEIGHT) / 2.;
		let checked = self.checked;
		let trailing = self.leading.alike("trailing").icon(self.icon).when_some(
			self.on_change,
			|trailing, on_change| {
				trailing.on_click(move |_, window, cx| on_change(&!checked, window, cx))
			},
		);
		let leading = self.leading.drawn(window, cx);
		let trailing = trailing.drawn(window, cx);
		let leading_container = leading
			.container
			.min_w(px(BUTTON_MIN_WIDTH))
			.py(px(0.))
			.pl(px(LEADING_BUTTON_LEADING_SPACE))
			.pr(px(LEADING_BUTTON_TRAILING_SPACE))
			.rounded(px(full))
			.rounded_tr(px(INNER_CORNER))
			.rounded_br(px(INNER_CORNER))
			.when(!leading.disabled, |container| {
				container.active(|style| {
					style
						.rounded_tr(px(INNER_PRESSED_CORNER))
						.rounded_br(px(INNER_PRESSED_CORNER))
				})
			})
			.children(leading.icon)
			.child(div().min_w(px(0.)).child(leading.label));
		let inner = if checked { full } else { INNER_CORNER };
		let (start, end) = centered_optically(inner, full);
		let (pressed_start, pressed_end) = centered_optically(INNER_PRESSED_CORNER, full);
		let colors = &trailing.colors;
		let layered = |color| state::pressed_layer(color, colors.content);
		let trailing_container = trailing
			.container
			.flex_none()
			.min_w(px(BUTTON_MIN_WIDTH))
			.py(px(0.))
			.pl(px(start))
			.pr(px(end))
			.rounded(px(full))
			.rounded_tl(px(inner))
			.rounded_bl(px(inner))
			.when(checked, |container| {
				container
					.bg(layered(colors.container))
					.when_some(colors.outline, |container, outline| {
						container.border_color(layered(outline))
					})
			})
			.when(!trailing.disabled, |container| {
				container.active(|style| {
					style
						.rounded_tl(px(INNER_PRESSED_CORNER))
						.rounded_bl(px(INNER_PRESSED_CORNER))
						.pl(px(pressed_start))
						.pr(px(pressed_end))
				})
			})
			.transition(Animated::CornerRadii, motion)
			.transition(Animated::Padding, motion)
			.accessibility(|a| a.label(self.label).checked(checked))
			.children(trailing.icon.map(|icon| icon.size(px(TRAILING_ICON_SIZE))));
		let buttons = div()
			.flex()
			.flex_grow()
			.gap_x(px(BETWEEN_SPACE))
			.child(leading_container)
			.child(trailing_container);
		interactive_box(&self.style, 0., window)
			.id(leading.id)
			.child(buttons)
	}
}

/// The padding at the start and the end of the trailing button that moves its icon toward the
/// smaller of its corners at its start, of radius `start`, and at its end, of radius `end`, so
/// that the icon looks centered between them.
fn centered_optically(start: f32, end: f32) -> (f32, f32) {
	let offset = (CENTER_OPTICALLY_COEFFICIENT * (start - end))
		.clamp(-TRAILING_BUTTON_SPACE, TRAILING_BUTTON_SPACE);
	(
		TRAILING_BUTTON_SPACE + offset,
		TRAILING_BUTTON_SPACE - offset,
	)
}
