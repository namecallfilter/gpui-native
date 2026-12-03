use std::mem;

use gpui_native_wire::{BatchWriter, NodeId, NodeKind};
use refineable::Refineable;

use crate::element::ElementKind;
use crate::node_props::NodeProps;
use crate::{AnyElement, App, Style, TextStyle, Window};

/// The node tree as the host has it after the last batch.
///
/// Elements are compared with it on every render, and only the difference is written as ops.
#[derive(Debug)]
pub(crate) struct Tree {
	nodes: Nodes,
	/// The roots of the subtrees the update in progress took out of the tree. Empty between
	/// updates.
	removed: Vec<NodeId>,
	root: Option<NodeId>,
	default_props: NodeProps,
	/// The text style the root inherits.
	text_style: TextStyle,
}

#[derive(Debug)]
struct Nodes {
	/// Indexed by [`NodeId`], as the host's registry is.
	slots: Vec<Option<Node>>,
	free: Vec<NodeId>,
}

#[derive(Debug)]
struct Node {
	kind: NodeKind,
	props: NodeProps,
	children: Vec<NodeId>,
}

/// One update's borrows of the tree and of the batch it writes.
struct Commit<'update> {
	nodes: &'update mut Nodes,
	removed: &'update mut Vec<NodeId>,
	default_props: &'update NodeProps,
	writer: &'update mut BatchWriter,
	/// For the components in the element tree, which are rendered as they are reached.
	window: &'update mut Window,
	cx: &'update mut App,
}

impl Tree {
	pub(crate) fn new() -> Self {
		Self {
			nodes: Nodes {
				slots: Vec::new(),
				free: Vec::new(),
			},
			removed: Vec::new(),
			root: None,
			default_props: NodeProps::default(),
			text_style: TextStyle::default(),
		}
	}

	/// Makes the tree match `root` and writes the ops that do the same to the host's tree.
	///
	/// An element reuses the node at its position if that node is of its kind. Any other node at
	/// that position is deleted with its subtree.
	pub(crate) fn update(
		&mut self, root: AnyElement, window: &mut Window, cx: &mut App, writer: &mut BatchWriter,
	) {
		let mut commit = Commit {
			nodes: &mut self.nodes,
			removed: &mut self.removed,
			default_props: &self.default_props,
			writer: &mut *writer,
			window,
			cx,
		};
		let new_root = commit.reconcile(self.root, root, &self.text_style);
		if self.root != Some(new_root) {
			self.root = Some(new_root);
			writer.set_root(new_root);
		}
		self.nodes.delete(&mut self.removed, writer);
	}

	/// Writes the ops that build the tree on a host that has none of it. They are the ops a
	/// first update to this tree would have written: the nodes are renumbered from 0 in that
	/// order, so the new host's ids are as dense as a first host's.
	pub(crate) fn snapshot(&mut self, writer: &mut BatchWriter) {
		let Some(root) = self.root else {
			return;
		};
		let mut numbered_before = mem::take(&mut self.nodes.slots);
		self.nodes.free.clear();
		let root = self
			.nodes
			.renumber(&mut numbered_before, root, &self.default_props, writer);
		self.root = Some(root);
		writer.set_root(root);
	}
}

