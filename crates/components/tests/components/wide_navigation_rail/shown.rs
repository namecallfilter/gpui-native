//! A window that shows a wide navigation rail, and lays it out as the host does, with each bound
//! prop at what its value gives at any number.

use std::cell::Cell;
use std::collections::HashMap;
use std::rc::Rc;

use gpui::native::{Environment, NodeId, Role, Settled, TestApp};
use gpui::prelude::*;
use gpui::{App, bounds, div, point, px, size};
use gpui_native_components::WideNavigationRail;
use gpui_native_layout::{Constraint, LayoutTree, Size};
use gpui_native_wire::{Batch, Mapping, Op, Prop, PropChange, PropId, Timing, ValueId};

use crate::support::{self, Icons, Stops, shown_at};

/// The size of the window, in dp, unless a test narrows it.
const WINDOW: (f32, f32) = (600., 800.);

/// Where something is, as `[x, y, width, height]` in the window.
pub(super) type Frame = [f32; 4];

/// A window that shows a rail, expanded or not as `expanded` is, the batches it has sent the host,
/// and the size that the host lays out each label's text.
pub(super) struct Shown {
	pub(super) app: TestApp,
	pub(super) batches: Vec<Vec<u8>>,
	expanded: Rc<Cell<bool>>,
	pub(super) text: (f32, f32),
	/// The width of the window, in dp.
	width: f32,
}

/// The nodes of an item that move as its rail does.
pub(super) struct Item {
	pub(super) tab: NodeId,
	pub(super) pill: NodeId,
	pub(super) icon: NodeId,
	pub(super) under: NodeId,
	pub(super) beside: NodeId,
}

impl Shown {
	/// Shows the rails that `build` makes, `expanded` or not, in a window 600 by 800 dp, where the
	/// host lays out each label's text `text` dp wide and tall.
	pub(super) fn new<E: IntoElement>(
		build: impl Fn(bool) -> E + 'static, expanded: bool, text: (f32, f32),
	) -> Self {
		let mut app = TestApp::with_assets(Icons);
		let shared = Rc::new(Cell::new(expanded));
		support::open(&mut app, {
			let expanded = Rc::clone(&shared);
			move || {
				div()
					.h(px(WINDOW.1))
					.child(build(expanded.get()))
					.into_any_element()
			}
		});
		app.environment_changed(Environment {
			viewport_size: size(px(WINDOW.0), px(WINDOW.1)),
			..Environment::default()
		});
		let batches = app.take_batches();
		Self {
			app,
			batches,
			expanded: shared,
			text,
			width: WINDOW.0,
		}
	}

	/// Has the host make the window `width` dp wide.
	pub(super) fn narrow(&mut self, width: f32) {
		self.width = width;
		self.app.environment_changed(Environment {
			viewport_size: size(px(width), px(WINDOW.1)),
			..Environment::default()
		});
		self.batches.extend(self.app.take_batches());
	}

	/// Shows what [`new`](Self::new) does, once the host has laid out the rail's labels.
	pub(super) fn laid_out(
		build: impl Fn(bool) -> WideNavigationRail + 'static, expanded: bool, text: (f32, f32),
	) -> Self {
		let mut shown = Self::new(build, expanded, text);
		shown.report();
		shown
	}

	/// Has the host tell the app the frame of each node that listens for it, as the host lays the
	/// window out now.
	pub(super) fn report(&mut self) {
		let listening = self.listening();
		self.report_nodes(&listening);
	}

	/// The nodes that listen for their frames, in the order they were made.
	pub(super) fn listening(&self) -> Vec<NodeId> {
		let mut listening: Vec<NodeId> = self
			.props()
			.into_iter()
			.filter(|(_, props)| props.contains(&Prop::ReportsLayout(true)))
			.map(|(node, _)| node)
			.collect();
		listening.sort();
		listening
	}

	/// Has the host tell the app the frames of `nodes`, as it lays the window out now.
	pub(super) fn report_nodes(&mut self, nodes: &[NodeId]) {
		let at = if self.expanded.get() { 1. } else { 0. };
		let layout = self.layout(at);
		for &node in nodes {
			let [x, y, width, height] = layout[&node];
			self.app.laid_out(
				node,
				bounds(point(px(x), px(y)), size(px(width), px(height))),
			);
		}
		self.batches.extend(self.app.take_batches());
	}

	/// Shows the rail `expanded` or not.
	pub(super) fn set_expanded(&mut self, expanded: bool) {
		self.expanded.set(expanded);
		self.app.update(App::refresh_windows);
		self.batches.extend(self.app.take_batches());
	}

	/// Has the host tell the app that the rail's value got where it last moved it.
	pub(super) fn settle(&mut self) {
		let (value, token, target, _) = self.animation();
		self.app
			.value_settled(value, token, Settled::Completed(target));
		self.batches.extend(self.app.take_batches());
	}

