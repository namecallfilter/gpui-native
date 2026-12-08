// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/androidDeviceTest/kotlin/androidx/compose/material3/ColorUtilTest.kt`.
//
// Copyright 2023 The Android Open Source Project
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

//! Upstream's tests of the color math that is ported, with its expected values, but for those of
//! CAM16-UCS and color distance, which are not ported, and material-color-utilities' tests of the
//! same math, as `UPSTREAM.md` lists them.

use gpui::Rgba;

use super::cam_utils::{lstar_from_int, signum, y_from_lstar};
use super::frame::Frame;
use super::{Cam, solve_to_int};
use crate::ColorScheme;
use crate::color::dynamic::{argb, set_luminance};

const BLACK: u32 = 0xff00_0000;
const WHITE: u32 = 0xffff_ffff;
const MIDGRAY: u32 = 0xff77_7777;

const RED: u32 = 0xffff_0000;
const GREEN: u32 = 0xff00_ff00;
const BLUE: u32 = 0xff00_00ff;
const MAGENTA: u32 = 0xffff_00ff;
const CYAN: u32 = 0xff00_ffff;

/// Upstream's `Cam.getInt`, which in the default viewing conditions is `HctSolver.solveToInt`.
fn get_int(hue: f32, chroma: f32, lstar: f32) -> u32 {
	solve_to_int(f64::from(hue), f64::from(chroma), f64::from(lstar))
}

/// Asserts that `actual` is `expected` within upstream's tolerance of 0.001.
#[track_caller]
fn assert_near(expected: f32, actual: f32) {
	assert!(
		(expected - actual).abs() <= 0.001,
		"{actual} is not {expected}"
	);
}

#[test]
fn set_luminance_0_returns_black() {
	for color in [RED, BLUE, GREEN, MAGENTA, CYAN, WHITE, BLACK] {
		assert_eq!(set_luminance(color, 0.), BLACK);
	}
}

#[test]
fn set_luminance_100_returns_white() {
	for color in [RED, BLUE, GREEN, MAGENTA, CYAN, WHITE, BLACK] {
		assert_eq!(set_luminance(color, 100.), WHITE);
	}
}

/// Upstream's grays but for L* 99, which upstream expects to be white, where its code gives
/// `#FCFCFC`, the gray of L* 99.
#[test]
fn set_luminance_from_black() {
	let expected: [(f32, u32); 24] = [
		(0., 0xff00_0000),
		(0.25, 0xff01_0101),
		(0.5, 0xff02_0202),
		(0.75, 0xff03_0303),
		(1., 0xff04_0404),
		(2., 0xff07_0707),
		(3., 0xff0b_0b0b),
		(4., 0xff0e_0e0e),
		(5., 0xff11_1111),
		(6., 0xff13_1313),
		(7., 0xff15_1515),
		(8., 0xff18_1818),
		(9., 0xff19_1919),
		(10., 0xff1b_1b1b),
		(20., 0xff30_3030),
		(30., 0xff47_4747),
		(40., 0xff5e_5e5e),
		(50., 0xff77_7777),
		(60., 0xff91_9191),
		(70., 0xffab_abab),
		(80., 0xffc6_c6c6),
		(90., 0xffe2_e2e2),
		(98., 0xfff9_f9f9),
		(100., 0xffff_ffff),
	];
	let hex = |(lstar, argb): (f32, u32)| (lstar, format!("{argb:08x}"));
	let actual = expected.map(|(lstar, _)| hex((lstar, set_luminance(BLACK, lstar))));
	assert_eq!(actual, expected.map(hex));
}

/// The tones of blue that material-color-utilities expects of `TonalPalette.fromInt(0xff0000ff)` in
/// `typescript/palettes/palettes_test.ts` at commit fac5217ed82f8e9674d4b23e590afd33862fcd2b, whose
/// `HctSolver` is the one upstream ports. They stand for upstream's tables of red, green and blue,
/// which are not the colors its code gives: they have red at L* 0 a dark red, where upstream's
/// `setLuminance0_returnsBlack` has it black, and upstream's tolerance of 1 on channels of 0 to 1
/// lets them pass.
#[test]
fn set_luminance_gives_the_tones_of_material_color_utilities() {
	let expected: [(f32, u32); 12] = [
		(100., 0xffff_ffff),
		(95., 0xfff1_efff),
		(90., 0xffe0_e0ff),
		(80., 0xffbe_c2ff),
		(70., 0xff9d_a3ff),
		(60., 0xff7c_84ff),
		(50., 0xff5a_64ff),
		(40., 0xff34_3dff),
		(30., 0xff00_00ef),
		(20., 0xff00_01ac),
		(10., 0xff00_006e),
		(0., 0xff00_0000),
	];
	let hex = |(tone, argb): (f32, u32)| (tone, format!("{argb:08x}"));
	let actual = expected.map(|(tone, _)| hex((tone, set_luminance(BLUE, tone))));
	assert_eq!(actual, expected.map(hex));
}

