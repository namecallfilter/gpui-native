use std::fmt::{self, Debug, Formatter};
use std::mem::{self, Discriminant};

use crate::batch::ValueId;
use crate::decode_error::{DecodeError, DecodeErrorKind};
use crate::prop::{Prop, PropId};
use crate::reader::Reader;
use crate::value::{DefiniteLength, Value};

/// A prop that follows a driven value, as a [`Bind`](crate::PropChange::Bind) entry gives it. A
/// prop that is bound has no other value until it is set or reset.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Binding<'text> {
	pub value: ValueId,
	pub mapping: Mapping<'text>,
}

/// What a bound prop is at each number of its value.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Mapping<'text> {
	/// The value of the stops' prop, linear between the stops and clamped outside them.
	Stops(Stops<'text>),
	/// `Hidden`, which is true while the value is at this number and false otherwise.
	HiddenAt(f32),
}

/// A [`Mapping`] as an engine keeps it, which is as it sends it.
#[derive(Debug, Clone, PartialEq)]
pub enum MappingBuf {
	Stops(StopsBuf),
	HiddenAt(f32),
}

/// The stops of a binding: numbers of the value, each above the one before, and the value the
/// prop has at each. There is at least one, and a length's are all in one unit, apart from those
/// that are 0, which is the same in either.
#[derive(Clone, Copy, PartialEq)]
pub struct Stops<'text> {
	prop: PropId,
	count: u32,
	/// Each stop as it is on the wire, one after another.
	encoded: &'text [u8],
}

/// [`Stops`] as an engine keeps them, which is as it sends them.
#[derive(Clone, PartialEq)]
pub struct StopsBuf {
	prop: PropId,
	count: u32,
	/// The number of the last stop.
	last: f32,
	/// The unit of the stops' lengths, once one of them is not 0.
	unit: Option<Discriminant<DefiniteLength>>,
	encoded: Vec<u8>,
}

impl Binding<'_> {
	/// The prop that is bound.
	#[must_use]
	pub fn prop(&self) -> PropId {
		match self.mapping {
			Mapping::Stops(stops) => stops.prop,
			Mapping::HiddenAt(_) => PropId::Hidden,
		}
	}

	pub(crate) fn write(&self, out: &mut Vec<u8>) {
		self.value.0.write(out);
		match self.mapping {
			Mapping::Stops(stops) => {
				stops.count.write(out);
				out.extend_from_slice(stops.encoded);
			}
			Mapping::HiddenAt(at) => at.write(out),
		}
	}
}

impl<'text> Binding<'text> {
	/// Reads the binding of `prop`, or returns `None` if no value can drive that prop.
	pub(crate) fn read(
		prop: PropId, reader: &mut Reader<'text>,
	) -> Result<Option<Self>, DecodeError> {
		if prop != PropId::Hidden && !takes_stops(prop) {
			return Ok(None);
		}
		let value = ValueId(reader.u32()?);
		let mapping = if prop == PropId::Hidden {
			let offset = reader.position();
			let at = reader.f32()?;
			if !at.is_finite() {
				return Err(malformed(offset, "HiddenAt"));
			}
			Mapping::HiddenAt(at)
		} else {
			Mapping::Stops(Stops::read(prop, reader)?)
		};
		Ok(Some(Self { value, mapping }))
	}
}

impl MappingBuf {
	/// The mapping as a binding takes it.
	#[must_use]
	pub fn as_mapping(&self) -> Mapping<'_> {
		match self {
			Self::Stops(stops) => Mapping::Stops(stops.as_stops()),
			Self::HiddenAt(at) => Mapping::HiddenAt(*at),
		}
	}
}

impl<'text> Stops<'text> {
	/// The prop that the stops give values of.
	#[must_use]
	pub fn prop(&self) -> PropId {
		self.prop
	}

