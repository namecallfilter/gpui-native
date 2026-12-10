use std::mem;

use gpui_native_wire::{NodeId, NodeKind};

use super::{Node, Nodes};
use crate::event_targets::EventTargets;
use crate::tab_order::{TabNode, TabOrder, TabPath};

/// The walk of a tree that finds the elements that track a focus handle.
struct Walk<'tree> {
	nodes: &'tree Nodes,
	targets: &'tree EventTargets,
	found: Vec<TabNode>,
	/// The order that the topmost modal overlay found so far was mounted in, or 0 for none.
	modal: u32,
	/// The overlay and the groups around the node that the walk is at.
	around: TabPath,
}

/// The tab order of the tree under `root`, which is walked only while it has a tab stop. What is
/// hidden is not in it, nor what is beneath a modal overlay, which takes no focus.
pub(super) fn tab_order(nodes: &Nodes, root: NodeId, targets: &EventTargets) -> TabOrder {
	let mut all = nodes.slots.iter().flatten();
	if !all.any(is_stop) {
		return TabOrder::default();
	}
	let mut walk = Walk {
		nodes,
		targets,
		found: Vec::new(),
		modal: 0,
		around: TabPath::default(),
	};
	walk.add(root);
	let modal = walk.modal;
	walk.found.retain(|node| node.path.overlay >= modal);
	TabOrder::new(walk.found)
}

fn is_stop(node: &Node) -> bool {
	node.props.tab_place().stop == Some(true)
}

impl Walk<'_> {
	fn add(&mut self, id: NodeId) {
		let node = self.nodes.get(id);
		if node.props.hides() {
			return;
		}
		let Some(overlay) = &node.overlay else {
			self.add_shown(id, node);
			return;
		};
		if overlay.modal_handle().is_some() {
			self.modal = self.modal.max(overlay.order());
		}
		let inside = TabPath {
			overlay: overlay.order(),
			indexes: Vec::new(),
		};
		let around = mem::replace(&mut self.around, inside);
		self.add_shown(id, node);
		self.around = around;
	}

	fn add_shown(&mut self, id: NodeId, node: &Node) {
		self.around.indexes.push(node.props.tab_place().index());
		if let Some(handle) = self.targets.focus_handle(id) {
			self.found.push(TabNode {
				path: self.around.clone(),
				handle,
				is_stop: is_stop(node),
			});
		}
		let is_group = node.props.tab_place().group || node.kind == NodeKind::List;
		if !is_group {
			self.around.indexes.pop();
		}
		for inside in node.inside() {
			self.add(inside);
		}
		if is_group {
			self.around.indexes.pop();
		}
	}
}
