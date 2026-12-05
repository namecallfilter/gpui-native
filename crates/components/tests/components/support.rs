//! A window that shows one component in Material's baseline colors, and what it sends the host.

use std::collections::HashMap;

use gpui::native::{NodeId, TestApp};
use gpui::prelude::*;
use gpui::{AnyElement, Window, WindowOptions, div};
use gpui_native_components::{ColorScheme, Colors, Theme};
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
