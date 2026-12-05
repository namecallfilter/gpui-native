// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ProgressIndicator.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/CircularProgressIndicatorTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ProgressIndicatorTokens.kt`.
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

//! Material's circular progress indicator.

use std::f32::consts::PI;

use gpui::native::{AccessibleElement, Role, StrokeTrim};
use gpui::prelude::*;
use gpui::{
	App, Bounds, ElementId, LineCap, Path, PathBuilder, PathStyle, Pixels, ReadGlobal, Refineable,
	SharedString, StrokeOptions, StyleRefinement, Window, canvas, div, point, px,
};

use crate::Theme;

/// The diameter of the indicator, in dp.
const DIAMETER: f32 = 40.;

/// The width of the stroke of the indicator and of its track, in dp.
const STROKE_WIDTH: f32 = 4.;

/// The space between the ends of the indicator and the ends of its track, in dp.
const GAP: f32 = 4.;

/// [Material Design circular progress indicator](https://m3.material.io/components/progress-indicators/overview).
///
/// Progress indicators express an unspecified wait time or display the duration of a process.
///
/// A determinate indicator goes clockwise from the top of a circle for as much of the way around
/// as the process has come, over a track that goes the rest of the way.
///
/// The indicator is 40 dp across unless the app's style sizes it. It takes no touches, so it has no
/// box around it, and the style the app gives it is the indicator's own.
///
/// An accessibility service is told it is a progress indicator, and reads its label and its
/// progress, from 0 to 1.
#[derive(Debug, IntoElement)]
#[must_use]
pub struct CircularProgressIndicator {
	id: ElementId,
	label: SharedString,
	progress: f32,
	style: StyleRefinement,
}

impl CircularProgressIndicator {
	/// A determinate indicator, which shows `progress`, from 0 to 1, and whose `label`
	/// accessibility services read.
	///
	/// A progress under 0 is shown as 0 and one over 1 as 1, and one that is not a number as 0.
	pub fn determinate(
		id: impl Into<ElementId>, label: impl Into<SharedString>, progress: f32,
	) -> Self {
		let progress = if progress.is_nan() {
			0.
		} else {
			progress.clamp(0., 1.)
		};
		Self {
			id: id.into(),
			label: label.into(),
			progress,
			style: StyleRefinement::default(),
		}
	}
}

impl Styled for CircularProgressIndicator {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for CircularProgressIndicator {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let scheme = Theme::global(cx).colors.scheme(window);
		let (indicator, track) = (scheme.primary, scheme.secondary_container);
		let progress = self.progress;
		let mut root = div().id(self.id).size(px(DIAMETER));
		root.style().refine(&self.style);
		root.accessibility(|a| {
			a.role(Role::ProgressIndicator)
				.label(self.label)
				.range(0.0..=1.0, progress)
		})
		.child(
			canvas(
				|_, _, _| (),
				move |bounds, (), window, _| {
					let gap = gap(bounds).min(progress);
					// Where less than two gaps are left, Compose's track has a negative sweep,
					// which Android draws back from its start: this track goes over the same part of
					// the circle.
					let (start, end) = (progress + gap, 1. - gap);
					window.paint_path(arc(bounds, start.min(end), start.max(end)), track);
					window.paint_path(arc(bounds, 0., progress), indicator);
				},
			)
			.size_full(),
		)
	}
}

/// How much of the way around the circle in `bounds` the gap between the indicator and its track
/// is, with the half of the stroke's width that each round cap reaches past its end.
///
/// As in Compose, the way around is that of a circle as wide as `bounds`, and the caps are not
/// counted where `bounds` are taller than wide.
fn gap(bounds: Bounds<Pixels>) -> f32 {
	let (width, height) = (f32::from(bounds.size.width), f32::from(bounds.size.height));
	let gap = if height > width {
		GAP
	} else {
		GAP + STROKE_WIDTH
	};
	gap / (PI * width)
}

/// A stroke with round caps of the circle as wide as `bounds`, at their top left, from `start` to
/// `end` of the way around it, clockwise from its top.
fn arc(bounds: Bounds<Pixels>, start: f32, end: f32) -> Path<Pixels> {
	let options = StrokeOptions::default()
		.with_line_width(STROKE_WIDTH)
		.with_line_cap(LineCap::Round);
	let mut builder = PathBuilder::default()
		.with_style(PathStyle::Stroke(options))
		.trim(start, end);
	let width = f32::from(bounds.size.width);
	let radius = (width - STROKE_WIDTH) / 2.;
	let at = |x: f32, y: f32| {
		bounds.origin + point(px(width / 2. + x * radius), px(width / 2. + y * radius))
	};
	builder.move_to(at(0., -1.));
	for to in [at(1., 0.), at(0., 1.), at(-1., 0.), at(0., -1.)] {
		builder.arc_to(point(px(radius), px(radius)), px(0.), false, true, to);
	}
	builder
		.build()
		.expect("an indicator's bounds and progress are finite")
}
