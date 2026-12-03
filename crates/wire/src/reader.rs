use std::error::Error;
use std::fmt::{self, Display, Formatter};

/// Why a batch could not be decoded.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct DecodeError {
	/// Byte offset into the batch of the value that could not be read.
	pub offset: usize,
	pub kind: DecodeErrorKind,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum DecodeErrorKind {
	/// The batch ends in the middle of a value.
	Truncated,
	/// The batch was written by a different version of the format.
	UnsupportedVersion {
		found: u32,
	},
	/// A code that no variant of `type_name` uses.
	UnknownCode {
		type_name: &'static str,
		code: u16,
	},
	InvalidUtf8,
}

impl Display for DecodeError {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		let offset = self.offset;
		match self.kind {
			DecodeErrorKind::Truncated => write!(f, "batch ends inside the value at byte {offset}"),
			DecodeErrorKind::UnsupportedVersion { found } => {
				write!(
					f,
					"batch has wire version {found}, which this library cannot read"
				)
			}
			DecodeErrorKind::UnknownCode { type_name, code } => {
				write!(f, "unknown {type_name} code {code} at byte {offset}")
			}
			DecodeErrorKind::InvalidUtf8 => write!(f, "string at byte {offset} is not UTF-8"),
		}
	}
}

impl Error for DecodeError {}

#[derive(Clone)]
pub(crate) struct Reader<'a> {
	bytes: &'a [u8],
	position: usize,
}

impl<'a> Reader<'a> {
	pub(crate) fn new(bytes: &'a [u8]) -> Self {
		Self { bytes, position: 0 }
	}

	pub(crate) fn position(&self) -> usize {
		self.position
	}

	pub(crate) fn is_at_end(&self) -> bool {
		self.position == self.bytes.len()
	}

	/// The bytes from `start` up to the current position.
	pub(crate) fn since(&self, start: usize) -> &'a [u8] {
		&self.bytes[start..self.position]
	}

	pub(crate) fn rest(&self) -> &'a [u8] {
		&self.bytes[self.position..]
	}

	pub(crate) fn take(&mut self, len: usize) -> Result<&'a [u8], DecodeError> {
		let taken = self.rest().get(..len).ok_or(DecodeError {
			offset: self.position,
			kind: DecodeErrorKind::Truncated,
		})?;
		self.position += len;
		Ok(taken)
	}

	pub(crate) fn u8(&mut self) -> Result<u8, DecodeError> {
		self.array().map(u8::from_le_bytes)
	}

	pub(crate) fn u16(&mut self) -> Result<u16, DecodeError> {
		self.array().map(u16::from_le_bytes)
	}

	pub(crate) fn u32(&mut self) -> Result<u32, DecodeError> {
		self.array().map(u32::from_le_bytes)
	}

	pub(crate) fn f32(&mut self) -> Result<f32, DecodeError> {
		self.array().map(f32::from_le_bytes)
	}

	pub(crate) fn str(&mut self) -> Result<&'a str, DecodeError> {
		let offset = self.position;
		let len = self.u32()?;
		// A length that does not fit in `usize` is longer than any batch.
		let bytes = self.take(usize::try_from(len).unwrap_or(usize::MAX))?;
		str::from_utf8(bytes).map_err(|_| DecodeError {
			offset,
			kind: DecodeErrorKind::InvalidUtf8,
		})
	}

	fn array<const N: usize>(&mut self) -> Result<[u8; N], DecodeError> {
		let bytes = self.take(N)?;
		Ok(bytes.try_into().expect("`take(N)` returns N bytes"))
	}
}
