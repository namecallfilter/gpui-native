use crate::batch::{Header, NodeId, NodeKind, OpCode, WIRE_VERSION};
use crate::prop::{self, PropChange};
use crate::value::Value;

/// Encodes a batch, one op per call, in the order the host must apply them.
#[derive(Debug, Clone)]
pub struct BatchWriter {
	bytes: Vec<u8>,
	header_len: usize,
}

impl BatchWriter {
	/// Starts a batch in `bytes`, which is cleared first so that one buffer can be reused.
	#[must_use]
	pub fn new(mut bytes: Vec<u8>, header: Header) -> Self {
		bytes.clear();
		for field in [WIRE_VERSION, header.attachment.0, header.seq.0] {
			bytes.extend_from_slice(&field.to_le_bytes());
		}
		Self {
			header_len: bytes.len(),
			bytes,
		}
	}

	/// Whether no op has been written, so the batch would change nothing on the host.
	#[must_use]
	pub fn is_empty(&self) -> bool {
		self.bytes.len() == self.header_len
	}

	pub fn create(&mut self, node: NodeId, kind: NodeKind) {
		self.op(OpCode::Create, node);
		kind.write(&mut self.bytes);
	}

	pub fn delete(&mut self, node: NodeId) {
		self.op(OpCode::Delete, node);
	}

	/// # Panics
	///
	/// Panics if a string value is 4 GiB or longer.
	pub fn set_props<'text>(
		&mut self, node: NodeId, changes: impl IntoIterator<Item = PropChange<'text>>,
	) {
		self.op(OpCode::SetProps, node);
		for change in changes {
			change.write(&mut self.bytes);
		}
		prop::write_end(&mut self.bytes);
	}

	/// # Panics
	///
	/// Panics if there are more than `u32::MAX` children.
	pub fn set_children(&mut self, node: NodeId, children: &[NodeId]) {
		self.op(OpCode::SetChildren, node);
		let count = u32::try_from(children.len()).expect("a node has fewer than 2^32 children");
		self.bytes.extend_from_slice(&count.to_le_bytes());
		for child in children {
			self.bytes.extend_from_slice(&child.0.to_le_bytes());
		}
	}

	pub fn set_root(&mut self, node: NodeId) {
		self.op(OpCode::SetRoot, node);
	}

	pub fn focus(&mut self, node: NodeId) {
		self.op(OpCode::Focus, node);
	}

	pub fn scroll_to(&mut self, node: NodeId, x: f32, y: f32) {
		self.op(OpCode::ScrollTo, node);
		x.write(&mut self.bytes);
		y.write(&mut self.bytes);
	}

	#[must_use]
	pub fn finish(self) -> Vec<u8> {
		self.bytes
	}

	fn op(&mut self, code: OpCode, node: NodeId) {
		code.write(&mut self.bytes);
		self.bytes.extend_from_slice(&node.0.to_le_bytes());
	}
}
