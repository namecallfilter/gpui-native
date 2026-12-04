use gpui_native_wire::{NodeId, NodeKind};
use thiserror::Error;

/// Why a batch does not describe a well-formed tree.
///
/// The engine never sends such a batch, so this is a bug in the engine and not a condition to
/// recover from.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Error)]
#[non_exhaustive]
pub enum ApplyError {
	#[error("{node:?} is created, but it already exists")]
	Exists { node: NodeId },
	/// Ids index an array on the host, so a new id is a freed one or the next unused one.
	#[error("{node:?} is created with an id past the next unused one")]
	SparseId { node: NodeId },
	#[error("an op names {node:?}, which does not exist")]
	Missing { node: NodeId },
	#[error("{node:?} is given children, but it is a {kind:?}")]
	NotAContainer { node: NodeId, kind: NodeKind },
	#[error("{node:?} is scrolled, but it is a {kind:?}")]
	NotAScroll { node: NodeId, kind: NodeKind },
	/// The child is still in another child list, or is named twice in this one.
	#[error("{child:?} is made a child of {parent:?}, but it already has a parent")]
	ChildHasParent { parent: NodeId, child: NodeId },
	#[error("{child:?} is made a child of {parent:?}, but it is the root")]
	ChildIsRoot { parent: NodeId, child: NodeId },
	#[error("{child:?} is made a child of {parent:?}, which is inside it")]
	Cycle { parent: NodeId, child: NodeId },
	#[error("{node:?} is made the root, but it has a parent")]
	RootHasParent { node: NodeId },
	#[error("{node:?} is deleted while it is the root or still a child")]
	DeletedInUse { node: NodeId },
	#[error("{node:?} is left neither the root nor a child")]
	Detached { node: NodeId },
}
