// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ShortNavigationBar.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/NavigationItem.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/NavigationBarTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/NavigationBarVerticalItemTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/NavigationBarHorizontalItemTokens.kt`.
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

//! Material's short navigation bar.

use std::fmt;

use gpui::native::{
	Accessibility, AccessibleElement, Animated, RippleElement, Role, Timing, TransitionElement,
	WindowExt,
};
use gpui::prelude::*;
use gpui::{
	App, ClickEvent, Div, ElementId, Hsla, ReadGlobal, SharedString, Stateful, StyleRefinement,
	Svg, Window, div, px, relative,
};

use crate::{ColorScheme, Theme, TypeStyleExt, Typography, state};

/// The least height of the bar, in dp.
const CONTAINER_HEIGHT: f32 = 64.;

/// The least width and height of an item, in dp.
const MIN_ITEM_SIZE: f32 = 48.;

/// The size of an item's icon, in dp.
const ICON_SIZE: f32 = 24.;

/// The width of the indicator of an item with its icon on top, in dp.
const TOP_INDICATOR_WIDTH: f32 = 56.;

/// The height of the indicator of an item with its icon on top, in dp.
const TOP_INDICATOR_HEIGHT: f32 = 32.;

/// The space above and below the content of an item with its icon on top, in dp.
const TOP_ITEM_VERTICAL_PADDING: f32 = 6.;

/// The space between the indicator of an item with its icon on top and the label under it, in dp.
const TOP_INDICATOR_TO_LABEL: f32 = 4.;

/// The height of the indicator of an item with its icon at its start, in dp.
const START_INDICATOR_HEIGHT: f32 = 40.;

/// The space before the icon and after the label in the indicator of an item with its icon at its
/// start, in dp.
const START_INDICATOR_SIDE_SPACE: f32 = 16.;

/// The space between the icon and the label of an item with its icon at its start, in dp.
const START_ICON_TO_LABEL: f32 = 4.;

/// The opacity of a disabled item's icon and label.
const DISABLED_OPACITY: f32 = 0.38;

/// The group that an item is, whose press its indicator shows.
const ITEM: &str = "short navigation bar item";

/// [Material Design short navigation bar](https://m3.material.io/components/navigation-bar/overview).
///
/// Short navigation bars offer a persistent and convenient way to switch between primary
/// destinations in an app.
///
/// The recommended configuration of the short navigation bar depends on the width size of the
/// screen or window. For screens or windows of a compact width, the bar has its items laid out
/// evenly, each with its icon above its label.
///
/// The bar is as wide as its parent, on the theme's surface container color, and gives each item
/// an equal share of its width. It is at least 64 dp tall, as tall as its tallest item, and padded
/// at its left, right and bottom by the window's safe area, so its items stay clear of the system
/// bars when it is at the bottom of the window.
///
/// The bar lays its items out itself, so it takes them with [`item`](Self::item) and
/// [`items`](Self::items) rather than as children. The style that the app gives the bar is its
/// own.
#[derive(IntoElement, Default)]
#[must_use]
pub struct ShortNavigationBar {
	items: Vec<ShortNavigationBarItem>,
	style: StyleRefinement,
}

impl fmt::Debug for ShortNavigationBar {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("ShortNavigationBar")
			.field("items", &self.items)
			.finish_non_exhaustive()
	}
}

impl ShortNavigationBar {
	/// A bar with no items.
	pub fn new() -> Self {
		Self::default()
	}

	/// Puts `item` at the end of the bar.
	pub fn item(mut self, item: ShortNavigationBarItem) -> Self {
		self.items.push(item);
		self
	}

	/// Puts `items` at the end of the bar, in order.
	pub fn items(mut self, items: impl IntoIterator<Item = ShortNavigationBarItem>) -> Self {
		self.items.extend(items);
		self
	}
}

impl Styled for ShortNavigationBar {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for ShortNavigationBar {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let motion = theme.motion.default_spatial;
		let ripple = state::ripple(scheme.on_surface.into());
		let insets = window.safe_area_insets();
		let items = self
			.items
			.into_iter()
			.map(|item| item.drawn(&scheme, &theme.typography, ripple, motion));
		let mut bar = div().w_full().bg(scheme.surface_container);
		bar.style().refine(&self.style);
		bar.child(
			div()
				.pl(insets.left)
				.pr(insets.right)
				.pb(insets.bottom)
				.child(
					div()
						.flex()
						.min_h(px(CONTAINER_HEIGHT))
						.accessibility(Accessibility::selectable_group)
						.children(items),
				),
		)
	}
}

/// An item of a [`ShortNavigationBar`]: an icon in an indicator, and a label under it or beside
/// it.
///
/// The indicator of a selected item is a pill in the theme's secondary container color behind the
/// icon. It grows from its middle and fades in when the item is selected, and shrinks and fades out
/// when it is not, with the theme's `default_spatial`. A press anywhere on the item ripples in the
/// indicator's pill, from where the item is touched. The item's colors change at once when it is
/// selected or not.
///
/// An accessibility service is told an item is a tab, whether it is selected and whether it is
/// disabled, and reads it with its label.
#[must_use]
pub struct ShortNavigationBarItem {
	id: ElementId,
	label: SharedString,
	icon: Svg,
	selected: bool,
	icon_position: IconPosition,
	on_click: Option<ClickHandler>,
	disabled: bool,
}