/// The tones of blue's hue at chroma 16 and at a third of blue's chroma that
/// material-color-utilities expects of `CorePalette.of(0xff0000ff).a2` and
/// `CorePalette.contentOf(0xff0000ff).a2` in `typescript/palettes/palettes_test.ts`.
#[test]
fn tones_of_blue_s_hue_at_less_chroma_are_material_color_utilities_ones() {
	let blue = Cam::from_int(BLUE);
	let at_16: [(u16, u32); 12] = [
		(100, 0xffff_ffff),
		(95, 0xfff1_efff),
		(90, 0xffe1_e0f9),
		(80, 0xffc5_c4dd),
		(70, 0xffa9_a9c1),
		(60, 0xff8f_8fa6),
		(50, 0xff75_758b),
		(40, 0xff5c_5d72),
		(30, 0xff44_4559),
		(20, 0xff2e_2f42),
		(10, 0xff19_1a2c),
		(0, 0xff00_0000),
	];
	let at_a_third: [(u16, u32); 12] = [
		(100, 0xffff_ffff),
		(95, 0xfff1_efff),
		(90, 0xffe0_e0ff),
		(80, 0xffc1_c3f4),
		(70, 0xffa5_a7d7),
		(60, 0xff8b_8dbb),
		(50, 0xff71_73a0),
		(40, 0xff58_5b86),
		(30, 0xff40_436d),
		(20, 0xff2a_2d55),
		(10, 0xff14_173f),
		(0, 0xff00_0000),
	];
	for (chroma, expected) in [(16.0, at_16), (blue.chroma / 3., at_a_third)] {
		let hex = |(tone, argb): (u16, u32)| (tone, format!("{argb:08x}"));
		let actual =
			expected.map(|(tone, _)| hex((tone, get_int(blue.hue, chroma, f32::from(tone)))));
		assert_eq!(actual, expected.map(hex), "chroma {chroma}");
	}
}

#[test]
fn y_from_midgray() {
	assert!((y_from_lstar(50.0) - 18.418).abs() <= 0.001);
}

#[test]
fn y_from_black() {
	assert!(y_from_lstar(0.0).abs() <= 0.001);
}

#[test]
fn y_from_white() {
	assert!((y_from_lstar(100.0) - 100.0).abs() <= 0.001);
}

/// The Y of L* that material-color-utilities expects in `typescript/utils/utils_test.ts`, to its
/// five decimals, among them those below L* 8, where Y is linear in L*.
#[test]
fn y_from_lstar_gives_material_color_utilities_values() {
	let expected: [(f64, f64); 26] = [
		(0.0, 0.0),
		(0.1, 0.011_070_5),
		(0.2, 0.022_141_1),
		(0.3, 0.033_211_6),
		(0.4, 0.044_282_2),
		(0.5, 0.055_352_8),
		(1.0, 0.110_705_6),
		(2.0, 0.221_411_2),
		(3.0, 0.332_116_9),
		(4.0, 0.442_822_5),
		(5.0, 0.553_528_2),
		(8.0, 0.885_645_1),
		(10.0, 1.126_019_9),
		(15.0, 1.908_583_2),
		(20.0, 2.989_052_4),
		(25.0, 4.415_476_7),
		(30.0, 6.235_905_5),
		(40.0, 11.250_973_7),
		(50.0, 18.418_651_8),
		(60.0, 28.123_334_2),
		(70.0, 40.749_415_7),
		(80.0, 56.681_290_7),
		(90.0, 76.303_353_9),
		(95.0, 87.618_329_4),
		(99.0, 97.436_023_9),
		(100.0, 100.0),
	];
	for (lstar, y) in expected {
		let actual = y_from_lstar(lstar);
		assert!(
			(actual - y).abs() < 0.000_005,
			"the Y of L* {lstar} is {actual}, not {y}"
		);
	}
}

/// material-color-utilities' `Signum` test in `cpp/utils/utils_test.cc`.
#[test]
fn signum_is_the_sign_of_a_number_or_0() {
	assert_eq!(
		[0.001, 3.0, 100.0, -0.002, -4.0, -101.0, 0.0].map(signum),
		[1.0, 1.0, 1.0, -1.0, -1.0, -1.0, 0.0]
	);
}

