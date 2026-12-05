use crate::decode_error::{DecodeError, DecodeErrorKind};
use crate::reader::Reader;
use crate::value::{Value, wire_enum};

wire_enum! {
	/// Which of the [`ValueSource`]s moves a value, as the first byte of its encoding.
	pub enum ValueSourceKind {
		Free = 0,
		Looping = 1,
	}
}

wire_enum! {
	/// How a looping value goes on once it gets to 1.
	pub enum Repeat {
		/// From 0 again.
		Restart = 0,
		/// Back to 0, and then up again.
		Reverse = 1,
	}
}

/// What moves a driven value. It is fixed when the value is created.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum ValueSource {
	/// Only the engine's commands move it.
	Free,
	/// The host runs it from 0 to 1 over `period` milliseconds, which is a finite number above 0,
	/// and on as `repeat` says, for as long as it exists. It starts at 0, whatever number it is
	/// created at.
	Looping { period: f32, repeat: Repeat },
}

impl ValueSource {
	fn kind(self) -> ValueSourceKind {
		match self {
			Self::Free => ValueSourceKind::Free,
			Self::Looping { .. } => ValueSourceKind::Looping,
		}
	}
}

impl Value<'_> for ValueSource {
	fn write(&self, out: &mut Vec<u8>) {
		self.kind().write(out);
		match *self {
			Self::Free => {}
			Self::Looping { period, repeat } => {
				period.write(out);
				repeat.write(out);
			}
		}
	}

	fn read(reader: &mut Reader<'_>) -> Result<Self, DecodeError> {
		match ValueSourceKind::read(reader)? {
			ValueSourceKind::Free => Ok(Self::Free),
			ValueSourceKind::Looping => {
				let offset = reader.position();
				let period = reader.f32()?;
				if !(period.is_finite() && period > 0.) {
					return Err(DecodeError {
						offset,
						kind: DecodeErrorKind::Malformed {
							type_name: "ValueSource",
						},
					});
				}
				Ok(Self::Looping {
					period,
					repeat: Repeat::read(reader)?,
				})
			}
		}
	}
}
