use std::iter;

use collections::HashMap;
use gpui_native_wire::NodeId;

use crate::elements::ClickListener;

/// The nodes of one tree that the host reports clicks on: those with click listeners, and those
/// that are clickable only to be shown pressed, which have none.
///
/// A table is the listeners of one render. The host reports a click on the views it had when the
/// click was made, so the table of the tree those views show is kept until the host shows the
/// next one.
#[derive(Debug, Default)]
pub(crate) struct ClickTargets(HashMap<NodeId, ClickTarget>);

#[derive(Debug)]
struct ClickTarget {
	listeners: Vec<ClickListener>,
	/// The nearest node around this one that is a target too.
	parent: Option<NodeId>,
}

impl ClickTargets {
	/// Makes `node` a target inside `parent`, the nearest target around it.
	pub(crate) fn insert(
		&mut self, node: NodeId, listeners: Vec<ClickListener>, parent: Option<NodeId>,
	) {
		self.0.insert(node, ClickTarget { listeners, parent });
	}

	/// Takes `node` out of the table and returns its listeners, if it is a target.
	pub(crate) fn remove(&mut self, node: NodeId) -> Option<Vec<ClickListener>> {
		self.0.remove(&node).map(|target| target.listeners)
	}

	/// The listeners a click on `node` runs, in the order it reaches them: the node's own, then
	/// those of each target around it, from the nearest out.
	///
	/// # Panics
	///
	/// The iterator panics if `node` is not a target. A host reports clicks only on the nodes it
	/// was told are clickable, so that is a bug in the host.
	pub(crate) fn path(&self, node: NodeId) -> impl Iterator<Item = &[ClickListener]> {
		let mut next = Some(node);
		iter::from_fn(move || {
			let target = self
				.0
				.get(&next?)
				.expect("the host reported a click on a node that was not clickable then");
			next = target.parent;
			Some(target.listeners.as_slice())
		})
	}
}
