use std::fmt::{self, Debug, Formatter};

use crate::prop::Props;
use crate::reader::{DecodeError, DecodeErrorKind, Reader};
use crate::value::{Value, wire_enum};

/// Version of the batch format. A host and a library built with different versions cannot talk.
pub const WIRE_VERSION: u32 = 1;

/// Names one node of the tree. The host keeps its nodes in an array indexed by this.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub struct NodeId(pub u32);

/// Names one attachment of a host to the engine. It changes each time the host is recreated, so
/// messages from a host that is gone can be told apart from the current one's.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct AttachmentId(pub u32);

/// The position of a batch in the sequence sent to one attachment.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub struct BatchSeq(pub u32);

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct Header {
	pub attachment: AttachmentId,
	pub seq: BatchSeq,
}

wire_enum! {
	pub enum NodeKind {
		Container = 0,
		Text = 1,
	}
}

wire_enum! {
	pub(crate) enum OpCode {
		Create = 1,
		Delete = 2,
		SetProps = 3,
		SetChildren = 4,
		SetRoot = 5,
		Focus = 6,
	}
}

/// One instruction to the host.
#[derive(Debug, Clone, PartialEq)]
pub enum Op<'a> {
	Create {
		node: NodeId,
		kind: NodeKind,
	},
	Delete {
		node: NodeId,
	},
	SetProps {
		node: NodeId,
		props: Props<'a>,
	},
	/// Replaces the node's whole child list.
	SetChildren {
		node: NodeId,
		children: Children<'a>,
	},
	/// Makes the node the root of the window.
	SetRoot {
		node: NodeId,
	},
	/// Moves input focus to the node. A command: it runs once and is not part of the tree's state.
	Focus {
		node: NodeId,
	},
}

impl<'a> Op<'a> {
	fn read(reader: &mut Reader<'a>) -> Result<Self, DecodeError> {
		let code = OpCode::read(reader)?;
		let node = NodeId(reader.u32()?);
		Ok(match code {
			OpCode::Create => Self::Create {
				node,
				kind: NodeKind::read(reader)?,
			},
			OpCode::Delete => Self::Delete { node },
			OpCode::SetProps => Self::SetProps {
				node,
				props: Props::read(reader)?,
			},
			OpCode::SetChildren => Self::SetChildren {
				node,
				children: Children::read(reader)?,
			},
			OpCode::SetRoot => Self::SetRoot { node },
			OpCode::Focus => Self::Focus { node },
		})
	}
}

/// The children given by a [`SetChildren`](Op::SetChildren) op, first child first.
#[derive(Clone, PartialEq)]
pub struct Children<'a> {
	ids: &'a [u8],
}

impl<'a> Children<'a> {
	fn read(reader: &mut Reader<'a>) -> Result<Self, DecodeError> {
		let count = reader.u32()?;
		// A list too long to index is longer than any batch.
		let len = usize::try_from(count)
			.ok()
			.and_then(|count| count.checked_mul(size_of::<u32>()))
			.unwrap_or(usize::MAX);
		reader.take(len).map(|ids| Self { ids })
	}
}

impl Iterator for Children<'_> {
	type Item = NodeId;

	fn next(&mut self) -> Option<Self::Item> {
		let (id, rest) = self.ids.split_first_chunk()?;
		self.ids = rest;
		Some(NodeId(u32::from_le_bytes(*id)))
	}
}

impl Debug for Children<'_> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_list().entries(self.clone()).finish()
	}
}

/// A batch that has been checked from end to end, so reading its ops cannot fail part way.
#[derive(Clone, PartialEq)]
pub struct Batch<'a> {
	header: Header,
	ops: &'a [u8],
}

impl<'a> Batch<'a> {
	/// Checks that `bytes` is a well-formed batch.
	///
	/// # Errors
	///
	/// Fails if the batch has another [`WIRE_VERSION`], ends early, or holds a code or string this
	/// version does not define.
	pub fn parse(bytes: &'a [u8]) -> Result<Self, DecodeError> {
		let mut reader = Reader::new(bytes);
		let version = reader.u32()?;
		if version != WIRE_VERSION {
			return Err(DecodeError {
				offset: 0,
				kind: DecodeErrorKind::UnsupportedVersion { found: version },
			});
		}
		let header = Header {
			attachment: AttachmentId(reader.u32()?),
			seq: BatchSeq(reader.u32()?),
		};
		let ops = reader.rest();
		while !reader.is_at_end() {
			Op::read(&mut reader)?;
		}
		Ok(Self { header, ops })
	}

	#[must_use]
	pub fn header(&self) -> Header {
		self.header
	}

	#[must_use]
	pub fn ops(&self) -> Ops<'a> {
		Ops {
			reader: Reader::new(self.ops),
		}
	}
}

impl Debug for Batch<'_> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("Batch")
			.field("header", &self.header)
			.field("ops", &self.ops())
			.finish()
	}
}

/// The ops of a [`Batch`], in the order they must be applied.
#[derive(Clone)]
pub struct Ops<'a> {
	reader: Reader<'a>,
}

impl<'a> Iterator for Ops<'a> {
	type Item = Op<'a>;

	fn next(&mut self) -> Option<Self::Item> {
		if self.reader.is_at_end() {
			return None;
		}
		Some(Op::read(&mut self.reader).expect("`Batch::parse` checked every op"))
	}
}

impl Debug for Ops<'_> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_list().entries(self.clone()).finish()
	}
}
