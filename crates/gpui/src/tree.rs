use std::{iter, mem};

use collections::HashMap;
use gpui_native_wire::{BatchWriter, NodeId, NodeKind};
use refineable::Refineable;

use crate::element::{ElementKind, NodeElement};
use crate::node_props::NodeProps;
use crate::{AnyElement, App, ElementId, Style, TextStyle, Window};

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
	/// The id of the element the node shows, if the element has one.
	element_id: Option<ElementId>,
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
	/// An element with an id reuses the node its parent had for that id, wherever it was among
	/// its siblings. The elements without an id are matched in order with the nodes that have
	/// none, and each reuses its node if that is of its kind. A node no element reuses is deleted
	/// with its subtree.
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
		let root = commit.lower(root);
		let existing = self.root.filter(|&id| commit.nodes.get(id).shows(&root));
		let new_root = commit.reconcile(existing, root, &self.text_style);
		if self.root != Some(new_root) {
			self.removed.extend(self.root);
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
	/// Renders the components that stand for `element` until one returns an element with a node
	/// of its own.
	fn lower(&mut self, mut element: AnyElement) -> NodeElement {
		loop {
			match element.0 {
				ElementKind::Node(node) => return node,
				ElementKind::Component(render) => element = render.render(self.window, self.cx),
			}
		}
	}

	/// Returns the node that now shows `element`: `existing`, which the caller found to be a node
	/// that [`shows`](Node::shows) it, or a new one.
	fn reconcile(
		&mut self, existing: Option<NodeId>, element: NodeElement, text_style: &TextStyle,
	) -> NodeId {
		match element {
			NodeElement::Div {
				id: element_id,
				style,
				children,
			} => {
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
				let id = self.node(existing, NodeKind::Container, element_id, props);
				self.reconcile_children(id, children, text_style);
				id
			}
			NodeElement::Text(text) => {
				let props = self.default_props.with_text(text, text_style);
				self.node(existing, NodeKind::Text, None, props)
			}
		}
	}

	/// Gives `props` to `existing`, or to a new node of `kind` if there is none.
	fn node(
		&mut self, existing: Option<NodeId>, kind: NodeKind, element_id: Option<ElementId>,
		props: NodeProps,
	) -> NodeId {
		if let Some(id) = existing {
			let node = self.nodes.get_mut(id);
			if node.props != props {
				let changes = props.changes_from(&node.props, self.default_props);
				self.writer.set_props(id, changes);
				node.props = props;
			}
			return id;
		}

		let id = self.nodes.insert(Node {
			kind,
			element_id,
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
		let old = mem::take(&mut self.nodes.get_mut(parent).children);
		let mut reused = vec![false; old.len()];
		// Built for the first child with an id that is not where it was.
		let mut by_element_id: Option<HashMap<ElementId, usize>> = None;
		// Where the search for the next node without an id starts.
		let mut next_without_id = 0;

		let mut new = Vec::with_capacity(children.len());
		for (index, child) in children.into_iter().enumerate() {
			let child = self.lower(child);
			let has_element_id = |index: usize| self.nodes.get(old[index]).element_id.is_some();
			let candidate = match child.id() {
				Some(_) if self.can_reuse(&old, &reused, index, &child) => Some(index),
				Some(element_id) => by_element_id
					.get_or_insert_with(|| {
						// The ids are copied because the nodes they are read from change as
						// the children after this one are reconciled.
						let element_id = |(index, &id): (usize, &NodeId)| {
							Some((self.nodes.get(id).element_id.clone()?, index))
						};
						old.iter().enumerate().filter_map(element_id).collect()
					})
					.get(element_id)
					.copied(),
				None => {
					let found = (next_without_id..old.len()).find(|&index| !has_element_id(index));
					next_without_id = found.map_or(old.len(), |index| index + 1);
					found
				}
			};
			let existing = candidate
				.filter(|&index| self.can_reuse(&old, &reused, index, &child))
				.map(|index| {
					reused[index] = true;
					old[index]
				});
			new.push(self.reconcile(existing, child, text_style));
		}

		let unused = iter::zip(&old, reused).filter(|(_, reused)| !reused);
		self.removed.extend(unused.map(|(&id, _)| id));
		if new != old {
			self.writer.set_children(parent, &new);
		}
		self.nodes.get_mut(parent).children = new;
	}

	/// Whether `child` can be given the node its parent had at `index`.
	fn can_reuse(
		&self, old: &[NodeId], reused: &[bool], index: usize, child: &NodeElement,
	) -> bool {
		old.get(index)
			.is_some_and(|&id| !reused[index] && self.nodes.get(id).shows(child))
	}
}

impl Node {
	/// Whether this node can be given `element` to show: it is of the element's kind and the two
	/// have the same id, or neither has one.
	fn shows(&self, element: &NodeElement) -> bool {
		self.kind == element.kind() && self.element_id.as_ref() == element.id()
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
