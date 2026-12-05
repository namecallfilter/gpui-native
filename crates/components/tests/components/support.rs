//! A window that shows one component in Material's baseline colors, and what it sends the host.

use std::borrow::Cow;
use std::collections::HashMap;

use gpui::native::{NodeId, TestApp};
use gpui::prelude::*;
use gpui::{AnyElement, AssetSource, Result, SharedString, Window, WindowOptions, div};
use gpui_native_components::{ColorScheme, Colors, Theme};
use gpui_native_layout::{Frame, LayoutTree, Size};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

/// Renders what `build` returns, in a root that is laid out as an app's would be.
struct Screen {
	build: Box<dyn Fn() -> AnyElement>,
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div().flex().flex_col().items_start().child((self.build)())
	}
}

/// Opens a window that shows what `build` returns, with Material's baseline light and dark schemes
/// the theme's colors.
pub fn open(app: &mut TestApp, build: impl Fn() -> AnyElement + 'static) {
	app.update(|cx| {
		let colors = Colors::custom(ColorScheme::light(), ColorScheme::dark());
		Theme::set(
			Theme {
				colors,
				..Theme::default()
			},
			cx,
		);
		cx.open_window(WindowOptions::default(), |_, cx| {
			cx.new(|_| Screen {
				build: Box::new(build),
			})
		})
		.expect("the app has no window yet");
	});
}

/// The ops of the batches submitted since the last call, as text.
pub fn ops(app: &mut TestApp) -> Vec<String> {
	let ops = |bytes: &Vec<u8>| -> Vec<String> {
		let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
		batch.ops().map(|op| format!("{op:?}")).collect()
	};
	app.take_batches().iter().flat_map(ops).collect()
}

/// The props that `bytes` sets each node, by node.
pub fn props(bytes: &[u8]) -> HashMap<NodeId, Vec<Prop<'_>>> {
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let mut nodes = HashMap::new();
	for op in batch.ops() {
		if let Op::SetProps { node, props } = op {
			let set = props.filter_map(|change| match change {
				PropChange::Set(prop) => Some(prop),
				_ => None,
			});
			nodes.insert(node, set.collect());
		}
	}
	nodes
}

/// The one batch submitted since the last call.
pub fn batch(app: &mut TestApp) -> Vec<u8> {
	let mut batches = app.take_batches();
	assert_eq!(batches.len(), 1, "expected one batch");
	batches.remove(0)
}

/// The frames of the box that each component takes up, of what it draws and of what is in that,
/// in that order, where every text is `text_width` dp wide and 20 dp tall.
pub fn frames(bytes: &[u8], text_width: f32) -> Vec<[f32; 4]> {
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let mut tree = LayoutTree::new(1.);
	tree.apply(&batch)
		.expect("the engine sends a well-formed tree");
	let screen = Size {
		width: Some(400.),
		height: Some(800.),
	};
	tree.compute(screen, |_, _| Size {
		width: text_width,
		height: 20.,
	});
	let mut frames: Vec<(NodeId, Frame)> = tree.frames().collect();
	frames.sort_by_key(|(node, _)| *node);
	let frame = |(_, frame): (NodeId, Frame)| [frame.x, frame.y, frame.width, frame.height];
	frames.into_iter().skip(1).map(frame).collect()
}

/// An icon 24 dp square with nothing in it.
pub const ADD: &str = r#"<svg xmlns="http://www.w3.org/2000/svg" width="24" height="24"/>"#;

/// An app's assets, which are one icon.
pub struct Icons;

impl AssetSource for Icons {
	fn load(&self, path: &str) -> Result<Option<Cow<'static, [u8]>>> {
		Ok((path == "add.svg").then_some(Cow::Borrowed(ADD.as_bytes())))
	}

	fn list(&self, _path: &str) -> Result<Vec<SharedString>> {
		Ok(vec![])
	}
}
