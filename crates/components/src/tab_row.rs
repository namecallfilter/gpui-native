// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/TabRow.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/PrimaryNavigationTabTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/SecondaryNavigationTabTokens.kt`.
//
// Copyright 2022 The Android Open Source Project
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

//! Material's fixed tab rows.

use std::fmt;

use gpui::native::{Accessibility, AccessibleElement, Animated, StyledExt, TransitionElement};
use gpui::prelude::*;
use gpui::{
	App, Bounds, Entity, Hsla, Pixels, ReadGlobal, StyleRefinement, Window, div, px, relative,
};

use crate::tab::{INDICATOR_HEIGHT, Tab};
use crate::{Divider, Theme};

/// The least width of a primary tab row's indicator, in dp.
const MIN_INDICATOR_WIDTH: f32 = 24.;

/// [Material Design fixed tabs](https://m3.material.io/components/tabs/overview).
///
/// A tab row contains a row of [`Tab`]s, and displays an indicator underneath the currently
/// selected tab. A tab row places its tabs evenly spaced along the entire row, with each tab
/// taking up an equal amount of space.
///
/// The row is as wide as its parent, and as tall as its tallest tab, on the theme's surface color,
/// with a [horizontal divider](crate::Divider) along its bottom and the indicator over it. The
/// indicator slides to the tab that becomes selected, and a primary row's indicator takes that
/// tab's width, with the theme's `default_spatial`.
///
/// The row lays its tabs out itself, so it takes them with [`tab`](Self::tab) and
/// [`tabs`](Self::tabs) rather than as children. The style that the app gives the row is its own.
#[derive(IntoElement)]
#[must_use]
pub struct TabRow {
	kind: Kind,
	selected: usize,
	tabs: Vec<Tab>,
	style: StyleRefinement,
}

/// Which tab row a [`TabRow`] is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Kind {
	Primary,
	Secondary,
}

impl fmt::Debug for TabRow {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("TabRow")
			.field("kind", &self.kind)
			.field("selected", &self.selected)
			.field("tabs", &self.tabs)
			.finish_non_exhaustive()
	}
}

impl TabRow {
	/// A row of primary tabs, of which the one at `selected`, counted from 0, is selected.
	///
	/// Primary tabs are placed at the top of the content pane under a top app bar. They display the
	/// main content destinations. Fixed tabs display all tabs in a set simultaneously. They are
	/// best for switching between related content quickly, such as between transportation methods
	/// in a map. To navigate between fixed tabs, tap an individual tab, or swipe left or right in
	/// the content area.
	///
	/// The tabs' content is in the theme's primary color, and the indicator is 3 dp tall, with
	/// rounded ends, as wide as the selected tab's content and at least 24 dp, under its middle.
	pub fn primary(selected: usize) -> Self {
		Self::new(Kind::Primary, selected)
	}

	/// A row of secondary tabs, of which the one at `selected`, counted from 0, is selected.
	///
	/// Secondary tabs are used within a content area to further separate related content and
	/// establish hierarchy. Fixed tabs display all tabs in a set simultaneously. To navigate
	/// between fixed tabs, tap an individual tab, or swipe left or right in the content area.
	///
	/// The tabs' content is in the theme's on surface color, and the indicator is 3 dp tall and as
	/// wide as the selected tab.
	pub fn secondary(selected: usize) -> Self {
		Self::new(Kind::Secondary, selected)
	}

	fn new(kind: Kind, selected: usize) -> Self {
		Self {
			kind,
			selected,
			tabs: Vec::new(),
			style: StyleRefinement::default(),
		}
	}

	/// Puts `tab` at the end of the row.
	pub fn tab(mut self, tab: Tab) -> Self {
		self.tabs.push(tab);
		self
	}

	/// Puts `tabs` at the end of the row, in order.
	pub fn tabs(mut self, tabs: impl IntoIterator<Item = Tab>) -> Self {
		self.tabs.extend(tabs);
		self
	}
}

impl Styled for TabRow {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for TabRow {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let motion = theme.motion.default_spatial;
		let indicator_color = scheme.primary;
		let content: Hsla = match self.kind {
			Kind::Primary => scheme.primary.into(),
			Kind::Secondary => scheme.on_surface.into(),
		};
		let count = self.tabs.len();
		let mut row = div().w_full().bg(scheme.surface);
		row.style().refine(&self.style);
		let mut selected_width = None;
		let tabs: Vec<_> = self
			.tabs
			.into_iter()
			.enumerate()
			.map(|(index, tab)| {
				let selected = index == self.selected;
				let measured = (self.kind == Kind::Primary).then(|| {
					let width =
						window.use_keyed_state(tab.id().clone(), cx, |_, _| ContentWidth(None));
					if selected {
						selected_width = width.read(cx).0;
					}
					measured_by(width)
				});
				tab.drawn(selected, content, measured, window, cx)
			})
			.collect();
		let indicator = (self.selected < count).then(|| {
			let indicator = div()
				.absolute()
				.bottom_0()
				.left_0()
				.flex()
				.justify_center()
				.w(relative(1. / float(count)))
				.h(px(INDICATOR_HEIGHT))
				.translate_x(relative(float(self.selected)))
				.transition(Animated::Translate, motion);
			match self.kind {
				Kind::Primary => indicator.children(selected_width.map(|width| {
					div()
						.h_full()
						.w(px(width.max(MIN_INDICATOR_WIDTH)))
						.rounded(px(INDICATOR_HEIGHT / 2.))
						.bg(indicator_color)
						.transition(Animated::Size, motion)
				})),
				Kind::Secondary => indicator.bg(indicator_color),
			}
		});
		row.child(
			div()
				.relative()
				.flex()
				.w_full()
				.accessibility(Accessibility::selectable_group)
				.children(tabs)
				.child(Divider::horizontal().absolute().bottom_0().left_0())
				.children(indicator),
		)
	}
}

/// How wide the host lays out a tab's content, once it has.
struct ContentWidth(Option<f32>);

/// A listener of the frame of a tab's content that keeps its width in `width`.
fn measured_by(
	width: Entity<ContentWidth>,
) -> impl Fn(&Bounds<Pixels>, &mut Window, &mut App) + 'static {
	move |bounds, _, cx| {
		let laid_out = f32::from(bounds.size.width);
		width.update(cx, |width, cx| {
			if width.0 != Some(laid_out) {
				width.0 = Some(laid_out);
				cx.notify();
			}
		});
	}
}

/// `n` as an `f32`, for the count and the places of a row's tabs.
#[expect(
	clippy::cast_precision_loss,
	reason = "a row has far fewer than 2^24 tabs, which an `f32` holds exactly"
)]
fn float(n: usize) -> f32 {
	n as f32
}
