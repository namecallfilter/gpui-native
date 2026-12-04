use std::{iter, mem};

use collections::HashMap;
use gpui_native_wire::{BatchWriter, NodeId, NodeKind, PointerEvents};
use refineable::Refineable;

use crate::element::{ElementKind, NodeElement};
use crate::event_targets::{EventTarget, EventTargets};
use crate::node_props::NodeProps;
use crate::{
	AnyElement, App, ElementId, Interactivity, Pixels, Point, ScrollHandle, Style, TextStyle,
	Window,
};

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

#[derive(Debug, Default)]
struct Nodes {
	/// Indexed by [`NodeId`], as the host's registry is.
	slots: Vec<Option<Node>>,
	free: Vec<NodeId>,
	/// The nodes that scroll.
	scrolling: Vec<NodeId>,
}

#[derive(Debug)]
struct Node {
	kind: NodeKind,
	/// The id of the element the node shows, if the element has one.
	element_id: Option<ElementId>,
	props: NodeProps,
	children: Vec<NodeId>,
	/// Present on a node that scrolls.
	scroll: Option<Scroll>,
}

/// What the tree keeps of a node that scrolls.
#[derive(Debug, Default)]
struct Scroll {
	/// The offset the host last reported, or was asked for since, which is where a host that
	/// attaches later is told to scroll the node.
	offset: Point<Pixels>,
	/// The handle that the node's element was given to track it.
	handle: Option<ScrollHandle>,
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
			nodes: Nodes::default(),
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

	/// Records that the host has `node` scrolled by `scrolled`: its children are that far left
	/// and up of where they start. Returns whether that moves a handle.
	///
	/// The node can be gone: a host reports on the views it has, which are without the last batch
	/// until it applies it.
	pub(crate) fn scrolled(&mut self, node: NodeId, scrolled: Point<Pixels>) -> bool {
		let slot = self.nodes.slots.get_mut(slot_index(node));
		let Some(scroll) = slot
			.and_then(Option::as_mut)
			.and_then(|node| node.scroll.as_mut())
		else {
			return false;
		};
		scroll.offset = flipped(scrolled);
		let handle = scroll.handle.as_ref();
		handle.is_some_and(|handle| handle.observe(scroll.offset))
	}

	/// Whether a handle was asked for an offset that the host has not been sent.
	pub(crate) fn has_scroll_requests(&self) -> bool {
		self.scroll_handles()
			.any(|(_, handle)| handle.has_request())
	}

	/// Writes the op that scrolls a node for each offset that a handle was asked for. A host that
	/// attaches before this one says where that left the node is asked for the same.
	pub(crate) fn take_scroll_requests(&mut self, writer: &mut BatchWriter) {
		let Nodes {
			slots, scrolling, ..
		} = &mut self.nodes;
		for &id in &*scrolling {
			let node = slots[slot_index(id)].as_mut();
			let scroll = node.and_then(|node| node.scroll.as_mut());
			let scroll = scroll.expect("a node that scrolls is in the tree and has its scroll");
			let handle = scroll.handle.as_ref();
			if let Some(offset) = handle.and_then(ScrollHandle::take_request) {
				scroll.offset = offset;
				scroll_to(writer, id, offset);
			}
		}
	}

	fn scroll_handles(&self) -> impl Iterator<Item = (NodeId, &ScrollHandle)> {
		let handle = |&id: &NodeId| {
			let scroll = self.nodes.get(id).scroll.as_ref();
			Some((id, scroll?.handle.as_ref()?))
		};
		self.nodes.scrolling.iter().filter_map(handle)
	}

	/// Writes the ops that build the tree on a host that has none of it. They are the ops a
	/// first update to this tree would have written: the nodes are renumbered from 0 in that
	/// order, so the new host's ids are as dense as a first host's.
	pub(crate) fn snapshot(&mut self, writer: &mut BatchWriter) {
		let Some(root) = self.root else {
			return;
		};
		let numbered_before = mem::take(&mut self.nodes).slots;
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
		let kind = element.kind();
		match element {
			NodeElement::Div {
				interactivity,
				children,
			} => {
				let Interactivity {
					element_id,
					base_style,
					active_style,
					listeners,
					tracked_scroll_handle,
				} = interactivity;
				let mut inherited = inherited;
				let mut refined_text_style;
				if let Some(refinement) = &base_style.text {
					refined_text_style = inherited.text_style.clone();
					refined_text_style.refine(refinement);
					inherited.text_style = &refined_text_style;
				}
				let style = Style::default().refined(*base_style);
				let pressed_style = active_style.map(|active| style.clone().refined(*active));
				let pointer_events = listeners.pointer_events();
				let props = self.default_props.with_container(
					&style,
					pressed_style.as_ref(),
					!listeners.click.is_empty(),
					pointer_events,
				);
				let clickable = props.clickable();
				let id = self.node(existing, kind, element_id, props);
				if let Some(scroll) = &mut self.nodes.get_mut(id).scroll {
					scroll.track(tracked_scroll_handle);
				}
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
				self.node(existing, kind, None, props)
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
			scroll: kind.scrolls().then(Scroll::default),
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
		if let Some(scroll) = &node.scroll
			&& scroll.offset != Point::default()
		{
			scroll_to(self.writer, new_id, scroll.offset);
		}
		for child in &mut node.children {
			*child = self.subtree(*child, event_target);
		}
		if !node.children.is_empty() {
			self.writer.set_children(new_id, &node.children);
		}
		self.nodes.fill(new_id, node);
		new_id
	}
}

impl Scroll {
	/// Makes `handle` the one that tracks the node. A handle that did not track it before
	/// brings the node to its own offset.
	fn track(&mut self, handle: Option<ScrollHandle>) {
		if let Some(handle) = &handle
			&& !self
				.handle
				.as_ref()
				.is_some_and(|tracking| tracking.is(handle))
		{
			handle.track(self.offset);
		}
		self.handle = handle;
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
		let id = self.free.pop().unwrap_or_else(|| self.insert_slot());
		self.fill(id, node);
		id
	}

	/// Puts `node` in the empty slot `id`.
	fn fill(&mut self, id: NodeId, node: Node) {
		if node.scroll.is_some() {
			self.scrolling.push(id);
		}
		self.slots[slot_index(id)] = Some(node);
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
			if node.scroll.is_some() {
				self.scrolling.retain(|&scrolling| scrolling != id);
			}
			removed.extend(node.children);
		}
		self.free.append(removed);
	}
}

/// Writes the op that scrolls `node` to `offset`.
fn scroll_to(writer: &mut BatchWriter, node: NodeId, offset: Point<Pixels>) {
	let scrolled = flipped(offset);
	writer.scroll_to(node, scrolled.x.into(), scrolled.y.into());
}

/// Translates between an offset as GPUI has it, which grows more negative as the content moves
/// up and left, and how far the host has the node scrolled, which grows. Subtracting from zero
/// keeps a zero positive.
fn flipped(offset: Point<Pixels>) -> Point<Pixels> {
	Point::default() - offset
}

fn slot_index(id: NodeId) -> usize {
	usize::try_from(id.0).expect("a `u32` fits in `usize` on every supported target")
}
