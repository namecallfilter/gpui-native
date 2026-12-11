//! What the app tracks: sleep, steps and spending, each with its categories, its colors and the
//! way its amounts are written.

use gpui::components::{ColorScheme, MaterialShape};
use gpui::material_symbols::{DARK_MODE, FAVORITE, SHOPPING_CART, Symbol};
use gpui::{Hsla, Rgba};
use serde::{Deserialize, Serialize};

/// Something the user tracks.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
pub enum Metric {
	/// Hours slept.
	Sleep,
	/// Steps walked.
	Steps,
	/// Dollars spent.
	Spend,
}

impl Metric {
	pub const ALL: [Self; 3] = [Self::Sleep, Self::Steps, Self::Spend];

	pub fn name(self) -> &'static str {
		match self {
			Self::Sleep => "Sleep",
			Self::Steps => "Steps",
			Self::Spend => "Spend",
		}
	}

	/// What an entry of it records, as the entry form asks for it.
	pub fn prompt(self) -> &'static str {
		match self {
			Self::Sleep => "Hours slept",
			Self::Steps => "Steps walked",
			Self::Spend => "Money spent",
		}
	}

	/// The kinds of entry it has, which an entry names by their index.
	pub fn categories(self) -> &'static [&'static str] {
		match self {
			Self::Sleep => &["Night", "Nap"],
			Self::Steps => &["Walk", "Run", "Hike"],
			Self::Spend => &["Food", "Transit", "Fun", "Home"],
		}
	}

	pub fn symbol(self) -> Symbol {
		match self {
			Self::Sleep => DARK_MODE,
			Self::Steps => FAVORITE,
			Self::Spend => SHOPPING_CART,
		}
	}

	/// The shape of the badge that its symbol is shown in.
	pub fn shape(self) -> MaterialShape {
		match self {
			Self::Sleep => MaterialShape::Cookie9Sided,
			Self::Steps => MaterialShape::Sunny,
			Self::Spend => MaterialShape::Clover4Leaf,
		}
	}

	/// The color that its charts are drawn in.
	pub fn accent(self, scheme: &ColorScheme) -> Hsla {
		self.colors(scheme).0.into()
	}

	/// The color of its containers, and of what is drawn on them.
	pub fn container(self, scheme: &ColorScheme) -> (Hsla, Hsla) {
		let (_, container, on_container) = self.colors(scheme);
		(container.into(), on_container.into())
	}

	fn colors(self, scheme: &ColorScheme) -> (Rgba, Rgba, Rgba) {
		match self {
			Self::Sleep => (
				scheme.primary,
				scheme.primary_container,
				scheme.on_primary_container,
			),
			Self::Steps => (
				scheme.tertiary,
				scheme.tertiary_container,
				scheme.on_tertiary_container,
			),
			Self::Spend => (
				scheme.secondary,
				scheme.secondary_container,
				scheme.on_secondary_container,
			),
		}
	}

	/// The most that one entry of it can be.
	pub fn max(self) -> f32 {
		match self {
			Self::Sleep => 16.,
			Self::Steps => 100_000.,
			Self::Spend => 10_000.,
		}
	}

	/// `amount` as a list shows it: "7.5 h", "8,432" or "$4.75".
	pub fn amount(self, amount: f32) -> String {
		match self {
			Self::Sleep => format!("{amount:.1} h"),
			Self::Steps => grouped(whole(amount)),
			Self::Spend if amount.fract() == 0. => format!("${}", grouped(whole(amount))),
			Self::Spend => format!("${amount:.2}"),
		}
	}

	/// `amount` as a chart's axis shows it: "8h", "12k" or "$80".
	pub fn axis(self, amount: f32) -> String {
		match self {
			Self::Sleep => format!("{}h", whole(amount)),
			Self::Steps if amount >= 1000. => format!("{}k", whole(amount / 1000.)),
			Self::Steps => whole(amount).to_string(),
			Self::Spend => format!("${}", whole(amount)),
		}
	}

	/// What logging `amount` of category `category` recorded, as "7.5 h of sleep".
	pub fn logged(self, amount: f32, category: usize) -> String {
		match self {
			Self::Sleep => format!("{} of sleep", self.amount(amount)),
			Self::Steps => format!("{} steps", self.amount(amount)),
			Self::Spend => format!("{} on {}", self.amount(amount), self.categories()[category]),
		}
	}
}

/// `amount` rounded to the nearest multiple of `step`, as a slider without stops sets it.
pub fn snapped(amount: f32, step: f32) -> f32 {
	(amount / step).round() * step
}

/// `amount`, which is from 0 to a metric's [`max`](Metric::max), rounded to a whole number.
#[expect(
	clippy::cast_possible_truncation,
	clippy::cast_sign_loss,
	reason = "amounts are from 0 to a metric's max, which a u32 holds"
)]
pub fn whole(amount: f32) -> u32 {
	amount.round().max(0.) as u32
}

/// `number` with a comma between each group of three digits, as "12,480".
fn grouped(number: u32) -> String {
	let digits = number.to_string();
	let mut grouped = String::with_capacity(digits.len() + digits.len() / 3);
	for (index, digit) in digits.chars().enumerate() {
		if index > 0 && (digits.len() - index).is_multiple_of(3) {
			grouped.push(',');
		}
		grouped.push(digit);
	}
	grouped
}

#[cfg(test)]
mod tests {
	use super::*;

	#[test]
	fn amounts_are_written_for_their_metric() {
		assert_eq!(Metric::Sleep.amount(7.5), "7.5 h");
		assert_eq!(Metric::Steps.amount(12_480.), "12,480");
		assert_eq!(Metric::Steps.amount(980.), "980");
		assert_eq!(Metric::Spend.amount(1_250.), "$1,250");
		assert_eq!(Metric::Spend.amount(4.75), "$4.75");
		assert_eq!(Metric::Steps.axis(12_000.), "12k");
		assert_eq!(Metric::Spend.logged(12., 0), "$12 on Food");
	}
}
