use std::mem;

use gpui_native_wire::{Batch, Children, NodeId, NodeKind, Op, PropChange, PropId, Props};
use taffy::{AvailableSpace, Overflow, Style, TaffyTree};

use crate::apply_error::ApplyError;
use crate::geometry::{Constraint, Frame, Size};
use crate::style::{self, Effect};

/// The layout of one attachment's node tree, in device pixels.
///
/// It belongs to the thread that lays out views. The pixel density is fixed for the life of the
/// tree: a host whose density changes attaches again and gets a new one.
#[derive(Debug)]
pub struct LayoutTree {
	taffy: TaffyTree<NodeId>,
	nodes: Nodes,
	root: Option<NodeId>,
	density: f32,
	/// The style of a new node: every prop at its wire default.
	default_style: Style,
	/// The nodes the batch being applied created or took out of their place. Each must have a
	/// place again, or be deleted, by the end of the batch.
	displaced: Vec<NodeId>,
	/// Reused by every `SetChildren`.
	taffy_children: Vec<taffy::NodeId>,
}

/// Indexed by [`NodeId`], as the host's views are.
#[derive(Debug)]
struct Nodes(Vec<Option<Node>>);

#[derive(Debug)]
struct Node {
	kind: NodeKind,
	taffy: taffy::NodeId,
	parent: Option<NodeId>,
	children: Vec<NodeId>,
}

impl LayoutTree {
	/// Creates an empty tree for a screen with `density` device pixels to the dp.
	#[must_use]
	pub fn new(density: f32) -> Self {
		let mut default_style = Style::default();
		for prop in PropId::ALL {
			style::apply(&mut default_style, prop.default_value(), density);
		}
		Self {
			taffy: TaffyTree::new(),
			nodes: Nodes(Vec::new()),
			root: None,
			density,
			default_style,
			displaced: Vec::new(),
			taffy_children: Vec::new(),
		}
	}

	/// Applies every op of `batch`.
	///
	/// When this returns `Ok`, the host can apply the same ops in the same order to its views
	/// without checking them. Every op kept to these rules:
	///
	/// - An op names a node that exists, and `Create` one that does not. A new id is a freed one
	///   or the next unused one, so ids stay dense.
	/// - `SetChildren` is given to a node that is not a text. Each child has no parent at that
	///   moment (the node's old children are let go first), is not the root, and is not above the
	///   node.
	/// - `SetRoot` names a node with no parent.
	/// - `Delete` names a node that has no parent and is not the root. Its children are let go,
	///   so a host detaches them from the view it drops.
	/// - `ScrollTo` names a node that scrolls.
	///
	/// And at the end of the batch every node is the root or has a parent.
	///
	/// # Errors
	///
	/// Fails at the first op that breaks a rule, or at the end of the batch if a node is left
	/// outside the tree. Ops before the failure stay applied, so the tree must not be used again.
	///
	/// # Panics
	///
	/// May panic if an earlier call failed.
	pub fn apply(&mut self, batch: &Batch<'_>) -> Result<(), ApplyError> {
		for op in batch.ops() {
			match op {
				Op::Create { node, kind } => self.create(node, kind)?,
				Op::Delete { node } => self.delete(node)?,
				Op::SetProps { node, props } => self.set_props(node, props)?,
				Op::SetChildren { node, children } => self.set_children(node, children)?,
				Op::SetRoot { node } => self.set_root(node)?,
				Op::Focus { node } => {
					self.nodes.get(node)?;
				}
				Op::ScrollTo { node, .. } => {
					let kind = self.nodes.get(node)?.kind;
					if !kind.scrolls() {
						return Err(ApplyError::NotAScroll { node, kind });
					}
				}
			}
		}
		for node in self.displaced.drain(..) {
			if self.root != Some(node)
				&& let Some(Node { parent: None, .. }) = self.nodes.slot(node)
			{
				return Err(ApplyError::Detached { node });
			}
		}
		Ok(())
	}

