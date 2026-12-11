//! Curated seed colors, and the system palette that Material's tonal spot scheme derives from each.
//!
//! Material's tone is CIELAB's L*, so a palette made of a hue at each tone keeps the contrast that
//! the color roles promise. Its hue and chroma are CIELAB's here, close to the CAM16 ones that
//! Material's own HCT space uses.

use gpui::Rgba;
use gpui::components::ColorScheme;
use gpui::native::{SystemPalette, TonalPalette};

/// A seed color of the theme inspector, which the color roles are derived from.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum Seed {
	/// Material's baseline purple, with the baseline schemes exactly.
	Baseline,
	Blue,
	Teal,
	Green,
	Amber,
	Rose,
}

impl Seed {
	pub(crate) const ALL: [Self; 6] = [
		Self::Baseline,
		Self::Blue,
		Self::Teal,
		Self::Green,
		Self::Amber,
		Self::Rose,
	];

	pub(crate) fn name(self) -> &'static str {
		match self {
			Self::Baseline => "Baseline",
			Self::Blue => "Blue",
			Self::Teal => "Teal",
			Self::Green => "Green",
			Self::Amber => "Amber",
			Self::Rose => "Rose",
		}
	}

	/// The seed's light scheme.
	pub(crate) fn light(self) -> ColorScheme {
		match self.palette() {
			Some(palette) => ColorScheme::dynamic_light(&palette),
			None => ColorScheme::expressive_light(),
		}
	}

	/// The seed's dark scheme.
	pub(crate) fn dark(self) -> ColorScheme {
		match self.palette() {
			Some(palette) => ColorScheme::dynamic_dark(&palette),
			None => ColorScheme::dark(),
		}
	}

	/// The palette of a tonal spot scheme of the seed's hue, as Android's wallpaper colors give
	/// one, or `None` for the baseline, whose schemes Material gives as they are.
	fn palette(self) -> Option<SystemPalette> {
		let hue = match self {
			Self::Baseline => return None,
			Self::Blue => 285.,
			Self::Teal => 205.,
			Self::Green => 140.,
			Self::Amber => 75.,
			Self::Rose => 15.,
		};
		Some(SystemPalette {
			accent1: tonal(hue, 40.),
			accent2: tonal(hue, 16.),
			accent3: tonal(hue + 60., 24.),
			neutral1: tonal(hue, 4.),
			neutral2: tonal(hue, 8.),
			error: None,
		})
	}
}

/// The tone of each of [`TonalPalette::SHADES`]: Android's shade 10 is tone 99, shade 50 tone 95,
/// and every other shade a thousand less ten times its tone.
const TONES: [f32; 13] = [
	100., 99., 95., 90., 80., 70., 60., 50., 40., 30., 20., 10., 0.,
];

/// A palette of `hue` at each of [`TONES`], as close to `chroma` as sRGB has the color.
fn tonal(hue: f32, chroma: f32) -> TonalPalette {
	TonalPalette {
		shades: TONES.map(|tone| lch(tone, chroma, hue)),
	}
}

/// The sRGB color of CIELAB `lightness`, `hue` in degrees, and the most chroma up to `chroma` that
/// sRGB has at them.
fn lch(lightness: f32, chroma: f32, hue: f32) -> Rgba {
	let at = |chroma: f32| {
		let (sin, cos) = hue.to_radians().sin_cos();
		linear_srgb(lightness, chroma * cos, chroma * sin)
	};
	let in_gamut = |rgb: [f32; 3]| {
		rgb.iter()
			.all(|channel| (-1e-4..=1. + 1e-4).contains(channel))
	};
	let mut rgb = at(chroma);
	if !in_gamut(rgb) {
		let (mut low, mut high) = (0., chroma);
		for _ in 0..24 {
			let middle = f32::midpoint(low, high);
			if in_gamut(at(middle)) {
				low = middle;
			} else {
				high = middle;
			}
		}
		rgb = at(low);
	}
	let [red, green, blue] = rgb.map(gamma);
	Rgba {
		r: red,
		g: green,
		b: blue,
		a: 1.,
	}
}

/// The linear sRGB channels of CIELAB `lightness`, `a_star` and `b_star`, under D65.
fn linear_srgb(lightness: f32, a_star: f32, b_star: f32) -> [f32; 3] {
	let inverse = |t: f32| {
		const DELTA: f32 = 6. / 29.;
		if t > DELTA {
			t.powi(3)
		} else {
			3. * DELTA * DELTA * (t - 4. / 29.)
		}
	};
	let fy = (lightness + 16.) / 116.;
	let x = 0.950_47 * inverse(fy + a_star / 500.);
	let y = inverse(fy);
	let z = 1.088_83 * inverse(fy - b_star / 200.);
	[
		3.240_454_2 * x - 1.537_138_5 * y - 0.498_531_4 * z,
		-0.969_266 * x + 1.876_010_8 * y + 0.041_556 * z,
		0.055_643_4 * x - 0.204_025_9 * y + 1.057_225_2 * z,
	]
}

/// The sRGB transfer function of a linear channel, clamped to the gamut.
fn gamma(linear: f32) -> f32 {
	let linear = linear.clamp(0., 1.);
	if linear <= 0.003_130_8 {
		12.92 * linear
	} else {
		1.055 * linear.powf(1. / 2.4) - 0.055
	}
}

#[cfg(test)]
mod tests {
	use super::*;

	/// The CIELAB L* of `color`.
	fn lightness(color: Rgba) -> f32 {
		let linear = |channel: f32| {
			if channel <= 0.040_45 {
				channel / 12.92
			} else {
				((channel + 0.055) / 1.055).powf(2.4)
			}
		};
		let y = 0.212_672_9 * linear(color.r)
			+ 0.715_152_2 * linear(color.g)
			+ 0.072_175 * linear(color.b);
		if y > 0.008_856 {
			116. * y.cbrt() - 16.
		} else {
			903.3 * y
		}
	}

	#[test]
	fn each_shade_of_a_seed_s_palettes_is_at_its_tone() {
		for seed in Seed::ALL {
			let Some(palette) = seed.palette() else {
				continue;
			};
			for tonal in [
				palette.accent1,
				palette.accent2,
				palette.accent3,
				palette.neutral1,
				palette.neutral2,
			] {
				for (shade, tone) in tonal.shades.into_iter().zip(TONES) {
					let off = (lightness(shade) - tone).abs();
					assert!(
						off < 0.5,
						"{seed:?} has L* {} at tone {tone}",
						lightness(shade)
					);
				}
			}
		}
	}
}
