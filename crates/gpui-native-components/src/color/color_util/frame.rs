// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/androidMain/kotlin/androidx/compose/material3/internal/colorUtil/Frame.android.kt`.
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

//! The viewing conditions that CAM16 takes a color to be seen in.

use std::f64::consts::PI;

use super::cam_utils::{WHITE_POINT_D65, XYZ_TO_CAM16RGB, y_from_lstar};
use super::kotlin_math::{narrow, pow, sqrt};

/// The factors that CAM16 derives from its viewing conditions, of upstream's `Frame.Default` only,
/// which is all that `setLuminance` uses.
#[derive(Debug, Clone, Copy, PartialEq)]
pub(super) struct Frame {
	pub(super) n: f32,
	pub(super) aw: f32,
	pub(super) nbb: f32,
	pub(super) ncb: f32,
	pub(super) c: f32,
	pub(super) nc: f32,
	pub(super) rgb_d: [f32; 3],
	pub(super) fl: f32,
	pub(super) z: f32,
}

impl Default for Frame {
	/// Upstream's `Frame.Default`, the viewing conditions that sRGB assumes.
	#[expect(
		clippy::many_single_char_names,
		reason = "upstream's names for the quantities of CAM16"
	)]
	fn default() -> Self {
		// Standard viewing conditions assumed in RGB specification - Stokes, Anderson, Chandrasekar,
		// Motta - A Standard Default Color Space for the Internet: sRGB, 1996.
		//
		// White point = D65
		//
		// Luminance of adapting field: 200 / Pi / 5, units are cd/m^2.
		//
		// sRGB ambient illuminance = 64 lux (per sRGB spec). However, the spec notes this is
		// artificially low and based on monitors in 1990s. Use 200, the sRGB spec says this is the
		// real average, and a survey of lux values on Wikipedia confirms this is a comfortable
		// default: somewhere between a very dark overcast day and office lighting.
		//
		// Per CAM16 introduction paper (Li et al, 2017) Ew = pi * lw, and La = lw * Yb/Yw
		// Ew = ambient environment luminance, in lux.
		// Yb/Yw is taken to be midgray, ~20% relative luminance (XYZ Y 18.4, CIELAB L* 50).
		// Therefore La = (Ew / pi) * .184
		// La = 200 / pi * .184
		// Image surround to 10 degrees = ~20% relative luminance = CIELAB L* 50
		//
		// Not from sRGB standard:
		// Surround = average, 2.0.
		// Discounting illuminant = false, doesn't occur for self-luminous displays
		let whitepoint = WHITE_POINT_D65;
		let adapting_luminance = narrow(200.0 / PI * y_from_lstar(50.0) / 100.0);
		let background_lstar: f32 = 50.0;
		let surround: f32 = 2.0;

		// Transform white point XYZ to 'cone'/'rgb' responses
		let matrix = XYZ_TO_CAM16RGB;
		let r_w = (whitepoint[0] * matrix[0][0])
			+ (whitepoint[1] * matrix[0][1])
			+ (whitepoint[2] * matrix[0][2]);
		let g_w = (whitepoint[0] * matrix[1][0])
			+ (whitepoint[1] * matrix[1][1])
			+ (whitepoint[2] * matrix[1][2]);
		let b_w = (whitepoint[0] * matrix[2][0])
			+ (whitepoint[1] * matrix[2][1])
			+ (whitepoint[2] * matrix[2][2]);

		// Scale input surround, domain (0, 2), to CAM16 surround, domain (0.8, 1.0)
		let f = 0.8 + (surround / 10.0);
		// "Exponential non-linearity"
		let c = if f64::from(f) >= 0.9 {
			lerp(0.59, 0.69, (f - 0.9) * 10.0)
		} else {
			lerp(0.525, 0.59, (f - 0.8) * 10.0)
		};
		// Calculate degree of adaptation to illuminant
		let mut d = f
			* (1.0 - ((1.0 / 3.6) * narrow(f64::from((-adapting_luminance - 42.0) / 92.0).exp())));
		// Per Li et al, if D is greater than 1 or less than 0, set it to 1 or 0.
		d = if f64::from(d) > 1.0 {
			1.0
		} else if f64::from(d) < 0.0 {
			0.0
		} else {
			d
		};
		// Chromatic induction factor
		let nc = f;

		// Cone responses to the whitepoint, adjusted for illuminant discounting.
		//
		// Why use 100.0 instead of the white point's relative luminance?
		//
		// Some papers and implementations, for both CAM02 and CAM16, use the Y value of the
		// reference white instead of 100. Fairchild's Color Appearance Models (3rd edition) notes
		// that this is in error: it was included in the CIE 2004a report on CIECAM02, but, later
		// parts of the conversion process account for scaling of appearance relative to the white
		// point relative luminance. This part should simply use 100 as luminance.
		let rgb_d = [
			d * (100.0 / r_w) + 1.0 - d,
			d * (100.0 / g_w) + 1.0 - d,
			d * (100.0 / b_w) + 1.0 - d,
		];
		// Luminance-level adaptation factor
		let k = 1.0 / (5.0 * adapting_luminance + 1.0);
		let k4 = k * k * k * k;
		let k4_f = 1.0 - k4;
		let fl = (k4 * adapting_luminance)
			+ (0.1 * k4_f * k4_f * narrow((5.0 * f64::from(adapting_luminance)).cbrt()));

		// Intermediate factor, ratio of background relative luminance to white relative
		// luminance
		let n = narrow(y_from_lstar(f64::from(background_lstar))) / whitepoint[1];

		// Base exponential nonlinearity note Schlomer 2018 has a typo and uses 1.58, the correct
		// factor is 1.48
		let z = 1.48 + sqrt(n);

		// Luminance-level induction factors
		let nbb = 0.725 / pow(n, 0.2);

		// Discounted cone responses to the white point, adjusted for post-chromatic adaptation
		// perceptual nonlinearities.
		let rgb_a_factors = [
			pow(fl * rgb_d[0] * r_w / 100.0, 0.42),
			pow(fl * rgb_d[1] * g_w / 100.0, 0.42),
			pow(fl * rgb_d[2] * b_w / 100.0, 0.42),
		];

		let rgb_a = rgb_a_factors.map(|factor| (400.0 * factor) / (factor + 27.13));

		let aw = ((2.0 * rgb_a[0]) + rgb_a[1] + (0.05 * rgb_a[2])) * nbb;

		Self {
			n,
			aw,
			nbb,
			ncb: nbb,
			c,
			nc,
			rgb_d,
			fl,
			z,
		}
	}
}

fn lerp(start: f32, stop: f32, amount: f32) -> f32 {
	(1.0 - amount) * start + amount * stop
}
