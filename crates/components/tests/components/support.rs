//! A window that shows one component in Material's baseline colors, and what it sends the host.

use std::borrow::Cow;
use std::collections::HashMap;

use gpui::native::{Environment, NodeId, Role, TestApp};
use gpui::prelude::*;
use gpui::{AnyElement, AssetSource, Result, SharedString, Window, WindowOptions, div, px, size};
use gpui_native_components::{ColorScheme, Colors, Theme};
use gpui_native_layout::{Frame, Insets, LayoutTree, Size};
use gpui_native_wire::{Batch, Binding, Length, NodeKind, Op, Prop, PropChange};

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

/// What `build` returns sends the host when it is first shown.
pub fn shown<E: IntoElement>(build: impl Fn() -> E + 'static) -> Vec<u8> {
	let mut app = TestApp::new();
	open(&mut app, move || build().into_any_element());
	batch(&mut app)
}

/// The one node in `bytes` that accessibility services are told is a `role`, and its props.
pub fn with_role(bytes: &[u8], role: Role) -> (NodeId, Vec<Prop<'_>>) {
	let mut nodes = props(bytes)
		.into_iter()
		.filter(|(_, props)| props.contains(&Prop::AccessibilityRole(Some(role))));
	let node = nodes
		.next()
		.unwrap_or_else(|| panic!("no node is a {role:?}"));
	assert!(nodes.next().is_none(), "one node is a {role:?}");
	node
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

/// The nodes that `ops` last put in each node, in order, by node.
pub fn children<'a>(ops: impl IntoIterator<Item = Op<'a>>) -> HashMap<NodeId, Vec<NodeId>> {
	let mut nodes = HashMap::new();
	for op in ops {
		if let Op::SetChildren { node, children } = op {
			nodes.insert(node, children.collect());
		}
	}
	nodes
}

/// What `build` sends the host: the batch that adds it, and the one that draws its first canvas
/// once the host lays the canvas out `size` dp wide and tall.
pub fn sent<E: IntoElement>(
	build: impl Fn() -> E + 'static, size: (f32, f32),
) -> (Vec<u8>, Vec<u8>) {
	let mut app = TestApp::new();
	open(&mut app, move || build().into_any_element());
	let added = batch(&mut app);
	let parsed = Batch::parse(&added).expect("the engine writes well-formed batches");
	let mut canvases = parsed.ops().filter_map(|op| match op {
		Op::Create {
			node,
			kind: NodeKind::Canvas,
		} => Some(node),
		_ => None,
	});
	let canvas = canvases.next().expect("a node is a canvas");
	app.canvas_size(canvas, size.0, size.1);
	(added, batch(&mut app))
}

/// The props of the one node in `bytes` that is a progress indicator.
pub fn indicator(bytes: &[u8]) -> Vec<Prop<'_>> {
	let mut indicators = props(bytes)
		.into_values()
		.filter(|props| props.contains(&Prop::AccessibilityRole(Some(Role::ProgressIndicator))));
	let props = indicators.next().expect("a node is a progress indicator");
	assert!(
		indicators.next().is_none(),
		"one node is a progress indicator"
	);
	props
}

/// Asserts that `props` size a node `width` and `height` dp.
pub fn assert_sized(props: &[Prop<'_>], width: f32, height: f32) {
	for prop in [
		Prop::Width(Length::Dp(width)),
		Prop::Height(Length::Dp(height)),
	] {
		assert!(props.contains(&prop), "{prop:?} is not in {props:?}");
	}
}

/// The props that `bytes` binds to values, by node.
pub fn bindings(bytes: &[u8]) -> Vec<(NodeId, Binding<'_>)> {
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let mut bindings = Vec::new();
	for op in batch.ops() {
		if let Op::SetProps { node, props } = op {
			bindings.extend(props.filter_map(|change| match change {
				PropChange::Bind(binding) => Some((node, binding)),
				_ => None,
			}));
		}
	}
	bindings
}

/// The one batch submitted since the last call.
pub fn batch(app: &mut TestApp) -> Vec<u8> {
	let mut batches = app.take_batches();
	assert_eq!(batches.len(), 1, "expected one batch");
	batches.remove(0)
}

/// The frames of the box that each component takes up, of what it draws and of what is in that,
/// in that order, where every text is `text_width` dp wide and 20 dp tall, on a screen 400 dp wide
/// and 800 dp tall.
pub fn frames(bytes: &[u8], text_width: f32) -> Vec<[f32; 4]> {
	let screen = Environment {
		viewport_size: size(px(400.), px(800.)),
		..Environment::default()
	};
	frames_in(bytes, text_width, &screen)
}

/// The frames that [`frames`] gives, on a screen of the size of `environment`'s viewport, whose
/// edges its safe area covers.
pub fn frames_in(bytes: &[u8], text_width: f32, environment: &Environment) -> Vec<[f32; 4]> {
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let mut tree = LayoutTree::new(1.);
	tree.apply(&batch)
		.expect("the engine sends a well-formed tree");
	let safe_area = &environment.safe_area;
	tree.set_safe_area(Insets {
		top: safe_area.top.into(),
		right: safe_area.right.into(),
		bottom: safe_area.bottom.into(),
		left: safe_area.left.into(),
	});
	let screen = Size {
		width: Some(environment.viewport_size.width.into()),
		height: Some(environment.viewport_size.height.into()),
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
