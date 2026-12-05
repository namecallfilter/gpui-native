use crate::batch::ValueId;
use crate::decode_error::DecodeError;
use crate::reader::Reader;
use crate::records::{Records, RecordsBuf, records};
use crate::value::Value;

/// The driven values that a node's scrolls move, in the order the engine gave them.
pub type ScrollValues<'text> = Records<'text, ValueId>;

/// The driven values that a node's scrolls move, as an engine keeps them, which is as it sends
/// them.
pub type ScrollValuesBuf = RecordsBuf<ValueId>;

records!(ValueId);

impl Value<'_> for ValueId {
	fn write(&self, out: &mut Vec<u8>) {
		self.0.write(out);
	}

	fn read(reader: &mut Reader<'_>) -> Result<Self, DecodeError> {
		Ok(Self(reader.u32()?))
	}
}
