use gpui_native_wire::{AttachmentId, BatchSeq, ClickSource, NodeId};

/// What a host tells the engine. Each event starts a turn on the app thread.
///
/// Every event names the attachment it comes from, and one from an attachment that is no longer
/// the current one is dropped.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
#[non_exhaustive]
pub enum HostEvent {
	/// A host with no views yet is ready to show the app. It replaces any host attached before,
	/// and its first batch builds the whole tree.
	Attached { attachment: AttachmentId },
	/// The host is gone. Nothing is rendered until another attaches.
	Detached { attachment: AttachmentId },
	/// The host applied batch `seq`, so the next one can be sent.
	Applied {
		attachment: AttachmentId,
		seq: BatchSeq,
	},
	/// `source` clicked the view of `node` when `seq` was the last batch the host had applied, or
	/// 0 if it had applied none. Only a node whose `Clickable` prop is set is clicked.
	Click {
		attachment: AttachmentId,
		seq: BatchSeq,
		node: NodeId,
		source: ClickSource,
	},
}
