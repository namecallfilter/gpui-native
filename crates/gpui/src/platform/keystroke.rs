// Adapted from gpui 0.2.2, `src/platform/keystroke.rs`.

#![expect(
	clippy::default_trait_access,
	clippy::doc_paragraphs_missing_punctuation,
	clippy::must_use_candidate,
	clippy::struct_excessive_bools,
	reason = "vendored from GPUI; kept close to upstream"
)]

use std::ops::{BitAnd, BitAndAssign, BitOr, BitOrAssign, BitXor, BitXorAssign};

use serde::{Deserialize, Serialize};

/// The state of the modifier keys at some point in time
#[derive(Copy, Clone, Debug, Eq, PartialEq, Default, Serialize, Deserialize, Hash)]
pub struct Modifiers {
	/// The control key
	#[serde(default)]
	pub control: bool,

	/// The alt key
	/// Sometimes also known as the 'meta' key
	#[serde(default)]
	pub alt: bool,

	/// The shift key
	#[serde(default)]
	pub shift: bool,

	/// The command key, on macos
	/// the windows key, on windows
	/// the super key, on linux
	#[serde(default)]
	pub platform: bool,

	/// The function key
	#[serde(default)]
	pub function: bool,
}

impl Modifiers {
	/// Returns whether any modifier key is pressed.
	pub fn modified(&self) -> bool {
		self.control || self.alt || self.shift || self.platform || self.function
	}

	/// Whether the semantically 'secondary' modifier key is pressed.
	///
	/// On macOS, this is the command key.
	/// On Linux and Windows, this is the control key.
	pub fn secondary(&self) -> bool {
		self.control
	}

	/// Returns how many modifier keys are pressed.
	pub fn number_of_modifiers(&self) -> u8 {
		u8::from(self.control)
			+ u8::from(self.alt)
			+ u8::from(self.shift)
			+ u8::from(self.platform)
			+ u8::from(self.function)
	}

	/// Returns [`Modifiers`] with no modifiers.
	pub fn none() -> Modifiers {
		Default::default()
	}

	/// Returns [`Modifiers`] with just the command key.
	pub fn command() -> Modifiers {
		Modifiers {
			platform: true,
			..Default::default()
		}
	}

	/// A Returns [`Modifiers`] with just the secondary key pressed.
	pub fn secondary_key() -> Modifiers {
		Modifiers {
			control: true,
			..Default::default()
		}
	}

	/// Returns [`Modifiers`] with just the windows key.
	pub fn windows() -> Modifiers {
		Modifiers {
			platform: true,
			..Default::default()
		}
	}

	/// Returns [`Modifiers`] with just the super key.
	pub fn super_key() -> Modifiers {
		Modifiers {
			platform: true,
			..Default::default()
		}
	}

	/// Returns [`Modifiers`] with just control.
	pub fn control() -> Modifiers {
		Modifiers {
			control: true,
			..Default::default()
		}
	}

	/// Returns [`Modifiers`] with just alt.
	pub fn alt() -> Modifiers {
		Modifiers {
			alt: true,
			..Default::default()
		}
	}

	/// Returns [`Modifiers`] with just shift.
	pub fn shift() -> Modifiers {
		Modifiers {
			shift: true,
			..Default::default()
		}
	}

	/// Returns [`Modifiers`] with command + shift.
	pub fn command_shift() -> Modifiers {
		Modifiers {
			shift: true,
			platform: true,
			..Default::default()
		}
	}

	/// Returns [`Modifiers`] with command + shift.
	pub fn control_shift() -> Modifiers {
		Modifiers {
			shift: true,
			control: true,
			..Default::default()
		}
	}

	/// Checks if this [`Modifiers`] is a subset of another [`Modifiers`].
	pub fn is_subset_of(&self, other: &Modifiers) -> bool {
		(*other & *self) == *self
	}
}

impl BitOr for Modifiers {
	type Output = Self;

	fn bitor(mut self, other: Self) -> Self::Output {
		self |= other;
		self
	}
}

impl BitOrAssign for Modifiers {
	fn bitor_assign(&mut self, other: Self) {
		self.control |= other.control;
		self.alt |= other.alt;
		self.shift |= other.shift;
		self.platform |= other.platform;
		self.function |= other.function;
	}
}

impl BitXor for Modifiers {
	type Output = Self;

	fn bitxor(mut self, rhs: Self) -> Self::Output {
		self ^= rhs;
		self
	}
}

impl BitXorAssign for Modifiers {
	fn bitxor_assign(&mut self, other: Self) {
		self.control ^= other.control;
		self.alt ^= other.alt;
		self.shift ^= other.shift;
		self.platform ^= other.platform;
		self.function ^= other.function;
	}
}

impl BitAnd for Modifiers {
	type Output = Self;

	fn bitand(mut self, rhs: Self) -> Self::Output {
		self &= rhs;
		self
	}
}

impl BitAndAssign for Modifiers {
	fn bitand_assign(&mut self, other: Self) {
		self.control &= other.control;
		self.alt &= other.alt;
		self.shift &= other.shift;
		self.platform &= other.platform;
		self.function &= other.function;
	}
}