/// The L* that material-color-utilities expects in `cpp/utils/utils_test.cc`, within its 0.0001,
/// of a color and of one whose channels are so dark that they are linear.
#[test]
fn lstar_of_material_color_utilities_colors() {
	for (color, lstar) in [(0xff89_bce1, 74.011), (0xff01_0204, 0.529_651)] {
		let actual = lstar_from_int(color);
		assert!(
			(actual - lstar).abs() <= 0.0001,
			"the L* of {color:08x} is {actual}, not {lstar}"
		);
	}
}

#[test]
fn cam_from_red() {
	let cam = Cam::from_int(RED);
	assert_near(113.357, cam.chroma);
	assert_near(27.408, cam.hue);
}

#[test]
fn cam_from_green() {
	let cam = Cam::from_int(GREEN);
	assert_near(108.410, cam.chroma);
	assert_near(142.139, cam.hue);
}

#[test]
fn cam_from_blue() {
	let cam = Cam::from_int(BLUE);
	assert_near(87.230, cam.chroma);
	assert_near(282.788, cam.hue);
}

#[test]
fn cam_from_black() {
	let cam = Cam::from_int(BLACK);
	assert_near(0.0, cam.chroma);
	assert_near(0.0, cam.hue);
}

#[test]
fn cam_from_white() {
	let cam = Cam::from_int(WHITE);
	assert_near(2.869, cam.chroma);
	assert_near(209.492, cam.hue);
}

/// Asserts that the hue, the chroma and the L* of `color` give `color` back.
#[track_caller]
fn assert_gamut_maps_to_itself(color: u32) {
	let cam = Cam::from_int(color);
	assert_eq!(
		format!(
			"{:08x}",
			get_int(cam.hue, cam.chroma, lstar_from_int(color))
		),
		format!("{color:08x}")
	);
}

#[test]
fn red_from_gamut_map() {
	assert_gamut_maps_to_itself(RED);
}

#[test]
fn green_from_gamut_map() {
	assert_gamut_maps_to_itself(GREEN);
}

#[test]
fn blue_from_gamut_map() {
	assert_gamut_maps_to_itself(BLUE);
}

#[test]
fn white_from_gamut_map() {
	assert_gamut_maps_to_itself(WHITE);
}

#[test]
fn black_from_gamut_map() {
	assert_gamut_maps_to_itself(BLACK);
}

#[test]
fn midgray_from_gamut_map() {
	assert_gamut_maps_to_itself(MIDGRAY);
}

#[test]
fn random_green_from_gamut_map() {
	assert_gamut_maps_to_itself(0xff00_9200);
}

#[test]
fn gamut_map_arbitrary_hcl() {
	let color = get_int(309.0, 40.0, 70.0);
	let cam = Cam::from_int(color);

	assert_near(308.759, cam.hue);
	assert_near(40.148, cam.chroma);
	assert_near(70.029, lstar_from_int(color));
}

/// material-color-utilities' round trip of 512 colors in `typescript/hct/hct_round_trip_test.ts`,
/// each channel 0 to 255 in steps of 37, and of the colors near red, green and blue in
/// `cpp/cam/hct_solver_test.cc`.
#[test]
fn material_color_utilities_colors_map_to_themselves() {
	let channels = || (0..8).map(|step| (step * 37).min(255));
	for red in channels() {
		for green in channels() {
			for blue in channels() {
				assert_gamut_maps_to_itself(0xff00_0000 | red << 16 | green << 8 | blue);
			}
		}
	}
	for color in [0xfffe_0315, 0xff15_fe03, 0xff03_15fe] {
		assert_gamut_maps_to_itself(color);
	}
}

/// Whether a channel of `argb` is 0 or 255.
fn is_on_boundary(argb: u32) -> bool {
	argb.to_be_bytes()[1..]
		.iter()
		.any(|&channel| channel == 0 || channel == 255)
}

/// material-color-utilities' `CamSolver` test in `typescript/hct/hct_test.ts`: a hue, a chroma and
/// a tone give a color of that tone and hue, and of that chroma or as much of it as sRGB has.
#[test]
fn a_hue_chroma_and_tone_give_the_nearest_color_srgb_has() {
	for hue in (15_u16..360).step_by(30) {
		for chroma in (0_u16..=100).step_by(10) {
			for tone in (20_u16..=80).step_by(10) {
				let (hue, chroma, tone) = (f32::from(hue), f32::from(chroma), f32::from(tone));
				let color = get_int(hue, chroma, tone);
				let cam = Cam::from_int(color);
				let request = format!("hue {hue}, chroma {chroma} and tone {tone}");
				if chroma > 0. {
					assert!(
						(cam.hue - hue).abs() <= 4.,
						"{request} give hue {}",
						cam.hue
					);
				}
				assert!(
					(0. ..=chroma + 2.5).contains(&cam.chroma),
					"{request} give chroma {}",
					cam.chroma
				);
				if cam.chroma < chroma - 2.5 {
					assert!(
						is_on_boundary(color),
						"{request} give {color:08x}, short of the chroma and off sRGB's edge"
					);
				}
				let lstar = lstar_from_int(color);
				assert!((lstar - tone).abs() <= 0.5, "{request} give tone {lstar}");
			}
		}
	}
}

