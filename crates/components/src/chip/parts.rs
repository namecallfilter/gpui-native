// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Chip.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Surface.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ChipsTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ElevationTokens.kt`.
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

//! What chips of every kind have, and how they draw it.

use std::fmt;

use gpui::native::{
	AccessibleElement, Animated, RippleElement, Role, StyledExt, TouchTargetElement,
	TransitionElement, WindowExt,
};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, ClickEvent, Div, ElementId, Hsla, Pixels, Rgba, SharedString, StyleRefinement,
	Svg, Window, div, px, transparent_black,
};

use crate::interactive::{MINIMUM_INTERACTIVE_SIZE, interactive_box};
use crate::{ColorScheme, MotionScheme, Theme, TypeStyle, TypeStyleExt, state};

/// The least height of a chip's container, in dp.
const CONTAINER_HEIGHT: f32 = 32.;

/// The size of a chip's icons, in dp.
const ICON_SIZE: f32 = 18.;

/// The width of a chip's outline, in dp.
const OUTLINE_WIDTH: f32 = 1.;

/// The space between a chip's container and its content at the start and the end, in dp.
pub(super) const HORIZONTAL_PADDING: f32 = 8.;

/// The space between a chip's label and the content beside it, in dp.
const HORIZONTAL_SPACING: f32 = 8.;

/// The space between a filter or input chip's label and the content beside it where the chip has
/// an icon or an avatar, in dp.
const COMPACT_HORIZONTAL_SPACING: f32 = 4.;

/// The opacity of a disabled chip's content.
const DISABLED_CONTENT_OPACITY: f32 = 0.38;

/// The opacity of a disabled chip's container where it is elevated or selected.
const DISABLED_CONTAINER_OPACITY: f32 = 0.12;

/// The opacity of a disabled chip's outline.
const DISABLED_OUTLINE_OPACITY: f32 = 0.12;

/// How far an elevated chip's container is above its parent, in dp, while it is enabled.
const ELEVATED_CONTAINER_ELEVATION: f32 = 1.;

type ClickHandler = Box<dyn Fn(&ClickEvent, &mut Window, &mut App)>;

/// What a chip of any kind has, and draws as its kind looks.
pub(super) struct Parts {
	id: ElementId,
	label: SharedString,
	pub(super) leading: Option<Slot>,
	pub(super) trailing: Option<Svg>,
	pub(super) on_click: Option<ClickHandler>,
	pub(super) disabled: bool,
	pub(super) style: StyleRefinement,
}

impl fmt::Debug for Parts {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("Parts")
			.field("id", &self.id)
			.field("label", &self.label)
			.field("disabled", &self.disabled)
			.finish_non_exhaustive()
	}
}

/// What is at the start of a chip.
pub(super) enum Slot {
	/// An icon, which the chip gives its size and color.
	Icon(Svg),
	/// An input chip's avatar, which is its own size.
	Avatar(AnyElement),
}

/// How a chip of a kind looks, and what it is to accessibility services.
pub(super) struct Look {
	pub(super) content: Content,
	pub(super) elevated: bool,
	pub(super) kind: Kind,
	pub(super) spacing: Spacing,
}

/// Whether a chip is clicked as a button or selected as a checkbox.
pub(super) enum Kind {
	/// An assist or suggestion chip.
	Button,
	/// A filter or input chip, which is `selected` or not.
	Selectable { selected: bool },
}

/// The colors of a chip's content while it is enabled.
pub(super) struct Content {
	pub(super) label: Rgba,
	pub(super) leading: Rgba,
	pub(super) trailing: Rgba,
}

/// The space around a chip's label and between its content and its container, in dp.
pub(super) struct Spacing {
	start: f32,
	before_label: f32,
	after_label: f32,
	end: f32,
}

impl Spacing {
	/// The spacing of an assist or suggestion chip.
	pub(super) const STANDARD: Self = Self {
		start: HORIZONTAL_PADDING,
		before_label: HORIZONTAL_SPACING,
		after_label: HORIZONTAL_SPACING,
		end: HORIZONTAL_PADDING,
	};
}

impl Parts {
	pub(super) fn new(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self {
			id: id.into(),
			label: label.into(),
			leading: None,
			trailing: None,
			on_click: None,
			disabled: false,
			style: StyleRefinement::default(),
		}
	}

	/// The spacing of a filter or input chip that is `start` and `end` from its container, which is
	/// compact beside its content, as Compose's `horizontalArrangement` with the chip's content
	/// has it. Where only trailing content is there, Compose's `ChipArrangement` puts the compact
	/// spacing before the label and the other after it.
	pub(super) fn compact_spacing(&self, start: f32, end: f32) -> Spacing {
		let spacing = |compact: bool| {
			if compact {
				COMPACT_HORIZONTAL_SPACING
			} else {
				HORIZONTAL_SPACING
			}
		};
		let leading = self.leading.is_some();
		let trailing = self.trailing.is_some();
		Spacing {
			start,
			before_label: spacing(leading || trailing),
			after_label: spacing(leading && trailing),
			end,
		}
	}

