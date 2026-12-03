use std::fmt::{self, Debug, Formatter};

use crate::decode_error::{DecodeError, DecodeErrorKind};
use crate::reader::Reader;
use crate::value::{Display, FlexDirection, Length, Rgba, Value};

/// Declares every prop once: its name, its id on the wire and the type of its value.
macro_rules! props {
	($($(#[$meta:meta])* $name:ident = $code:literal => $value:ty,)+) => {
		/// Identifies a prop on the wire.
		#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
		#[repr(u16)]
		pub enum PropId {
			$($(#[$meta])* $name = $code,)+
		}

		$(const _: () = assert!($code != END && $code & RESET == 0, "id is reserved");)+

		impl PropId {
			#[cfg(test)]
			pub(crate) const VARIANTS: &[(&str, u16)] = &[$((stringify!($name), $code),)+];

			fn code(self) -> u16 {
				self as u16
			}

			fn from_code(code: u16) -> Option<Self> {
				match code {
					$($code => Some(Self::$name),)+
					_ => None,
				}
			}
		}

		/// A prop together with its value.
		#[derive(Debug, Clone, Copy, PartialEq)]
		pub enum Prop<'text> {
			$($(#[$meta])* $name($value),)+
		}

		impl<'text> Prop<'text> {
			#[must_use]
			pub fn id(&self) -> PropId {
				match self {
					$(Self::$name(_) => PropId::$name,)+
				}
			}

			fn write_value(&self, out: &mut Vec<u8>) {
				match self {
					$(Self::$name(value) => value.write(out),)+
				}
			}

			fn read_value(id: PropId, reader: &mut Reader<'text>) -> Result<Self, DecodeError> {
				match id {
					$(PropId::$name => Value::read(reader).map(Self::$name),)+
				}
			}
		}
	};
}

// Ids are part of the wire format: never reuse or renumber one. Id 0 ends a prop list and ids from
// 0x8000 up are resets, so neither can name a prop.
props! {
	Display = 1 => Display,
	FlexDirection = 2 => FlexDirection,
	FlexGrow = 3 => f32,
	Width = 4 => Length,
	Height = 5 => Length,
	PaddingTop = 6 => Length,
	PaddingRight = 7 => Length,
	PaddingBottom = 8 => Length,
	PaddingLeft = 9 => Length,
	Background = 10 => Rgba,
	/// The content of a text node.
	Text = 11 => &'text str,
	TextColor = 12 => Rgba,
	/// In sp, so the host applies the system font scale.
	TextSize = 13 => f32,
}

pub(crate) const END: u16 = 0;
pub(crate) const RESET: u16 = 0x8000;

/// One entry of a [`SetProps`](crate::Op::SetProps) op.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum PropChange<'text> {
	Set(Prop<'text>),
	/// Returns the prop to its default.
	Reset(PropId),
}

impl<'text> PropChange<'text> {
	pub(crate) fn write(&self, out: &mut Vec<u8>) {
		match self {
			Self::Set(prop) => {
				out.extend_from_slice(&prop.id().code().to_le_bytes());
				prop.write_value(out);
			}
			Self::Reset(id) => out.extend_from_slice(&(id.code() | RESET).to_le_bytes()),
		}
	}

	/// Reads the next entry of a prop list, or `None` at its end.
	fn read(reader: &mut Reader<'text>) -> Result<Option<Self>, DecodeError> {
		let offset = reader.position();
		let code = reader.u16()?;
		if code == END {
			return Ok(None);
		}
		let id = PropId::from_code(code & !RESET).ok_or(DecodeError {
			offset,
			kind: DecodeErrorKind::UnknownCode {
				type_name: "PropId",
				code,
			},
		})?;
		if code & RESET == 0 {
			Prop::read_value(id, reader).map(|prop| Some(Self::Set(prop)))
		} else {
			Ok(Some(Self::Reset(id)))
		}
	}
}

pub(crate) fn write_end(out: &mut Vec<u8>) {
	out.extend_from_slice(&END.to_le_bytes());
}

/// The entries of a [`SetProps`](crate::Op::SetProps) op, in the order they were written.
#[must_use]
#[derive(Clone)]
pub struct Props<'batch> {
	entries: Reader<'batch>,
}

impl<'batch> Props<'batch> {
	/// Takes a whole prop list off `reader`, checking every entry.
	pub(crate) fn read(reader: &mut Reader<'batch>) -> Result<Self, DecodeError> {
		let start = reader.position();
		while PropChange::read(reader)?.is_some() {}
		let (entries, _end) = reader
			.since(start)
			.split_last_chunk::<2>()
			.expect("the loop stopped after reading the two-byte end marker");
		Ok(Self {
			entries: Reader::new(entries),
		})
	}
}

impl<'batch> Iterator for Props<'batch> {
	type Item = PropChange<'batch>;

	fn next(&mut self) -> Option<Self::Item> {
		if self.entries.is_at_end() {
			return None;
		}
		PropChange::read(&mut self.entries).expect("`Props::read` checked every entry")
	}
}

impl PartialEq for Props<'_> {
	fn eq(&self, other: &Self) -> bool {
		self.entries.rest() == other.entries.rest()
	}
}

impl Debug for Props<'_> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_list().entries(self.clone()).finish()
	}
}
