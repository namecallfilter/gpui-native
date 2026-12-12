use std::collections::HashMap;
use std::fmt::{self, Write};

use gpui_native_layout::{Constraint, Frame, LayoutTree, Size};
use gpui_native_wire::{Batch, NodeId, NodeKind, Op, PropChange, PropId};

use crate::look::Look;

/// What the app sent its host: the tree of nodes, laid out as the host lays it out, with what
/// each node draws.
pub(crate) struct Scene {
	tree: LayoutTree,
	nodes: HashMap<NodeId, Node>,
	root: Option<NodeId>,
}

struct Node {
	kind: NodeKind,
	children: Vec<NodeId>,
	look: Look,
}

impl Default for Scene {
	fn default() -> Self {
		Self {
			tree: LayoutTree::new(1.),
			nodes: HashMap::new(),
			root: None,
		}
	}
}

impl Scene {
	/// Applies every op of `batch`, as a host applies them to its views.
	///
	/// # Panics
	///
	/// Panics if the batch breaks a rule of [`LayoutTree::apply`].
	pub(crate) fn apply(&mut self, batch: &Batch<'_>) {
		self.tree
			.apply(batch)
			.expect("the engine sends a well-formed tree");
		for op in batch.ops() {
			match op {
				Op::Create { node, kind } => {
					let created = Node {
						kind,
						children: Vec::new(),
						look: Look::default(),
					};
					self.nodes.insert(node, created);
				}
				Op::Delete { node } => {
					self.nodes.remove(&node);
				}
				Op::SetProps { node, props } => {
					let look = &mut self.node_mut(node).look;
					for change in props {
						match change {
							PropChange::Set(prop) => look.set(prop),
							PropChange::Reset(id) => look.set(id.default_value()),
							PropChange::Bind(_) => {}
						}
					}
				}
				Op::SetChildren { node, children } => {
					self.node_mut(node).children = children.collect();
				}
				Op::SetRoot { node } => self.root = Some(node),
				_ => {}
			}
		}
	}

	/// Lays the tree out on `screen` and draws it as an SVG document as large as the screen.
	pub(crate) fn svg(&mut self, screen: Size<f32>) -> String {
		let frames = self.lay_out(screen);
		let mut svg = String::new();
		self.write_svg(screen, &frames, &mut svg)
			.expect("writing to a String does not fail");
		svg
	}

	/// Lays the tree out as a host does: each prop that stopped following a frame is shown at its
	/// own value first, and each that follows one at that frame's length after, which takes a
	/// second layout if the frame's length moved a width.
	fn lay_out(&mut self, screen: Size<f32>) -> HashMap<NodeId, Frame> {
		let Self { tree, nodes, .. } = self;
		let available = Size {
			width: Some(screen.width),
			height: Some(screen.height),
		};
		let mut shown = Vec::new();
		tree.unfollow_frame_lengths(|node, prop| shown.push((node, prop)));
		loop {
			for (node, prop) in shown.drain(..) {
				tree.show(node, prop);
			}
			tree.compute(available, |node, constraint| {
				measure(&nodes[&node], constraint)
			});
			tree.resolve_frame_lengths(|node, prop| shown.push((node, prop)));
			if shown.iter().all(|(_, prop)| prop.id() != PropId::Width) {
				break;
			}
		}
		tree.frames().collect()
	}

	fn write_svg(
		&self, screen: Size<f32>, frames: &HashMap<NodeId, Frame>, svg: &mut impl Write,
	) -> fmt::Result {
		let Size { width, height } = screen;
		write!(
			svg,
			r#"<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}" font-family="sans-serif">"#
		)?;
		if let Some(root) = self.root {
			self.draw(root, frames, svg)?;
		}
		writeln!(svg, "</svg>")
	}

	/// Draws `node` and the nodes in it, in its frame.
	fn draw(
		&self, node: NodeId, frames: &HashMap<NodeId, Frame>, svg: &mut impl Write,
	) -> fmt::Result {
		let Node {
			kind,
			children,
			look,
		} = &self.nodes[&node];
		if !look.is_drawn() || matches!(kind, NodeKind::Overlay) {
			return Ok(());
		}
		let frame = frames[&node];
		look.open(&frame, svg)?;
		if matches!(kind, NodeKind::Text) {
			look.draw_text(frame.width, svg)?;
		}
		for &child in children {
			self.draw(child, frames, svg)?;
		}
		look.close(&frame, svg)
	}

	fn node_mut(&mut self, node: NodeId) -> &mut Node {
		self.nodes
			.get_mut(&node)
			.expect("the engine names only nodes it created")
	}
}

/// The size of the content of `node`, which the layout measures: of its text, as
/// [`Look::lines`] breaks it at a whole number of pixels, as is the frame that it is drawn in.
fn measure(node: &Node, constraint: Size<Constraint>) -> Size<f32> {
	let wrap_width = match constraint.width {
		Constraint::Exactly(width) | Constraint::AtMost(width) => Some(width.floor()),
		Constraint::MinContent => Some(0.),
		Constraint::MaxContent => None,
	};
	let lines = node.look.lines(wrap_width);
	let width = match constraint.width {
		Constraint::Exactly(width) => width,
		Constraint::AtMost(_) | Constraint::MinContent | Constraint::MaxContent => {
			let widest = lines.iter().map(|line| node.look.width_of(line));
			widest.fold(0., f32::max).ceil()
		}
	};
	let height = match constraint.height {
		Constraint::Exactly(height) => height,
		Constraint::AtMost(_) | Constraint::MinContent | Constraint::MaxContent => {
			node.look.height_of(lines.len()).ceil()
		}
	};
	Size { width, height }
}