	/// Each stop's number and the value of the prop there, in order.
	#[expect(
		clippy::missing_panics_doc,
		reason = "stops are checked when they are read or written, so reading them again cannot fail"
	)]
	pub fn iter(&self) -> impl ExactSizeIterator<Item = (f32, Prop<'text>)> {
		let mut reader = Reader::new(self.encoded);
		let prop = self.prop;
		(0..self.count).map(move |_| {
			let input = reader
				.f32()
				.expect("each stop was checked when it was read or written");
			let output = Prop::read_value(prop, &mut reader)
				.expect("each stop was checked when it was read or written");
			(input, output)
		})
	}

	fn read(prop: PropId, reader: &mut Reader<'text>) -> Result<Self, DecodeError> {
		let offset = reader.position();
		let count = reader.u32()?;
		let start = reader.position();
		let mut last = f32::NEG_INFINITY;
		let mut unit = None;
		for _ in 0..count {
			let input = reader.f32()?;
			let output = Prop::read_value(prop, reader)?;
			if !(input.is_finite() && input > last && is_in(&mut unit, output)) {
				return Err(malformed(offset, "Stops"));
			}
			last = input;
		}
		if count == 0 {
			return Err(malformed(offset, "Stops"));
		}
		Ok(Self {
			prop,
			count,
			encoded: reader.since(start),
		})
	}
}

impl Debug for Stops<'_> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_list().entries(self.iter()).finish()
	}
}

impl StopsBuf {
	/// Stops that start with `output` at the number `input`.
	///
	/// # Panics
	///
	/// Panics if no value can drive the prop of `output` through stops, or `input` is not a finite
	/// number.
	#[must_use]
	pub fn new(input: f32, output: Prop<'_>) -> Self {
		let prop = output.id();
		assert!(takes_stops(prop), "no value drives {prop:?} through stops");
		let mut stops = Self {
			prop,
			count: 0,
			last: f32::NEG_INFINITY,
			unit: None,
			encoded: Vec::new(),
		};
		stops.push(input, output);
		stops
	}

	/// Adds `output` at the number `input`, after the stops there are.
	///
	/// # Panics
	///
	/// Panics if `output` is of another prop than the first stop's, or is a length other than 0 in
	/// another unit than the others, or if `input` is not a finite number above the last stop's.
	pub fn push(&mut self, input: f32, output: Prop<'_>) {
		assert_eq!(output.id(), self.prop, "every stop is of one prop");
		assert!(
			is_in(&mut self.unit, output),
			"every stop of {:?} is in one unit",
			self.prop
		);
		assert!(
			input.is_finite() && input > self.last,
			"each stop's number is finite and above the one before"
		);
		input.write(&mut self.encoded);
		output.write_value(&mut self.encoded);
		self.last = input;
		self.count += 1;
	}

	/// The stops as a binding takes them.
	#[must_use]
	pub fn as_stops(&self) -> Stops<'_> {
		Stops {
			prop: self.prop,
			count: self.count,
			encoded: &self.encoded,
		}
	}
}

impl Debug for StopsBuf {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		Debug::fmt(&self.as_stops(), f)
	}
}

/// Whether a value can drive `prop` through stops: what a transition can animate.
fn takes_stops(prop: PropId) -> bool {
	matches!(
		prop,
		PropId::Opacity
			| PropId::TranslateX
			| PropId::TranslateY
			| PropId::ScaleX
			| PropId::ScaleY
			| PropId::Rotation
			| PropId::Background
			| PropId::BorderColor
			| PropId::TopLeftRadius
			| PropId::TopRightRadius
			| PropId::BottomRightRadius
			| PropId::BottomLeftRadius
	)
}

/// Whether `prop`'s value is in `unit`, which a length other than 0 sets if no stop has yet.
fn is_in(unit: &mut Option<Discriminant<DefiniteLength>>, prop: Prop<'_>) -> bool {
	let (Prop::TranslateX(length) | Prop::TranslateY(length)) = prop else {
		return true;
	};
	if let DefiniteLength::Dp(0.0) | DefiniteLength::Fraction(0.0) = length {
		return true;
	}
	let of_length = mem::discriminant(&length);
	*unit.get_or_insert(of_length) == of_length
}

fn malformed(offset: usize, type_name: &'static str) -> DecodeError {
	DecodeError {
		offset,
		kind: DecodeErrorKind::Malformed { type_name },
	}
}