type ClickHandler = Box<dyn Fn(&ClickEvent, &mut Window, &mut App)>;

/// Where a [`ShortNavigationBarItem`]'s icon is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum IconPosition {
	/// Above the label, with the indicator around the icon.
	Top,
	/// Before the label, with the indicator around both.
	Start,
}

impl fmt::Debug for ShortNavigationBarItem {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("ShortNavigationBarItem")
			.field("id", &self.id)
			.field("label", &self.label)
			.field("selected", &self.selected)
			.field("icon_position", &self.icon_position)
			.field("disabled", &self.disabled)
			.finish_non_exhaustive()
	}
}

impl ShortNavigationBarItem {
	/// An item that shows `icon`, 24 dp square, above `label`, and is `selected` or not.
	pub fn new(
		id: impl Into<ElementId>, label: impl Into<SharedString>, icon: Svg, selected: bool,
	) -> Self {
		Self {
			id: id.into(),
			label: label.into(),
			icon,
			selected,
			icon_position: IconPosition::Top,
			on_click: None,
			disabled: false,
		}
	}

	/// Puts the icon before the label, with the indicator, 40 dp tall, around both, as Material
	/// lays out the items of a bar in a window of medium width.
	pub fn icon_at_start(mut self) -> Self {
		self.icon_position = IconPosition::Start;
		self
	}

	/// Called when this item is clicked, whether or not it is selected.
	pub fn on_click(
		mut self, handler: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		self.on_click = Some(Box::new(handler));
		self
	}

	/// Whether this item does nothing for now. A disabled item does not respond to user input, its
	/// icon and label are dimmed, and it is disabled to accessibility services.
	pub fn disabled(mut self, disabled: bool) -> Self {
		self.disabled = disabled;
		self
	}

	/// What the item draws in a bar with the colors of `scheme`, as wide as the bar gives it and as
	/// tall as the bar, pressed with `ripple` and with its indicator moving with `motion`.
	fn drawn(
		self, scheme: &ColorScheme, typography: &Typography, ripple: Hsla, motion: Timing,
	) -> Stateful<Div> {
		let top = self.icon_position == IconPosition::Top;
		let unselected = Hsla::from(scheme.on_surface_variant);
		let (icon_color, label_color) = match (self.disabled, self.selected) {
			(true, _) => {
				let dimmed = unselected.alpha(DISABLED_OPACITY);
				(dimmed, dimmed)
			}
			(false, true) => {
				let icon = Hsla::from(scheme.on_secondary_container);
				(icon, if top { scheme.secondary.into() } else { icon })
			}
			(false, false) => (unselected, unselected),
		};
		let label = div()
			.type_style(typography.label_medium)
			.text_color(label_color)
			.text_center()
			.child(self.label);
		let (beside, under) = if top {
			(None, Some(label.mt(px(TOP_INDICATOR_TO_LABEL))))
		} else {
			(Some(label), None)
		};
		let indicator = div()
			.h_full()
			.w(if self.selected {
				relative(1.)
			} else {
				px(0.).into()
			})
			.opacity(if self.selected { 1. } else { 0. })
			.rounded_full()
			.bg(scheme.secondary_container)
			.transition(Animated::Size, motion)
			.transition(Animated::Opacity, motion);
		let pill = div()
			.relative()
			.flex()
			.items_center()
			.justify_center()
			.map(|pill| {
				if top {
					pill.w(px(TOP_INDICATOR_WIDTH)).h(px(TOP_INDICATOR_HEIGHT))
				} else {
					pill.min_h(px(START_INDICATOR_HEIGHT))
						.px(px(START_INDICATOR_SIDE_SPACE))
						.gap_x(px(START_ICON_TO_LABEL))
				}
			})
			.child(
				div()
					.absolute()
					.inset_0()
					.flex()
					.justify_center()
					.child(indicator),
			)
			.child(
				self.icon
					.flex_none()
					.size(px(ICON_SIZE))
					.text_color(icon_color),
			)
			.children(beside)
			.child(
				div()
					.absolute()
					.inset_0()
					.rounded_full()
					.group_ripple(ITEM, ripple),
			);
		let disabled = self.disabled;
		let selected = self.selected;
		div()
			.id(self.id)
			.group(ITEM)
			.flex()
			.flex_col()
			.items_center()
			.justify_center()
			.flex_1()
			.min_w(px(MIN_ITEM_SIZE))
			.min_h(px(MIN_ITEM_SIZE))
			.when(top, |item| item.py(px(TOP_ITEM_VERTICAL_PADDING)))
			.accessibility(|a| a.role(Role::Tab).selected(selected).disabled(disabled))
			.when(!disabled, |item| {
				item.when_some(self.on_click, |item, on_click| item.on_click(on_click))
			})
			.child(pill)
			.children(under)
	}
}
