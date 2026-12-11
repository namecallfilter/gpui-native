// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/NavigationDrawer.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/NavigationDrawerTokens.kt`.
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

//! The sheet of a navigation drawer, which holds its content.

use std::fmt;

use gpui::native::{
	AccessibleElement, BackHandlingElement, Bound, DrivenElement, MeasuredElement, SafeAreaElement,
	Sides, WindowExt,
};
use gpui::prelude::*;
use gpui::{AnyElement, App, Bounds, Div, Entity, Pixels, ReadGlobal, Window, div, px, relative};

use super::state::{DrawerState, DrawerValue, MAX_WIDTH};
use crate::Theme;

/// The content of a navigation drawer's sheet, which the drawer draws as its kind of drawer has
/// it.
///
/// Its children are laid out in a column, as tall as the drawer and padded by the top, the
/// bottom and the left of the safe area, in a sheet as wide as the drawer up to 360 dp.
#[derive(Default)]
#[must_use]
pub struct DrawerSheet {
	children: Vec<AnyElement>,
}

impl fmt::Debug for DrawerSheet {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("DrawerSheet").finish_non_exhaustive()
	}
}

impl DrawerSheet {
	/// A sheet with no content.
	pub fn new() -> Self {
		Self::default()
	}

	/// The sheet of a permanent drawer, in the layout at its left: on the theme's surface color.
	pub(super) fn permanent(self, window: &Window, cx: &App) -> Div {
		let scheme = Theme::global(cx).colors.scheme(window);
		div()
			.flex_none()
			.w(px(MAX_WIDTH))
			.max_w_full()
			.h_full()
			.bg(scheme.surface)
			.text_color(scheme.on_surface)
			.accessibility(|a| a.pane_title(window.host_strings().navigation_menu.clone()))
			.child(self.content())
	}

	/// The sheet of a drawer whose state is `state`, of `kind`, which slides in from off its left
	/// edge as the drawer opens, and is hidden while the drawer is closed. Back closes the drawer
	/// while it is open or opening, and its predictive gesture scales the sheet. An accessibility
	/// service's dismiss closes the drawer while it is open.
	pub(super) fn sliding(
		self, state: &Entity<DrawerState>, kind: Sliding, window: &Window, cx: &App,
	) -> impl IntoElement {
		let scheme = Theme::global(cx).colors.scheme(window);
		let corner = Theme::global(cx).shapes.large;
		let drawer = state.read(cx);
		let id = state.entity_id().as_u64();
		let back = drawer.back().clone();
		let scale = drawer.back_scale();
		let backed = (drawer.target_value() == DrawerValue::Open).then(|| state.clone());
		let dismissed = drawer.is_open().then(|| state.clone());
		let laid_out = state.clone();
		let content = self.content().when_some(scale, |content, scale| {
			content
				.bind(&back, scale.content_scale_x())
				.bind(&back, scale.content_translate_x())
		});
		let container = div()
			.id(("navigation-drawer-sheet", id))
			.flex()
			.size_full()
			.text_color(scheme.on_surface)
			.map(|container| match kind {
				Sliding::Modal => container
					.bg(scheme.surface_container_low)
					.rounded_tr(corner)
					.rounded_br(corner),
				Sliding::Dismissible => container.bg(scheme.surface),
			})
			.accessibility(|a| a.pane_title(window.host_strings().navigation_menu.clone()))
			.when_some(dismissed, |container, state| {
				container.on_dismiss_action(move |_, _, cx| {
					state.update(cx, |state, cx| state.close(cx).detach());
				})
			})
			.when_some(backed, |container, state| {
				container
					.on_back(move |_, _, cx| state.update(cx, DrawerState::backed))
					.back_value(&back)
					.when_some(scale, |container, scale| {
						container
							.bind(&back, scale.scale_x())
							.bind(&back, scale.translate_x())
							.bind(&back, scale.scale_y())
					})
			})
			.child(content);
		div()
			.id(("navigation-drawer-slid", id))
			.absolute()
			.top_0()
			.left_0()
			.h_full()
			.w(px(MAX_WIDTH))
			.max_w_full()
			.bind(
				drawer.value(),
				Bound::translate_x([(0., relative(-1.)), (1., relative(0.))]),
			)
			.bind(drawer.value(), Bound::hidden_at(0.))
			.on_layout(move |bounds: &Bounds<Pixels>, _, cx| {
				laid_out.update(cx, |state, cx| state.laid_out(bounds.size, cx));
			})
			.child(container)
	}

	/// The sheet's children in a column, padded by the safe area at the drawer's edge.
	fn content(self) -> Div {
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding_at(Sides::TOP | Sides::BOTTOM | Sides::LEFT)
			.children(self.children)
	}
}

impl ParentElement for DrawerSheet {
	fn extend(&mut self, elements: impl IntoIterator<Item = AnyElement>) {
		self.children.extend(elements);
	}
}

/// A kind of drawer whose sheet slides in and out.
#[derive(Clone, Copy)]
pub(super) enum Sliding {
	/// Over the content and a scrim, on the theme's surface container low color, with the theme's
	/// large corners at its right: `ModalDrawerSheet`.
	Modal,
	/// Beside the content, which it pushes aside, on the theme's surface color:
	/// `DismissibleDrawerSheet`.
	Dismissible,
}
