// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/NavigationDrawer.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/WideNavigationRail.kt`.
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

//! How a back gesture scales a container at the left edge of the window, such as a navigation
//! drawer's sheet or an expanded rail.

use gpui::native::Bound;
use gpui::{Pixels, Size, relative};

use crate::bottom_sheet::eased_stops;

/// How far, in dp, a back gesture scales a container at the left edge at its end.
#[derive(Clone, Copy)]
pub(crate) struct BackDistances {
	/// How much wider the container is drawn at the end of a gesture from the left edge.
	pub(crate) grow: f32,
	/// How much narrower it is drawn at the end of a gesture from the right edge.
	pub(crate) shrink: f32,
	/// How much shorter it is drawn at the end of either.
	pub(crate) height: f32,
}

/// How a back gesture scales a container laid out at a size, as upstream's
/// `calculatePredictiveBackScaleX` and `calculatePredictiveBackScaleY` scale it about the middle of
/// its left edge, and how the layout in it keeps its proportions, scaled about the middle of its
/// right edge, as upstream's does.
#[derive(Clone, Copy)]
pub(crate) struct BackScale {
	/// How much of its width the container gains at the end of a gesture from the left edge.
	growth: f32,
	/// How much of its width the container loses at the end of a gesture from the right edge.
	shrinkage: f32,
	/// How much of its height the container loses at the end of the gesture.
	height_loss: f32,
}

impl BackScale {
	/// How a gesture scales a container laid out at `size` by `distances`, or all of its width or
	/// height where that is less, which has none while it has no width or no height, as
	/// upstream's has none.
	pub(crate) fn new(size: Size<Pixels>, distances: BackDistances) -> Option<Self> {
		let width = f32::from(size.width);
		let height = f32::from(size.height);
		(width > 0. && height > 0.).then(|| Self {
			growth: distances.grow.min(width) / width,
			shrinkage: distances.shrink.min(width) / width,
			height_loss: distances.height.min(height) / height,
		})
	}

	pub(crate) fn scale_x(self) -> Bound {
		Bound::scale_x(sided_stops(move |eased| self.x(eased)))
	}

	/// How far right the container is drawn, so that it scales about its left edge and not its
	/// middle.
	pub(crate) fn translate_x(self) -> Bound {
		Bound::translate_x(sided_stops(move |eased| {
			relative((self.x(eased) - 1.) / 2.)
		}))
	}

	pub(crate) fn scale_y(self) -> Bound {
		Bound::scale_y(sided_stops(move |eased| self.y(eased)))
	}

	/// How wide the layout in the container is drawn, so that it keeps its proportions in the
	/// scaled container.
	pub(crate) fn content_scale_x(self) -> Bound {
		Bound::scale_x(sided_stops(move |eased| self.content_x(eased)))
	}

	/// How far right the layout is drawn, so that it scales about its right edge.
	pub(crate) fn content_translate_x(self) -> Bound {
		Bound::translate_x(sided_stops(move |eased| {
			relative((1. - self.content_x(eased)) / 2.)
		}))
	}

	/// The container's width scale at the gesture's eased progress, which is below 0 for a gesture
	/// from the right edge.
	fn x(self, eased: f32) -> f32 {
		if eased < 0. {
			1. + self.shrinkage * eased
		} else {
			1. + self.growth * eased
		}
	}

	fn y(self, eased: f32) -> f32 {
		1. - self.height_loss * eased.abs()
	}

	fn content_x(self, eased: f32) -> f32 {
		self.y(eased) / self.x(eased)
	}
}

/// Stops of a back value at which a prop is `prop` of the gesture's progress, eased as upstream's
/// `PredictiveBack.transform` eases it, and below 0 for a gesture from the right edge.
fn sided_stops<T>(prop: impl Fn(f32) -> T) -> impl Iterator<Item = (f32, T)> {
	eased_stops(|eased| eased).map(move |(at, eased)| (at, prop(eased.copysign(at))))
}
