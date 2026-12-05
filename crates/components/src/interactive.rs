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

//! The box that a component that can be clicked takes up.

use gpui::prelude::*;
use gpui::{Div, Refineable, StyleRefinement, div, px};

/// The least width and height, in dp, of the box that a component that can be clicked takes up
/// and takes touches in.
pub(crate) const MINIMUM_INTERACTIVE_SIZE: f32 = 48.;

/// The box that a component that can be clicked takes up, with `style`, the style that the app
/// gives the component: at least `least_width` dp wide and 48 dp tall, with what the component
/// draws, its one child, centered in it, as [the crate's docs](crate) say.
pub(crate) fn interactive_box(style: &StyleRefinement, least_width: f32) -> Div {
	let mut reserved = div();
	reserved.style().refine(style);
	reserved
		.flex()
		.flex_row()
		.items_center()
		.justify_center()
		.min_w(px(least_width))
		.min_h(px(MINIMUM_INTERACTIVE_SIZE))
}
