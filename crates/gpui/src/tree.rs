use std::{iter, mem};

use collections::HashMap;
use gpui_native_wire::{BatchWriter, NodeId, NodeKind, PointerEvents};
use refineable::Refineable;

use crate::element::{ElementKind, NodeElement};
use crate::event_targets::{EventTarget, EventTargets};
use crate::node_props::NodeProps;
use crate::{AnyElement, App, ElementId, Interactivity, Style, TextStyle, Window};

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
	/// The nodes that the host reports events on, and the listeners the last update gave them.
	event_targets: EventTargets,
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
	event_targets: &'update mut EventTargets,
	/// For the components in the element tree, which are rendered as they are reached.
	window: &'update mut Window,
	cx: &'update mut App,
}

/// What an element takes from the elements around it.
#[derive(Clone, Copy)]
struct Inherited<'update> {
	text_style: &'update TextStyle,
	/// The nearest node around the element that the host reports events on.
	event_target: Option<NodeId>,
}

/// One snapshot's borrows: the tree as it was numbered, and what is built from it.
struct Renumber<'snapshot> {
	numbered_before: Vec<Option<Node>>,
	event_targets_before: EventTargets,
	nodes: &'snapshot mut Nodes,
	event_targets: &'snapshot mut EventTargets,
	default_props: &'snapshot NodeProps,
	writer: &'snapshot mut BatchWriter,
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
			event_targets: EventTargets::default(),
		}
	}

	/// Makes the tree match `root` and writes the ops that do the same to the host's tree.
	///
	/// An element with an id reuses the node its parent had for that id, wherever it was among
	/// its siblings. The elements without an id are matched in order with the nodes that have
	/// none, and each reuses its node if that is of its kind. A node no element reuses is deleted
	/// with its subtree.
	///
	/// Returns the event targets of the tree as it was, which a host shows until it applies those
	/// ops.
	pub(crate) fn update(
		&mut self, root: AnyElement, window: &mut Window, cx: &mut App, writer: &mut BatchWriter,
	) -> EventTargets {
		let mut event_targets = EventTargets::default();
		let mut commit = Commit {
			nodes: &mut self.nodes,
			removed: &mut self.removed,
			default_props: &self.default_props,
			writer: &mut *writer,
			event_targets: &mut event_targets,
			window,
			cx,
		};
		let root = commit.lower(root);
		let existing = self.root.filter(|&id| commit.nodes.get(id).shows(&root));
		let inherited = Inherited {
			text_style: &self.text_style,
			event_target: None,
		};
		let new_root = commit.reconcile(existing, root, inherited);
		if self.root != Some(new_root) {
			self.removed.extend(self.root);
			self.root = Some(new_root);
			writer.set_root(new_root);
		}
		self.nodes.delete(&mut self.removed, writer);
		mem::replace(&mut self.event_targets, event_targets)
	}

	pub(crate) fn event_targets(&self) -> &EventTargets {
		&self.event_targets
	}

	/// Writes the ops that build the tree on a host that has none of it. They are the ops a
	/// first update to this tree would have written: the nodes are renumbered from 0 in that
	/// order, so the new host's ids are as dense as a first host's.
	pub(crate) fn snapshot(&mut self, writer: &mut BatchWriter) {
		let Some(root) = self.root else {
			return;
		};
		let numbered_before = mem::take(&mut self.nodes.slots);
		self.nodes.free.clear();
		let mut renumber = Renumber {
			numbered_before,
			event_targets_before: mem::take(&mut self.event_targets),
			nodes: &mut self.nodes,
			event_targets: &mut self.event_targets,
			default_props: &self.default_props,
			writer: &mut *writer,
		};
		let root = renumber.subtree(root, None);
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
		&mut self, existing: Option<NodeId>, element: NodeElement, inherited: Inherited<'_>,
	) -> NodeId {
		match element {
			NodeElement::Div {
				interactivity,
				style,
				children,
			} => {
				let Interactivity {
					element_id,
					active_style,
					listeners,
				} = interactivity;
				let mut inherited = inherited;
				let mut refined_text_style;
				if let Some(refinement) = &style.text {
					refined_text_style = inherited.text_style.clone();
					refined_text_style.refine(refinement);
					inherited.text_style = &refined_text_style;
				}
				let style = Style::default().refined(*style);
				let pressed_style = active_style.map(|active| style.clone().refined(*active));
				let pointer_events = listeners.pointer_events();
				let props = self.default_props.with_container(
					&style,
					pressed_style.as_ref(),
					!listeners.click.is_empty(),
					pointer_events,
				);
				let clickable = props.clickable();
				let id = self.node(existing, NodeKind::Container, element_id, props);
				if clickable || pointer_events != PointerEvents::None {
					let target = EventTarget {
						listeners,
						clickable,
					};
					self.event_targets
						.insert(id, target, inherited.event_target);
					inherited.event_target = Some(id);
				}
				self.reconcile_children(id, children, inherited);
				id
			}
			NodeElement::Text(text) => {
				let props = self.default_props.with_text(text, inherited.text_style);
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
		&mut self, parent: NodeId, children: Vec<AnyElement>, inherited: Inherited<'_>,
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
			new.push(self.reconcile(existing, child, inherited));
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

impl Renumber<'_> {
	/// Moves the subtree at `id` out of the tree as it was numbered, giving each node the next
	/// id, and writes the ops that create it under its new ids. `event_target` is the new id of
	/// the nearest node around it that is an event target. Returns the new id of `id`.
	fn subtree(&mut self, id: NodeId, mut event_target: Option<NodeId>) -> NodeId {
		let mut node = self.numbered_before[slot_index(id)]
			.take()
			.expect("a node is in the tree once");
		let new_id = self.nodes.insert_slot();
		self.writer.create(new_id, node.kind);
		if node.props != *self.default_props {
			let changes = node
				.props
				.changes_from(self.default_props, self.default_props);
			self.writer.set_props(new_id, changes);
		}
		if let Some(target) = self.event_targets_before.remove(id) {
			self.event_targets.insert(new_id, target, event_target);
			event_target = Some(new_id);
		}
		for child in &mut node.children {
			*child = self.subtree(*child, event_target);
		}
		if !node.children.is_empty() {
			self.writer.set_children(new_id, &node.children);
		}
		self.nodes.slots[slot_index(new_id)] = Some(node);
		new_id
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