	/// Lays the tree out in `available` pixels. An axis with `None` is unbounded, and the tree
	/// takes the size of its content along it.
	///
	/// `measure` is called for each text node whose layout is out of date, often more than once
	/// with different constraints. It returns the size of the node's content in pixels, without
	/// the node's padding.
	///
	/// # Panics
	///
	/// May panic if an earlier [`apply`](Self::apply) failed.
	pub fn compute(
		&mut self, available: Size<Option<f32>>,
		mut measure: impl FnMut(NodeId, Size<Constraint>) -> Size<f32>,
	) {
		let Some(root) = self.root else {
			return;
		};
		let root = self.nodes.live(root).taffy;
		let available_space = |length: Option<f32>| {
			length.map_or(AvailableSpace::MaxContent, AvailableSpace::Definite)
		};
		let available = taffy::Size {
			width: available_space(available.width),
			height: available_space(available.height),
		};
		self.taffy
			.compute_layout_with_measure(root, available, |inputs, _, node, style| {
				taffy::compute_leaf_layout(
					inputs,
					style,
					|_, _| 0.,
					|_, space| {
						let Some(&mut node) = node else {
							return taffy::Size::ZERO;
						};
						let constraints = Size {
							width: constraint(space.width),
							height: constraint(space.height),
						};
						let Size { width, height } = measure(node, constraints);
						taffy::Size { width, height }
					},
				)
			})
			.expect("the root is a node of the taffy tree");
	}

	/// The frame of every node as of the last [`compute`](Self::compute), in id order.
	///
	/// A node inside a `Display::None` subtree has an empty frame.
	///
	/// # Panics
	///
	/// May panic if an earlier [`apply`](Self::apply) failed.
	pub fn frames(&self) -> impl Iterator<Item = (NodeId, Frame)> {
		self.nodes.iter().map(|(id, node)| {
			let layout = self.layout(node);
			let frame = Frame {
				x: layout.location.x,
				y: layout.location.y,
				width: layout.size.width,
				height: layout.size.height,
			};
			(id, frame)
		})
	}

	/// The size of what each node that scrolls has to show, as of the last
	/// [`compute`](Self::compute), in id order: from the node's top left corner to the far edges
	/// of its children, and its padding past them. The node scrolls by what that is larger than
	/// its frame.
	///
	/// # Panics
	///
	/// May panic if an earlier [`apply`](Self::apply) failed.
	pub fn content_sizes(&self) -> impl Iterator<Item = (NodeId, Size<f32>)> {
		let scrolling = self.nodes.iter().filter(|(_, node)| node.kind.scrolls());
		scrolling.map(|(id, node)| {
			let (mut right, mut bottom) = (0_f32, 0_f32);
			for &child in &node.children {
				let child = self.layout(self.nodes.live(child));
				right = right.max(child.location.x + child.size.width);
				bottom = bottom.max(child.location.y + child.size.height);
			}
			let padding = self.layout(node).padding;
			let size = Size {
				width: right + padding.right,
				height: bottom + padding.bottom,
			};
			(id, size)
		})
	}

	fn layout(&self, node: &Node) -> &taffy::Layout {
		self.taffy
			.layout(node.taffy)
			.expect("a live node has a taffy node")
	}

	fn create(&mut self, id: NodeId, kind: NodeKind) -> Result<(), ApplyError> {
		let slots = &mut self.nodes.0;
		let index = slot_index(id);
		if index > slots.len() {
			return Err(ApplyError::SparseId { node: id });
		}
		if index == slots.len() {
			slots.push(None);
		}
		if slots[index].is_some() {
			return Err(ApplyError::Exists { node: id });
		}
		let mut style = self.default_style.clone();
		let taffy = match kind {
			NodeKind::Container => self.taffy.new_leaf(style),
			// The context marks the node as one the host measures.
			NodeKind::Text => self.taffy.new_leaf_with_context(style, id),
			// A node is no smaller than its children along an axis unless it scrolls them there.
			NodeKind::ScrollX => {
				style.overflow.x = Overflow::Scroll;
				self.taffy.new_leaf(style)
			}
			NodeKind::ScrollY => {
				style.overflow.y = Overflow::Scroll;
				self.taffy.new_leaf(style)
			}
		};
		slots[index] = Some(Node {
			kind,
			taffy: taffy.expect("taffy creates a leaf without failing"),
			parent: None,
			children: Vec::new(),
		});
		self.displaced.push(id);
		Ok(())
	}

	fn delete(&mut self, id: NodeId) -> Result<(), ApplyError> {
		let slot = self.nodes.0.get_mut(slot_index(id));
		let node = slot
			.and_then(Option::take)
			.ok_or(ApplyError::Missing { node: id })?;
		if node.parent.is_some() || self.root == Some(id) {
			return Err(ApplyError::DeletedInUse { node: id });
		}
		for &child in &node.children {
			self.nodes.live_mut(child).parent = None;
		}
		self.displaced.extend(node.children);
		self.taffy
			.remove(node.taffy)
			.expect("a live node has a taffy node");
		Ok(())
	}

