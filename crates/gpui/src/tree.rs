use std::{iter, mem};

use collections::{FxHashSet, HashMap};
use gpui_native_wire::{BatchWriter, NodeId, NodeKind, PointerEvents};
use refineable::Refineable;

use crate::element::{ElementKind, NodeElement};
use crate::event_targets::{EventTarget, EventTargets};
use crate::node_props::NodeProps;
use crate::{
	AnyElement, AnyView, App, ElementId, EntityId, Interactivity, Style, TextStyle, Window,
};

/// The node tree as the host has it after the last batch.
///
/// On every render the views that are out of date are rendered and what they return is compared
/// with it, and only the difference is written as ops.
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
	/// The views whose place in the tree the node has, from the innermost out: the node shows
	/// the element the first rendered, and each view after it rendered the one before.
	views: Vec<RenderedView>,
}

/// A view as it was last rendered.
#[derive(Debug)]
struct RenderedView {
	view: AnyView,
	/// The text style the view inherited, which the text it shows was resolved with.
	text_style: TextStyle,
	/// The entities that rendering the view read or updated, its own among them. The view is
	/// rendered again when one of them notifies.
	accessed_entities: FxHashSet<EntityId>,
}

/// One update's borrows of the tree and of the batch it writes.
struct Commit<'update> {
	nodes: &'update mut Nodes,
	removed: &'update mut Vec<NodeId>,
	default_props: &'update NodeProps,
	writer: &'update mut BatchWriter,
	/// The event targets of the tree as it was, which those of the nodes that are kept are
	/// taken from.
	shown: &'update EventTargets,
	event_targets: &'update mut EventTargets,
	/// For the views and components in the element tree, which are rendered as they are
	/// reached.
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

/// An element that no component stands for.
enum Lowered {
	Node(NodeElement),
	View(AnyView),
}

/// What a place in the tree is to show.
enum Content<'update> {
	/// An element, and the text style it inherits.
	Element(Lowered, &'update TextStyle),
	/// What the node in that place showed, with the text style it inherited then.
	Kept,
}

/// What matches an element with the node its parent had for it, wherever that node was among its
/// siblings.
#[derive(Clone, Copy)]
enum Key<'element> {
	Id(&'element ElementId),
	View(EntityId),
}

/// Where the nodes that have a key were among their siblings.
#[derive(Default)]
struct Keyed {
	by_id: HashMap<ElementId, usize>,
	by_view: HashMap<EntityId, usize>,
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

