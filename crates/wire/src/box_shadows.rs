use std::fmt::{self, Debug, Formatter};

use crate::decode_error::DecodeError;
use crate::reader::Reader;
use crate::value::{Rgba, Value, wire_struct};

wire_struct! {
	/// A shadow that a node's box casts, as GPUI's `BoxShadow` is: the box moved by the offset and
	/// grown by the spread on each side, with the node's corners, blurred, in the color.
	BoxShadow {
		color: Rgba,
		/// How far right of the box the shadow is, in dp.
		offset_x: f32,
		/// How far below the box the shadow is, in dp.
		offset_y: f32,
		/// The standard deviation of the Gaussian blur, in dp. A shadow reaches about three times
		/// as far as this past its box.
		blur: f32,
		/// How far the shadow's box is past the node's box on each side, in dp, which is a negative
		/// length for a shadow's box that is inside the node's.
		spread: f32,
	}
}

/// The shadows of a node's box, the one drawn first first.
#[derive(Clone, Copy, PartialEq)]
pub struct BoxShadows<'text> {
	count: u32,
	/// Each shadow as it is on the wire, one after another.
	encoded: &'text [u8],
}

impl BoxShadows<'_> {
	/// No shadows.
	pub const NONE: Self = Self {
		count: 0,
		encoded: &[],
	};

	/// The shadows, the one drawn first first.
	#[expect(
		clippy::missing_panics_doc,
		reason = "shadows are checked when they are read or written, so reading them again cannot fail"
	)]
	pub fn iter(&self) -> impl ExactSizeIterator<Item = BoxShadow> {
		let mut reader = Reader::new(self.encoded);
		(0..self.count).map(move |_| {
			BoxShadow::read(&mut reader)
				.expect("each shadow was checked when it was read or written")
		})
	}
}

impl Debug for BoxShadows<'_> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_list().entries(self.iter()).finish()
	}
}

impl<'text> Value<'text> for BoxShadows<'text> {
	fn write(&self, out: &mut Vec<u8>) {
		self.count.write(out);
		out.extend_from_slice(self.encoded);
	}

	fn read(reader: &mut Reader<'text>) -> Result<Self, DecodeError> {
		let count = reader.u32()?;
		let start = reader.position();
		for _ in 0..count {
			BoxShadow::read(reader)?;
		}
		Ok(Self {
			count,
			encoded: reader.since(start),
		})
	}
}

/// The shadows of a node's box as an engine keeps them, which is as it sends them.
#[derive(Clone, Default, PartialEq)]
pub struct BoxShadowsBuf {
	count: u32,
	encoded: Vec<u8>,
}

impl BoxShadowsBuf {
	/// Adds a shadow, which is drawn after the ones the box has.
	pub fn push(&mut self, shadow: &BoxShadow) {
		shadow.write(&mut self.encoded);
		self.count += 1;
	}

	/// The shadows as a prop takes them.
	#[must_use]
	pub fn as_shadows(&self) -> BoxShadows<'_> {
		BoxShadows {
			count: self.count,
			encoded: &self.encoded,
		}
	}
}

impl Debug for BoxShadowsBuf {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		Debug::fmt(&self.as_shadows(), f)
	}
}