	/// The box of a chip that looks as `look` has it.
	pub(super) fn render(
		self, look: &Look, theme: &Theme, scheme: &ColorScheme, window: &Window,
	) -> Div {
		let disabled = self.disabled;
		let colors = Colors::of(scheme, look, disabled);
		let spacing = &look.spacing;
		let opening = match look.kind {
			Kind::Button => None,
			Kind::Selectable { .. } => Some(&theme.motion),
		};
		let container = div()
			.id(self.id)
			.flex()
			.flex_grow()
			.min_w(px(0.))
			.items_center()
			.min_h(px(CONTAINER_HEIGHT))
			// Compose draws the outline over the content, where the outline here is laid out inside
			// the container, so it is always there, if transparent, and the padding leaves room for
			// it.
			.pl(px(spacing.start - OUTLINE_WIDTH))
			.pr(px(spacing.end - OUTLINE_WIDTH))
			.border(px(OUTLINE_WIDTH))
			.border_color(colors.outline)
			.bg(colors.container)
			.elevation(px(colors.elevation))
			.text_color(colors.label)
			.type_style(theme.typography.label_large)
			.touch_target(px(MINIMUM_INTERACTIVE_SIZE))
			.map(|container| match look.kind {
				Kind::Button => container
					.rounded(theme.shapes.small)
					.accessibility(|a| a.role(Role::Button).disabled(disabled)),
				Kind::Selectable { selected } => container
					.rounded(if selected {
						full_corner(theme.typography.label_large, window.font_scale())
					} else {
						theme.shapes.medium
					})
					.transition(Animated::CornerRadii, theme.motion.fast_spatial)
					.accessibility(|a| a.role(Role::Checkbox).checked(selected).disabled(disabled))
					.when(!disabled, |container| {
						container.active(|style| style.rounded(theme.shapes.small))
					}),
			})
			.when(!disabled, |container| {
				container
					.ripple(state::ripple(colors.label))
					.when_some(self.on_click, StatefulInteractiveElement::on_click)
			})
			.children(slot(self.leading, colors.leading, opening))
			.child(
				div()
					.flex_grow()
					.min_w(px(0.))
					.ml(px(spacing.before_label))
					.mr(px(spacing.after_label))
					.child(self.label),
			)
			.children(
				slot(self.trailing.map(Slot::Icon), colors.trailing, opening).map(Div::justify_end),
			);
		interactive_box(&self.style, MINIMUM_INTERACTIVE_SIZE, window).child(container)
	}
}

/// The slot of `content`, if it is shown, with an icon in `color`.
///
/// With the `opening` motion of a filter or input chip, the slot is there whether it holds content
/// or not, and it opens and fades in as an icon comes into it, and closes as one fades out of it,
/// as Compose's `AnimatingChipContent` has it. Its content is cut where the slot ends.
fn slot(content: Option<Slot>, color: Hsla, opening: Option<&MotionScheme>) -> Option<Div> {
	let width = match content {
		Some(Slot::Icon(_)) => Some(ICON_SIZE),
		Some(Slot::Avatar(_)) => None,
		None => Some(0.),
	};
	let shown = content.is_some();
	let slot = div()
		.flex()
		.flex_none()
		.items_center()
		.children(content.map(|content| {
			match content {
				Slot::Icon(icon) => icon
					.flex_none()
					.size(px(ICON_SIZE))
					.text_color(color)
					.when_some(opening, |icon, motion| {
						icon.transition(Animated::Opacity, motion.default_effects)
							.exit(|style| style.opacity(0.))
					})
					.into_any_element(),
				Slot::Avatar(avatar) => avatar,
			}
		}));
	match opening {
		None => shown.then_some(slot),
		Some(motion) => Some(
			slot.overflow_hidden()
				.when_some(width, |slot, width| slot.w(px(width)))
				.opacity(if shown { 1. } else { 0. })
				.transition(Animated::Size, motion.fast_spatial)
				.transition(Animated::Opacity, motion.default_effects),
		),
	}
}

/// The radius of the full corners of a container whose label is one line of `label`: half the
/// container's height, which is more than [`CONTAINER_HEIGHT`] where the font scale makes the line
/// and the outline above and below it taller.
fn full_corner(label: TypeStyle, font_scale: f32) -> Pixels {
	let line = f32::from(label.line_height) * font_scale;
	px((line + 2. * OUTLINE_WIDTH).max(CONTAINER_HEIGHT) / 2.)
}

/// The colors of a chip, and how far its container is above its parent, in dp.
struct Colors {
	container: Hsla,
	outline: Hsla,
	label: Hsla,
	leading: Hsla,
	trailing: Hsla,
	elevation: f32,
}

impl Colors {
	/// The colors of a chip that looks as `look` has it in `scheme`, disabled or not.
	fn of(scheme: &ColorScheme, look: &Look, disabled: bool) -> Self {
		let selected = matches!(look.kind, Kind::Selectable { selected: true });
		let filled = look.elevated || selected;
		let on_surface = |opacity: f32| Hsla::from(scheme.on_surface).alpha(opacity);
		let container = if disabled {
			if filled {
				on_surface(DISABLED_CONTAINER_OPACITY)
			} else {
				transparent_black()
			}
		} else if selected {
			scheme.secondary_container.into()
		} else if look.elevated {
			scheme.surface_container_low.into()
		} else {
			transparent_black()
		};
		let outline = if filled {
			transparent_black()
		} else if disabled {
			on_surface(DISABLED_OUTLINE_OPACITY)
		} else {
			scheme.outline_variant.into()
		};
		let content = |color: Rgba| {
			if disabled {
				on_surface(DISABLED_CONTENT_OPACITY)
			} else {
				color.into()
			}
		};
		Self {
			container,
			outline,
			label: content(look.content.label),
			leading: content(look.content.leading),
			trailing: content(look.content.trailing),
			elevation: if look.elevated && !disabled {
				ELEVATED_CONTAINER_ELEVATION
			} else {
				0.
			},
		}
	}
}