	/// Each op of the batches, in order.
	pub(super) fn ops(&self) -> impl Iterator<Item = Op<'_>> {
		self.batches.iter().flat_map(|bytes| {
			Batch::parse(bytes)
				.expect("the engine writes well-formed batches")
				.ops()
		})
	}

	/// The props that the batches set each node, the last of each kind.
	pub(super) fn props(&self) -> HashMap<NodeId, Vec<Prop<'_>>> {
		let mut nodes: HashMap<NodeId, Vec<Prop<'_>>> = HashMap::new();
		for op in self.ops() {
			if let Op::SetProps { node, props } = op {
				let set = nodes.entry(node).or_default();
				for change in props {
					match change {
						PropChange::Set(prop) => {
							set.retain(|kept| kept.id() != prop.id());
							set.push(prop);
						}
						PropChange::Reset(prop) => set.retain(|kept| kept.id() != prop),
						PropChange::Bind(_) => {}
					}
				}
			}
		}
		nodes
	}

	/// The value and the stops of each prop that is bound now, by node and prop.
	pub(super) fn bound(&self) -> HashMap<(NodeId, PropId), (ValueId, Stops<'_>)> {
		let mut bound = HashMap::new();
		for op in self.ops() {
			if let Op::SetProps { node, props } = op {
				for change in props {
					match change {
						PropChange::Bind(binding) => {
							let Mapping::Stops(stops) = binding.mapping else {
								panic!("a rail binds props to stops: {binding:?}");
							};
							bound.insert(
								(node, stops.prop()),
								(binding.value, stops.iter().collect()),
							);
						}
						PropChange::Set(prop) => {
							bound.remove(&(node, prop.id()));
						}
						PropChange::Reset(prop) => {
							bound.remove(&(node, prop));
						}
					}
				}
			}
		}
		bound
	}

	/// The value that the rail last had the host move, the token of the move, where it moves the
	/// value to and how.
	pub(super) fn animation(&self) -> (ValueId, u32, f32, Timing) {
		self.ops()
			.filter_map(|op| match op {
				Op::AnimateValue {
					value,
					token,
					target,
					timing,
				} => Some((value, token, target, timing)),
				_ => None,
			})
			.last()
			.expect("the rail has moved its value")
	}

	/// Whether the app has the host tell it of each step of a value.
	pub(super) fn observes(&self) -> bool {
		self.ops()
			.filter_map(|op| match op {
				Op::ObserveValue { observed, .. } => Some(observed),
				_ => None,
			})
			.last()
			.unwrap_or(false)
	}

	/// The frame of each node, in the node it is in, as the host lays the window out with each
	/// bound prop at what its value gives at `at`.
	pub(super) fn layout(&self, at: f32) -> HashMap<NodeId, Frame> {
		let mut tree = LayoutTree::new(1.);
		for bytes in &self.batches {
			let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
			tree.apply(&batch)
				.expect("the engine sends a well-formed tree");
		}
		for ((node, _), (_, stops)) in self.bound() {
			tree.show(node, shown_at(&stops, at));
		}
		let screen = Size {
			width: Some(self.width),
			height: Some(WINDOW.1),
		};
		let (width, height) = self.text;
		tree.compute(screen, |_, room| wrapped(width, height, room.width));
		tree.frames()
			.map(|(node, frame)| (node, [frame.x, frame.y, frame.width, frame.height]))
			.collect()
	}

	/// Where each node is in the window, as the host lays it out with each bound prop at what its
	/// value gives at `at`.
	pub(super) fn frames(&self, at: f32) -> HashMap<NodeId, Frame> {
		let layout = self.layout(at);
		let mut parents = HashMap::new();
		for (parent, children) in support::children(self.ops()) {
			for child in children {
				parents.insert(child, parent);
			}
		}
		layout
			.iter()
			.map(|(&node, &frame)| {
				let mut frame = frame;
				let mut next = parents.get(&node);
				while let Some(parent) = next {
					frame[0] += layout[parent][0];
					frame[1] += layout[parent][1];
					next = parents.get(parent);
				}
				(node, frame)
			})
			.collect()
	}

	/// The rail's node, and its items' nodes in order.
	pub(super) fn nodes(&self) -> (NodeId, Vec<Item>) {
		let children = support::children(self.ops());
		let mut tabs: Vec<NodeId> = self
			.props()
			.into_iter()
			.filter(|(_, props)| props.contains(&Prop::AccessibilityRole(Some(Role::Tab))))
			.map(|(node, _)| node)
			.collect();
		tabs.sort();
		let parent = |node: NodeId| {
			children
				.iter()
				.find(|(_, children)| children.contains(&node))
				.map(|(parent, _)| *parent)
				.expect("the node is in the window")
		};
		let rail = parent(parent(tabs[0]));
		let first = |node: NodeId| children[&node][0];
		let items = tabs
			.into_iter()
			.map(|tab| {
				let [indicator, icon, under, beside, _ripple] = children[&first(tab)][..] else {
					panic!("an item's content is its indicator, icon, labels and ripple");
				};
				Item {
					tab,
					pill: first(first(indicator)),
					icon: first(icon),
					under: first(under),
					beside: first(beside),
				}
			})
			.collect();
		(rail, items)
	}

	/// Where the rail is, then each of its items, its indicator, its icon and its label under its
	/// icon before halfway and beside it after, with each bound prop at what its value gives at
	/// `at`.
	pub(super) fn drawn(&self, at: f32) -> Vec<Frame> {
		let frames = self.frames(at);
		let (rail, items) = self.nodes();
		let mut drawn = vec![frames[&rail]];
		for item in items {
			let label = if at < 0.5 { item.under } else { item.beside };
			drawn.extend([item.tab, item.pill, item.icon, label].map(|node| frames[&node]));
		}
		drawn
	}
}

/// The size of a text that is `width` by `height` dp on one line, which breaks into two lines in
/// less room than that, and in two halves for its least width.
fn wrapped(width: f32, height: f32, room: Constraint) -> Size<f32> {
	let room = match room {
		Constraint::Exactly(room) | Constraint::AtMost(room) => room,
		Constraint::MinContent => width / 2.,
		Constraint::MaxContent => width,
	};
	if room >= width {
		Size { width, height }
	} else {
		Size {
			width: room.max(width / 2.),
			height: 2. * height,
		}
	}
}