	/// Makes the tree show `root` as it now renders, and writes the ops that do the same to the
	/// host's tree.
	///
	/// A view that the tree already shows in its place is rendered only if an entity that its
	/// last render read or updated has notified since, or the text style it inherits is no longer
	/// the one it was rendered with. Otherwise the nodes that show it are kept as they are, and
	/// so is each view inside it that is not to be rendered for one of those reasons.
	///
	/// A view reuses the node its parent had for that view, and an element with an id the node
	/// its parent had for that id, wherever the node was among its siblings. The elements with
	/// neither are matched in order with the nodes that have neither, and each reuses its node
	/// if that is of its kind. A node nothing reuses is deleted with its subtree.
	///
	/// Returns the event targets of the tree as it was, which a host shows until it applies those
	/// ops.
	pub(crate) fn update(
		&mut self, root: AnyView, window: &mut Window, cx: &mut App, writer: &mut BatchWriter,
	) -> EventTargets {
		let mut event_targets = EventTargets::default();
		let mut commit = Commit {
			nodes: &mut self.nodes,
			removed: &mut self.removed,
			default_props: &self.default_props,
			writer: &mut *writer,
			shown: &self.event_targets,
			event_targets: &mut event_targets,
			window,
			cx,
		};
		let root = Content::Element(Lowered::View(root), &self.text_style);
		let new_root = commit.place(self.root, root, None);
		if self.root != Some(new_root) {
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
	/// Renders the components that stand for `element` until one returns an element that is
	/// not a component.
	fn lower(&mut self, mut element: AnyElement) -> Lowered {
		loop {
			match element.0 {
				ElementKind::Node(node) => return Lowered::Node(node),
				ElementKind::View(view) => return Lowered::View(view),
				ElementKind::Component(render) => element = render.render(self.window, self.cx),
			}
		}
	}

	/// Returns the node that now shows `content` in the place of `existing`: `existing` itself,
	/// or a new node, and then `existing` is removed.
	///
	/// `existing` is a node the caller found to [show](Node::shows) the element, if there is one.
	/// For [`Content::Kept`] it is the node whose content is kept.
	fn place(
		&mut self, existing: Option<NodeId>, content: Content<'_>, event_target: Option<NodeId>,
	) -> NodeId {
		if let (Some(id), Content::Kept) = (existing, &content) {
			let mut views = self.nodes.get(id).views.iter();
			if views.all(|view| self.cx.notified.is_disjoint(&view.accessed_entities)) {
				self.keep(id, event_target);
				return id;
			}
		}
		// Nothing reads the views of a node while it is placed: its parent passes over the nodes
		// it has reused, and what is placed inside the node reads those of the nodes in it.
		let shown = existing.map(|id| mem::take(&mut self.nodes.get_mut(id).views));
		let mut shown = shown.unwrap_or_default().into_iter().rev();
		let mut views = Vec::with_capacity(shown.len());
		let id = self.place_inside(existing, &mut shown, content, event_target, &mut views);
		self.nodes.get_mut(id).views = views;
		if let Some(existing) = existing
			&& existing != id
		{
			self.removed.push(existing);
		}
		id
	}

	/// Does what [`place`](Self::place) does, for the content inside the views that are placed
	/// so far. `shown` is the views `existing` showed inside those, from the outermost in.
	/// `views` is given the views that the node returned shows inside those, from the innermost
	/// out.
	fn place_inside(
		&mut self, existing: Option<NodeId>, shown: &mut impl Iterator<Item = RenderedView>,
		content: Content<'_>, event_target: Option<NodeId>, views: &mut Vec<RenderedView>,
	) -> NodeId {
		// The view that the content is: as the node shows it, or as it is to be rendered because
		// the node does not show it with the text style it now inherits.
		let view = match content {
			Content::Element(Lowered::Node(element), text_style) => {
				let existing = existing.filter(|&id| self.nodes.get(id).fits(&element));
				let inherited = Inherited {
					text_style,
					event_target,
				};
				return self.reconcile(existing, element, inherited);
			}
			Content::Element(Lowered::View(view), text_style) => {
				// Two apps number their entities alike, so a view of another app would pass for
				// one of this app's.
				self.cx.assert_valid_context(&view.entity);
				shown
					.next()
					.filter(|shown| shown.view == view && shown.text_style == *text_style)
					.ok_or_else(|| (view, text_style.clone()))
			}
			Content::Kept => {
				let Some(shown) = shown.next() else {
					let id = existing.expect("content that is kept is that of a node");
					self.keep(id, event_target);
					return id;
				};
				Ok(shown)
			}
		};
		let (view, text_style) = match view {
			Ok(up_to_date) if self.cx.notified.is_disjoint(&up_to_date.accessed_entities) => {
				let id = self.place_inside(existing, shown, Content::Kept, event_target, views);
				views.push(up_to_date);
				return id;
			}
			Ok(out_of_date) => (out_of_date.view, out_of_date.text_style),
			Err(not_shown) => not_shown,
		};

		// The record is of the view's render and of the components in what it rendered, which
		// are rendered as they are placed. A view in there keeps a record of its own.
		self.cx.record_accessed_entities();
		let element = view.render(self.window, self.cx);
		let content = Content::Element(self.lower(element), &text_style);
		let id = self.place_inside(existing, shown, content, event_target, views);
		let accessed_entities = self.cx.take_accessed_entities();
		views.push(RenderedView {
			view,
			text_style,
			accessed_entities,
		});
		id
	}

	/// Keeps the node and what is in it as they are, apart from the views in it that are to be
	/// rendered again.
	fn keep(&mut self, id: NodeId, mut event_target: Option<NodeId>) {
		let is_target = self
			.event_targets
			.insert_shared(id, self.shown, id, event_target);
		if is_target {
			event_target = Some(id);
		}
		let mut changed = false;
		for index in 0..self.nodes.get(id).children.len() {
			let child = self.nodes.get(id).children[index];
			let placed = self.place(Some(child), Content::Kept, event_target);
			if placed != child {
				self.nodes.get_mut(id).children[index] = placed;
				changed = true;
			}
		}
		if changed {
			self.writer.set_children(id, &self.nodes.get(id).children);
		}
	}

	/// Returns the node that now shows `element`: `existing`, which the caller found to be a node
	/// that [`fits`](Node::fits) it, or a new one.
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
			views: Vec::new(),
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
		// Built for the first child with a key that is not where it was.
		let mut keyed: Option<Keyed> = None;
		// Where the search for the next node without a key starts.
		let mut next_without_key = 0;

		let mut new = Vec::with_capacity(children.len());
		for (index, child) in children.into_iter().enumerate() {
			let child = self.lower(child);
			// A node that was reused is passed over, here and in `keyed`: if its view rendered
			// an element that the node does not fit, the node has lost the key it had.
			let has_no_key =
				|index: usize| !reused[index] && self.nodes.get(old[index]).key().is_none();
			let candidate = match child.key() {
				Some(_) if self.can_reuse(&old, &reused, index, &child) => Some(index),
				Some(key) => keyed
					.get_or_insert_with(|| self.keyed(&old, &reused))
					.index_of(key),
				None => {
					let found = (next_without_key..old.len()).find(|&index| has_no_key(index));
					next_without_key = found.map_or(old.len(), |index| index + 1);
					found
				}
			};
			let existing = candidate
				.filter(|&index| self.can_reuse(&old, &reused, index, &child))
				.map(|index| {
					reused[index] = true;
					old[index]
				});
			let content = Content::Element(child, inherited.text_style);
			new.push(self.place(existing, content, inherited.event_target));
		}

		let unused = iter::zip(&old, reused).filter(|(_, reused)| !reused);
		self.removed.extend(unused.map(|(&id, _)| id));
		if new != old {
			self.writer.set_children(parent, &new);
		}
		self.nodes.get_mut(parent).children = new;
	}

	/// Whether `child` can be given the node its parent had at `index`.
	fn can_reuse(&self, old: &[NodeId], reused: &[bool], index: usize, child: &Lowered) -> bool {
		old.get(index)
			.is_some_and(|&id| !reused[index] && self.nodes.get(id).shows(child))
	}

	/// Where each of the nodes `old` that has a key and is not reused is among them.
	fn keyed(&self, old: &[NodeId], reused: &[bool]) -> Keyed {
		let mut keyed = Keyed::default();
		let unused = iter::zip(old, reused)
			.enumerate()
			.filter(|(_, (_, reused))| !**reused);
		for (index, (&id, _)) in unused {
			// An id is copied because the node it is read from changes as the children after
			// this one are reconciled.
			match self.nodes.get(id).key() {
				Some(Key::Id(element_id)) => {
					keyed.by_id.insert(element_id.clone(), index);
				}
				Some(Key::View(view)) => {
					keyed.by_view.insert(view, index);
				}
				None => {}
			}
		}
		keyed
	}
}

impl Lowered {
	fn key(&self) -> Option<Key<'_>> {
		match self {
			Self::Node(element) => element.id().map(Key::Id),
			Self::View(view) => Some(Key::View(view.entity_id())),
		}
	}
}