/// material-color-utilities' `blue tone 90` in `typescript/hct/hct_test.ts`, to its two decimals:
/// sRGB has blue's hue at tone 90 only with far less chroma.
#[test]
fn blue_s_hue_and_chroma_at_tone_90() {
	let color = get_int(282.788, 87.230, 90.0);
	let cam = Cam::from_int(color);
	for (expected, actual) in [
		(282.239, cam.hue),
		(19.144, cam.chroma),
		(90.035, lstar_from_int(color)),
	] {
		assert!(
			(actual - expected).abs() < 0.005,
			"{actual} is not {expected}"
		);
	}
}

/// The colors that material-color-utilities' `java/hct/HctSolver.java`, run at the same commit,
/// gives for hues, chromas and tones that take each part of the solver:
/// - dark and light tones that sRGB has only with less chroma, whose colors the solver finds on the
///   edge of sRGB, among them where green is full;
/// - grayish dark tones, where it stops iterating once it is close enough.
#[test]
fn colors_at_the_edges_of_srgb_are_material_color_utilities_ones() {
	let expected: [(f64, f64, f64, u32); 9] = [
		(30.0, 120.0, 4.0, 0xff26_0200),
		(210.0, 120.0, 1.0, 0xff00_0506),
		(150.0, 120.0, 90.0, 0xff68_ff89),
		(150.0, 45.0, 99.0, 0xfff6_fff1),
		(180.0, 45.0, 99.0, 0xfff3_fffa),
		(30.0, 5.0, 99.0, 0xffff_fbff),
		(90.0, 120.0, 99.0, 0xffff_fbff),
		(330.0, 5.0, 4.0, 0xff11_0d11),
		(150.0, 5.0, 7.0, 0xff13_1713),
	];
	let hex = |(hue, chroma, tone, argb): (f64, f64, f64, u32)| {
		(hue, chroma, tone, format!("{argb:08x}"))
	};
	let actual = expected
		.map(|(hue, chroma, tone, _)| hex((hue, chroma, tone, solve_to_int(hue, chroma, tone))));
	assert_eq!(actual, expected.map(hex));
}

/// A hue a whole number of turns off the hues 0 to 360 is the hue it comes to within them, as
/// material-color-utilities' `AngleSanitation` test in `cpp/utils/utils_test.cc` has it, at every
/// tone and at a chroma that sRGB has at none of them.
#[test]
fn a_hue_past_a_turn_gives_the_color_of_the_hue_it_comes_to() {
	for (hue, within) in [
		(360.0, 0.0),
		(-30.0, 330.0),
		(-750.0, 330.0),
		(-54321.0, 39.0),
		(360.125, 0.125),
		(-11111.11, 48.89),
	] {
		for tone in (5_u16..=95).step_by(5) {
			let tone = f64::from(tone);
			assert_eq!(
				format!("{:08x}", solve_to_int(hue, 150.0, tone)),
				format!("{:08x}", solve_to_int(within, 150.0, tone)),
				"hue {hue} at tone {tone}"
			);
		}
	}
}

#[test]
fn viewing_conditions_default() {
	let vc = Frame::default();

	assert_near(0.184, vc.n);
	assert_near(29.981, vc.aw);
	assert_near(1.016, vc.nbb);
	assert_near(1.021, vc.rgb_d[0]);
	assert_near(0.986, vc.rgb_d[1]);
	assert_near(0.933, vc.rgb_d[2]);
}

#[test]
fn hct_reflexivity() {
	let light = ColorScheme::light();
	let baseline: [Rgba; 19] = [
		light.surface,
		light.surface_container,
		light.on_surface,
		light.primary,
		light.on_primary,
		light.secondary,
		light.on_secondary,
		light.tertiary,
		light.on_tertiary,
		light.primary_container,
		light.on_primary_container,
		light.secondary_container,
		light.on_secondary_container,
		light.tertiary_container,
		light.on_tertiary_container,
		light.error,
		light.on_error,
		light.error_container,
		light.on_error_container,
	];
	for color in baseline {
		assert_gamut_maps_to_itself(argb(color));
	}
}
