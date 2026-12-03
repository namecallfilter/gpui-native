use gpui_native_wire::{AttachmentId, BatchSeq, Header};

const FIRST: BatchSeq = BatchSeq(1);

/// The host that is attached, and how far it is through the batches it was sent.
#[derive(Debug)]
pub(crate) struct Attachment {
	id: AttachmentId,
	next_seq: BatchSeq,
	/// The batch the host has been sent and has not yet reported applied.
	outstanding: Option<BatchSeq>,
}

/// What a host has of the tree when a batch reaches it.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum Base {
	/// No nodes: the host has just attached.
	Nothing,
	/// The tree as the batch before left it.
	LastBatch,
}

impl Attachment {
	pub(crate) fn new(id: AttachmentId) -> Self {
		Self {
			id,
			next_seq: FIRST,
			outstanding: None,
		}
	}

	pub(crate) fn id(&self) -> AttachmentId {
		self.id
	}

	/// The header of the next batch and what it builds on, or `None` while the host has not
	/// applied the last one.
	pub(crate) fn next_batch(&self) -> Option<(Header, Base)> {
		if self.outstanding.is_some() {
			return None;
		}
		let header = Header {
			attachment: self.id,
			seq: self.next_seq,
		};
		let base = if self.next_seq == FIRST {
			Base::Nothing
		} else {
			Base::LastBatch
		};
		Some((header, base))
	}

	/// Records that the batch [`next_batch`](Self::next_batch) described was submitted.
	pub(crate) fn sent(&mut self) {
		self.outstanding = Some(self.next_seq);
		let following = self.next_seq.0.checked_add(1);
		self.next_seq = BatchSeq(following.expect("a host is sent fewer than 2^32 batches"));
	}

	/// Records that the host applied batch `seq`.
	///
	/// # Panics
	///
	/// Panics if that is not the batch outstanding, which is a bug in the host.
	pub(crate) fn applied(&mut self, seq: BatchSeq) {
		assert_eq!(
			self.outstanding,
			Some(seq),
			"the host reported a batch applied that is not the one outstanding"
		);
		self.outstanding = None;
	}
}