impl Keyed {
	fn index_of(&self, key: Key<'_>) -> Option<usize> {
		match key {
			Key::Id(element_id) => self.by_id.get(element_id),
			Key::View(view) => self.by_view.get(&view),
		}
		.copied()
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
		let is_target =
			self.event_targets
				.insert_shared(new_id, &self.event_targets_before, id, event_target);
		if is_target {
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
	/// The view that the node has the place of, or else the id of the element it shows.
	fn key(&self) -> Option<Key<'_>> {
		match self.views.last() {
			Some(outermost) => Some(Key::View(outermost.view.entity_id())),
			None => self.element_id.as_ref().map(Key::Id),
		}
	}

	/// Whether this node can be given `element` to show: it has the place of that view, or of
	/// no view and it [`fits`](Self::fits) the element.
	fn shows(&self, element: &Lowered) -> bool {
		match (self.views.last(), element) {
			(Some(outermost), Lowered::View(view)) => outermost.view == *view,
			(None, Lowered::Node(element)) => self.fits(element),
			(Some(_), Lowered::Node(_)) | (None, Lowered::View(_)) => false,
		}
	}

	/// Whether this node is of the element's kind and the two have the same id, or neither has
	/// one.
	fn fits(&self, element: &NodeElement) -> bool {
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
