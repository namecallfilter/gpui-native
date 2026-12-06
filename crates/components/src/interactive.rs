// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/InteractiveComponentSize.kt`.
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

//! The box that a component takes up, and the listener of a component that the app toggles.

use gpui::prelude::*;
use gpui::{
	App, DefiniteLength, Div, Length, Pixels, Refineable, StyleRefinement, Window, div, px,
};

/// A listener of a change of a component that the app toggles, which takes the state that the
/// component is to have.
pub(crate) type ChangeHandler = Box<dyn Fn(&bool, &mut Window, &mut App)>;

/// The least width and height, in dp, of the box that a component that can be clicked takes up
/// and takes touches in.
pub(crate) const MINIMUM_INTERACTIVE_SIZE: f32 = 48.;

/// The box that a component that can be clicked takes up, with `style`, the style that the app
/// gives the component: at least `least_width` dp wide and 48 dp tall, or the least size that
/// `style` gives where it is larger, with what the component draws, its one child, in a row and
/// centered down it, as [the crate's docs](crate) say.
pub(crate) fn interactive_box(style: &StyleRefinement, least_width: f32, window: &Window) -> Div {
	let rem_size = window.rem_size();
	let mut reserved = div();
	reserved.style().refine(style);
	reserved
		.flex()
		.flex_row()
		.items_center()
		.min_w(at_least(style.min_size.width, px(least_width), rem_size))
		.min_h(at_least(
			style.min_size.height,
			px(MINIMUM_INTERACTIVE_SIZE),
			rem_size,
		))
}

/// The box of a component that is only drawn, with `style`, the style that the app gives the
/// component: what the component draws, its one child, centered in it, with `padding` dp around it
/// unless `style` gives other padding.
pub(crate) fn drawn_box(style: &StyleRefinement, padding: f32) -> Div {
	let mut drawn = div().flex().items_center().justify_center().p(px(padding));
	drawn.style().refine(style);
	drawn
}

/// The least size of the box along an axis where the app's style gives it `app` and the component
/// needs `component`: the larger of the two, or `component` where `app` is a fraction of the
/// parent, which is not known until layout.
fn at_least(app: Option<Length>, component: Pixels, rem_size: Pixels) -> Length {
	match app {
		Some(Length::Definite(DefiniteLength::Absolute(app)))
			if app.to_pixels(rem_size) > component =>
		{
			app.into()
		}
		_ => component.into(),
	}
}
