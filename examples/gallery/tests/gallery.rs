//! The example builds against the crate the way an app does, and its type scale and its colors
//! reach the host.

use std::collections::HashMap;

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange, Rgba};

const BASELINE_BUTTON: NodeId = NodeId(2);
const SYSTEM_BUTTON: NodeId = NodeId(4);
/// The color of the gallery's text, Material's `on_surface`, which is the same in each light
/// scheme.
const ON_SURFACE: Prop<'_> = Prop::TextColor(Rgba(0x1d1b_20ff));
/// Material's baseline primary at tone 10.
const PRIMARY_10: Rgba = Rgba(0x2100_5dff);
/// Material's baseline primary at tone 30.
const PRIMARY_30: Rgba = Rgba(0x4f37_8bff);

/// The one batch submitted since the last call.
fn batch(app: &mut TestApp) -> Vec<u8> {
	let mut batches = app.take_batches();
	assert_eq!(batches.len(), 1, "expected one batch");
	batches.remove(0)
}

/// The props that each node in `bytes` is set, by node.
fn props(bytes: &[u8]) -> HashMap<NodeId, Vec<Prop<'_>>> {
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let mut nodes = HashMap::new();
	for op in batch.ops() {
		if let Op::SetProps { node, props } = op {
			let set = props.map(|change| match change {
				PropChange::Set(prop) => prop,
				PropChange::Reset(id) => panic!("the gallery resets no {id:?}"),
				PropChange::Bind(binding) => panic!("the gallery binds no {:?}", binding.prop()),
			});
			nodes.insert(node, set.collect());
		}
	}
	nodes
}

/// The text node that shows `text`, and the props it is set besides its words.
fn text<'bytes>(
	nodes: &HashMap<NodeId, Vec<Prop<'bytes>>>, text: &str,
) -> (NodeId, Vec<Prop<'bytes>>) {
	nodes
		.iter()
		.find_map(|(node, props)| match props.split_first() {
			Some((Prop::Text(shown), style)) if *shown == text => Some((*node, style.to_vec())),
			_ => None,
		})
		.unwrap_or_else(|| panic!("nothing shows {text}"))
}

#[test]
fn each_style_of_the_type_scale_reaches_its_text() {
	let mut app = TestApp::new();
	app.update(gallery::open)
		.expect("the app has no window yet");
	let bytes = batch(&mut app);
	let nodes = props(&bytes);

	// A text is sent a size in sp, and a line height and a letter spacing in times its size, where
	// they are not the host's own: 16 sp, the font's weight of 400 and no spacing.
	assert_eq!(text(&nodes, "display_large").1, [
		ON_SURFACE,
		Prop::TextSize(57.),
		Prop::LineHeight(64. / 57.),
		Prop::LetterSpacing(-0.2 / 57.),
	]);
	assert_eq!(text(&nodes, "display_medium").1, [
		ON_SURFACE,
		Prop::TextSize(45.),
		Prop::LineHeight(52. / 45.),
	]);
	assert_eq!(text(&nodes, "body_large").1, [
		ON_SURFACE,
		Prop::LineHeight(24. / 16.),
		Prop::LetterSpacing(0.5 / 16.),
	]);
	assert_eq!(text(&nodes, "label_small").1, [
		ON_SURFACE,
		Prop::TextSize(11.),
		Prop::FontWeight(500.),
		Prop::LineHeight(16. / 11.),
		Prop::LetterSpacing(0.5 / 11.),
	]);
	assert_eq!(text(&nodes, "title_medium_emphasized").1, [
		ON_SURFACE,
		Prop::FontWeight(700.),
		Prop::LineHeight(24. / 16.),
		Prop::LetterSpacing(0.15 / 16.),
	]);
}

#[test]
fn the_buttons_give_the_app_material_s_baseline_colors_or_the_system_s() {
	let mut app = TestApp::new();
	app.update(gallery::open)
		.expect("the app has no window yet");
	let bytes = batch(&mut app);
	// A swatch is the node before its name's.
	let (name, _) = text(&props(&bytes), "on_primary_container");
	let swatch = NodeId(name.0 - 1);
	// With no system palette, the system's colors are Material's expressive baseline, whose
	// `on_primary_container` is primary's tone 30 where the baseline's is its tone 10.
	assert!(props(&bytes)[&swatch].contains(&Prop::Background(PRIMARY_30)));

	app.click(BASELINE_BUTTON);
	let bytes = batch(&mut app);
	assert_eq!(props(&bytes)[&swatch], [Prop::Background(PRIMARY_10)]);

	app.click(SYSTEM_BUTTON);
	let bytes = batch(&mut app);
	assert_eq!(props(&bytes)[&swatch], [Prop::Background(PRIMARY_30)]);
}
