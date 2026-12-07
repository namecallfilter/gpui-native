// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/MotionScheme.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/StandardMotionTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ExpressiveMotionTokens.kt`.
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

//! Material's motion schemes.

use gpui::native::Timing;
use gpui::{Pixels, px};

/// Stops that move a length from `from` dp to `to` dp as a value that a spring moves goes from 0 to
/// 1, and on past either as far as the spring carries the value, less than a whole step, as
/// upstream's `lerp` of a `Dp` does.
pub(crate) fn lerped(from: f32, to: f32) -> [(f32, Pixels); 2] {
	let step = to - from;
	[(-1., px(from - step)), (2., px(to + step))]
}

/// A motion scheme provides all the springs that components move by.
///
/// Motion schemes are designed to create a harmonious motion for components in the app.
///
/// There are two built-in schemes, a [`standard`](Self::standard) and an
/// [`expressive`](Self::expressive), that can be used as-is or customized.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct MotionScheme {
	/// A default spatial motion.
	///
	/// This motion is designed to be applied to animations that may change the shape or bounds of
	/// the component. For color or alpha animations use the `effects` equivalent which ensures a
	/// "non-spatial" motion.
	pub default_spatial: Timing,
	/// A fast spatial motion.
	///
	/// This motion is designed to be applied to animations that may change the shape or bounds of
	/// the component. For color or alpha animations use the `effects` equivalent which ensures a
	/// "non-spatial" motion.
	pub fast_spatial: Timing,
	/// A slow spatial motion.
	///
	/// This motion is designed to be applied to animations that may change the shape or bounds of
	/// the component. For color or alpha animations use the `effects` equivalent which ensures a
	/// "non-spatial" motion.
	pub slow_spatial: Timing,
	/// A default effects motion.
	///
	/// This motion is designed to be applied to animations that do not change the shape or bounds
	/// of the component. For example, color animation.
	pub default_effects: Timing,
	/// A fast effects motion.
	///
	/// This motion is designed to be applied to animations that do not change the shape or bounds
	/// of the component. For example, color animation.
	pub fast_effects: Timing,
	/// A slow effects motion.
	///
	/// This motion is designed to be applied to animations that do not change the shape or bounds
	/// of the component. For example, color animation.
	pub slow_effects: Timing,
}

impl MotionScheme {
	/// Returns a standard Material motion scheme.
	///
	/// The standard scheme is Material's basic motion scheme for utilitarian UI elements and
	/// recurring interactions. It provides a linear motion feel.
	#[must_use]
	pub fn standard() -> Self {
		Self {
			default_spatial: Timing::spring(700., 0.9),
			fast_spatial: Timing::spring(1400., 0.9),
			slow_spatial: Timing::spring(300., 0.9),
			default_effects: Timing::spring(1600., 1.),
			fast_effects: Timing::spring(3800., 1.),
			slow_effects: Timing::spring(800., 1.),
		}
	}

	/// Returns an expressive Material motion scheme.
	///
	/// The expressive scheme is Material's recommended motion scheme for prominent UI elements and
	/// hero interactions. It provides a visually engaging motion feel.
	#[must_use]
	pub fn expressive() -> Self {
		Self {
			default_spatial: Timing::spring(380., 0.8),
			fast_spatial: Timing::spring(800., 0.6),
			slow_spatial: Timing::spring(200., 0.8),
			default_effects: Timing::spring(1600., 1.),
			fast_effects: Timing::spring(3800., 1.),
			slow_effects: Timing::spring(800., 1.),
		}
	}
}