	fn set_props(&mut self, id: NodeId, props: Props<'_>) -> Result<(), ApplyError> {
		let taffy = self.nodes.get(id)?.taffy;
		let mut style = self
			.taffy
			.style(taffy)
			.expect("a live node has a taffy node")
			.clone();
		let (mut style_changed, mut content_changed) = (false, false);
		for change in props {
			let prop = match change {
				PropChange::Set(prop) => prop,
				PropChange::Reset(prop) => prop.default_value(),
			};
			match style::apply(&mut style, prop, self.density) {
				Effect::None => {}
				Effect::Style => style_changed = true,
				Effect::Content => content_changed = true,
			}
		}
		if style_changed {
			self.taffy.set_style(taffy, style)
		} else if content_changed {
			self.taffy.mark_dirty(taffy)
		} else {
			Ok(())
		}
		.expect("a live node has a taffy node");
		Ok(())
	}

	fn set_children(&mut self, id: NodeId, children: Children<'_>) -> Result<(), ApplyError> {
		let Self {
			taffy,
			nodes,
			root,
			displaced,
			taffy_children,
			..
		} = self;
		let parent = nodes.get_mut(id)?;
		if parent.kind == NodeKind::Text {
			return Err(ApplyError::NotAContainer {
				node: id,
				kind: parent.kind,
			});
		}
		let taffy_parent = parent.taffy;
		// The node's child list is empty while the new one is built in the old one's buffer.
		// Nothing reads it meanwhile: the loops below only follow parent links.
		let mut list = mem::take(&mut parent.children);
		for &child in &list {
			nodes.live_mut(child).parent = None;
		}
		displaced.append(&mut list);

		// A child cannot have a parent, so the only node above `id` that could be named as a
		// child is the one at the top.
		let mut top = id;
		while let Some(above) = nodes.live(top).parent {
			top = above;
		}
		taffy_children.clear();
		for child in children {
			let node = nodes.get_mut(child)?;
			if child == top {
				return Err(ApplyError::Cycle { parent: id, child });
			}
			if node.parent.is_some() {
				return Err(ApplyError::ChildHasParent { parent: id, child });
			}
			if *root == Some(child) {
				return Err(ApplyError::ChildIsRoot { parent: id, child });
			}
			node.parent = Some(id);
			taffy_children.push(node.taffy);
			list.push(child);
		}
		nodes.live_mut(id).children = list;
		taffy
			.set_children(taffy_parent, taffy_children)
			.expect("live nodes have taffy nodes");
		Ok(())
	}

	fn set_root(&mut self, id: NodeId) -> Result<(), ApplyError> {
		if self.nodes.get(id)?.parent.is_some() {
			return Err(ApplyError::RootHasParent { node: id });
		}
		self.displaced.extend(self.root.replace(id));
		Ok(())
	}
}

impl Nodes {
	/// Every node, in id order.
	fn iter(&self) -> impl Iterator<Item = (NodeId, &Node)> {
		let slots = self.0.iter().enumerate();
		slots.filter_map(|(index, node)| {
			let id = u32::try_from(index).expect("slots are indexed by `NodeId`, a `u32`");
			Some((NodeId(id), node.as_ref()?))
		})
	}

	fn slot(&self, id: NodeId) -> Option<&Node> {
		self.0.get(slot_index(id))?.as_ref()
	}

	/// The node an op names.
	fn get(&self, id: NodeId) -> Result<&Node, ApplyError> {
		self.slot(id).ok_or(ApplyError::Missing { node: id })
	}

	fn get_mut(&mut self, id: NodeId) -> Result<&mut Node, ApplyError> {
		let slot = self.0.get_mut(slot_index(id)).and_then(Option::as_mut);
		slot.ok_or(ApplyError::Missing { node: id })
	}

	/// A node the tree itself links to.
	fn live(&self, id: NodeId) -> &Node {
		self.slot(id)
			.expect("the tree links only to nodes that exist")
	}

	fn live_mut(&mut self, id: NodeId) -> &mut Node {
		self.0[slot_index(id)]
			.as_mut()
			.expect("the tree links only to nodes that exist")
	}
}

fn slot_index(id: NodeId) -> usize {
	usize::try_from(id.0).expect("a `u32` fits in `usize` on every supported target")
}

/// `compute_leaf_layout` has already set a length taffy knows as the space available, and taken
/// the node's padding off.
fn constraint(space: AvailableSpace) -> Constraint {
	match space {
		AvailableSpace::Definite(length) => Constraint::AtMost(length.max(0.)),
		AvailableSpace::MinContent => Constraint::MinContent,
		AvailableSpace::MaxContent => Constraint::MaxContent,
	}
}