impl Commit<'_> {
	/// Returns the node that now shows `element`, which is `existing` if it was of the same kind.
	fn reconcile(
		&mut self, existing: Option<NodeId>, element: AnyElement, text_style: &TextStyle,
	) -> NodeId {
		match element.0 {
			ElementKind::Div { style, children } => {
				let mut refined_text_style;
				let text_style = match &style.text {
					Some(refinement) => {
						refined_text_style = text_style.clone();
						refined_text_style.refine(refinement);
						&refined_text_style
					}
					None => text_style,
				};
				let style = Style::default().refined(*style);
				let props = self.default_props.with_style(&style);
				let id = self.node(existing, NodeKind::Container, props);
				self.reconcile_children(id, children, text_style);
				id
			}
			ElementKind::Text(text) => {
				let props = self.default_props.with_text(text, text_style);
				self.node(existing, NodeKind::Text, props)
			}
			ElementKind::Component(render) => {
				let element = render.render(self.window, self.cx);
				self.reconcile(existing, element, text_style)
			}
		}
	}

	/// Gives `props` to `existing` if it is of `kind`, and to a new node that replaces it if not.
	fn node(&mut self, existing: Option<NodeId>, kind: NodeKind, props: NodeProps) -> NodeId {
		if let Some(id) = existing
			&& self.nodes.get(id).kind == kind
		{
			let node = self.nodes.get_mut(id);
			if node.props != props {
				let changes = props.changes_from(&node.props, self.default_props);
				self.writer.set_props(id, changes);
				node.props = props;
			}
			return id;
		}

		self.removed.extend(existing);
		let id = self.nodes.insert(Node {
			kind,
			props,
			children: Vec::new(),
		});
		self.writer.create(id, kind);
		let props = &self.nodes.get(id).props;
		if props != self.default_props {
			let changes = props.changes_from(self.default_props, self.default_props);
			self.writer.set_props(id, changes);
		}
		id
	}

	fn reconcile_children(
		&mut self, parent: NodeId, children: Vec<AnyElement>, text_style: &TextStyle,
	) {
		let count = children.len();
		let mut changed = false;
		for (index, child) in children.into_iter().enumerate() {
			let existing = self.nodes.get(parent).children.get(index).copied();
			let id = self.reconcile(existing, child, text_style);
			if existing != Some(id) {
				changed = true;
				let siblings = &mut self.nodes.get_mut(parent).children;
				match siblings.get_mut(index) {
					Some(sibling) => *sibling = id,
					None => siblings.push(id),
				}
			}
		}
		let siblings = &mut self.nodes.get_mut(parent).children;
		changed |= siblings.len() > count;
		self.removed.extend(siblings.drain(count..));
		if changed {
			self.writer
				.set_children(parent, &self.nodes.get(parent).children);
		}
	}
}

impl Nodes {
	fn get(&self, id: NodeId) -> &Node {
		self.slots[slot_index(id)]
			.as_ref()
			.expect("an id the tree holds names a live node")
	}

	fn get_mut(&mut self, id: NodeId) -> &mut Node {
		self.slots[slot_index(id)]
			.as_mut()
			.expect("an id the tree holds names a live node")
	}

	fn insert(&mut self, node: Node) -> NodeId {
		if let Some(id) = self.free.pop() {
			self.slots[slot_index(id)] = Some(node);
			id
		} else {
			let id = self.insert_slot();
			self.slots[slot_index(id)] = Some(node);
			id
		}
	}

	/// Moves the subtree at `id` here from `numbered_before`, giving each node the next id, and
	/// writes the ops that create it under its new ids. Returns the new id of `id`.
	fn renumber(
		&mut self, numbered_before: &mut [Option<Node>], id: NodeId, default_props: &NodeProps,
		writer: &mut BatchWriter,
	) -> NodeId {
		let mut node = numbered_before[slot_index(id)]
			.take()
			.expect("a node is in the tree once");
		let new_id = self.insert_slot();
		writer.create(new_id, node.kind);
		if node.props != *default_props {
			let changes = node.props.changes_from(default_props, default_props);
			writer.set_props(new_id, changes);
		}
		for child in &mut node.children {
			*child = self.renumber(numbered_before, *child, default_props, writer);
		}
		if !node.children.is_empty() {
			writer.set_children(new_id, &node.children);
		}
		self.slots[slot_index(new_id)] = Some(node);
		new_id
	}

	/// Adds an empty slot at the end and returns its id.
	fn insert_slot(&mut self) -> NodeId {
		let id = u32::try_from(self.slots.len()).expect("a tree has fewer than 2^32 nodes");
		self.slots.push(None);
		NodeId(id)
	}

	/// Deletes the subtrees rooted at `removed`, leaving it empty.
	///
	/// This runs after an update's other ops, and only here do the ids become free: the batch's
	/// `Create` ops are already written, so none of them can have reused an id that one of its
	/// `Delete` ops names.
	fn delete(&mut self, removed: &mut Vec<NodeId>, writer: &mut BatchWriter) {
		// `removed` grows while it is walked, because deleting a node removes its children.
		let mut next = 0;
		while let Some(&id) = removed.get(next) {
			next += 1;
			let node = self.slots[slot_index(id)]
				.take()
				.expect("a node is removed once, by the one parent that held it");
			writer.delete(id);
			removed.extend(node.children);
		}
		self.free.append(removed);
	}
}

fn slot_index(id: NodeId) -> usize {
	usize::try_from(id.0).expect("a `u32` fits in `usize` on every supported target")
}
