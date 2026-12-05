//! The example builds against the crate the way an app does, its row of sets shows the set chosen
//! in it, and its type scale and its colors reach the host.

use std::collections::HashMap;

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Command, DisplayList, Op, Paint, Prop, PropChange, Rgba, Segment};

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

/// The element whose one child is the first text made that shows `label`, in `bytes`, a batch that
/// makes both.
fn button(bytes: &[u8], label: &str) -> NodeId {
	parent(bytes, text(&props(bytes), label).0)
}

/// The node whose children `bytes` sets to ones that include `child`.
fn parent(bytes: &[u8], child: NodeId) -> NodeId {
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	batch
		.ops()
		.find_map(|op| match op {
			Op::SetChildren { node, mut children } => {
				children.any(|of| of == child).then_some(node)
			}
			_ => None,
		})
		.unwrap_or_else(|| panic!("{child:?} is in nothing"))
}

/// The first text node made that shows `text`, and the props it is set besides its words.
fn find_text<'bytes>(
	nodes: &HashMap<NodeId, Vec<Prop<'bytes>>>, text: &str,
) -> Option<(NodeId, Vec<Prop<'bytes>>)> {
	nodes
		.iter()
		.filter_map(|(node, props)| match props.split_first() {
			Some((Prop::Text(shown), style)) if *shown == text => Some((*node, style.to_vec())),
			_ => None,
		})
		.min_by_key(|(node, _)| node.0)
}

/// The first text node made that shows `text`, and the props it is set besides its words.
fn text<'bytes>(
	nodes: &HashMap<NodeId, Vec<Prop<'bytes>>>, text: &str,
) -> (NodeId, Vec<Prop<'bytes>>) {
	find_text(nodes, text).unwrap_or_else(|| panic!("nothing shows {text}"))
}

/// Whether a text in `bytes` shows `text`.
fn shows(bytes: &[u8], text: &str) -> bool {
	find_text(&props(bytes), text).is_some()
}

#[test]
fn choosing_a_set_in_the_row_shows_it_in_place_of_the_one_before() {
	let mut app = TestApp::new();
	app.update(gallery::open)
		.expect("the app has no window yet");
	let opened = batch(&mut app);
	assert!(shows(&opened, "on_primary") && !shows(&opened, "display_large"));

	app.click(button(&opened, "Type styles"));
	let bytes = batch(&mut app);
	assert!(shows(&bytes, "display_large"));
	let (swatch_name, _) = text(&props(&opened), "on_primary");
	let chosen = Batch::parse(&bytes).expect("the engine writes well-formed batches");
	assert!(
		chosen
			.ops()
			.any(|op| op == Op::Delete { node: swatch_name }),
		"the colors are gone once the type styles are chosen"
	);
	// The name is in its swatch's row, which is in the set's root, which is in the body.
	let body = parent(&opened, parent(&opened, parent(&opened, swatch_name)));
	assert!(
		chosen.ops().any(|op| op == Op::Delete { node: body }),
		"a set is shown in a body of its own, which scrolls from its top"
	);

	app.click(button(&opened, "Colors"));
	assert!(shows(&batch(&mut app), "on_primary"));
}

#[test]
fn each_style_of_the_type_scale_reaches_its_text() {
	let mut app = TestApp::new();
	app.update(gallery::open)
		.expect("the app has no window yet");
	let opened = batch(&mut app);
	app.click(button(&opened, "Type styles"));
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
	let opened = batch(&mut app);
	// A swatch is the node before its name's.
	let (name, _) = text(&props(&opened), "on_primary_container");
	let swatch = NodeId(name.0 - 1);
	// With no system palette, the system's colors are Material's expressive baseline, whose
	// `on_primary_container` is primary's tone 30 where the baseline's is its tone 10.
	assert!(props(&opened)[&swatch].contains(&Prop::Background(PRIMARY_30)));

	app.click(button(&opened, "Baseline colors"));
	let bytes = batch(&mut app);
	assert_eq!(props(&bytes)[&swatch], [Prop::Background(PRIMARY_10)]);

	app.click(button(&opened, "System colors"));
	let bytes = batch(&mut app);
	assert_eq!(props(&bytes)[&swatch], [Prop::Background(PRIMARY_30)]);
}

#[test]
fn each_material_shape_fills_its_canvas_along_its_longer_side_and_is_centered_along_the_other() {
	let mut app = TestApp::new();
	app.update(gallery::open)
		.expect("the app has no window yet");
	let opened = batch(&mut app);
	app.click(button(&opened, "Shapes"));
	let bytes = batch(&mut app);
	let nodes = props(&bytes);
	let lists: Vec<DisplayList<'_>> = nodes
		.values()
		.flatten()
		.filter_map(|prop| match prop {
			Prop::DisplayList(list) => Some(*list),
			_ => None,
		})
		.collect();
	assert_eq!(lists.len(), 35, "a canvas for each shape");
	let paints: Vec<Paint> = lists
		.iter()
		.map(|list| {
			assert_eq!((list.width(), list.height()), (56., 56.));
			let commands: Vec<Command<'_>> = list.commands().collect();
			let [
				Command::Fill {
					paint, segments, ..
				},
			] = commands[..]
			else {
				panic!("a shape is one fill: {commands:?}");
			};
			let segments: Vec<Segment> = segments.iter().collect();
			assert!(
				matches!(segments[..], [Segment::MoveTo { .. }, .., Segment::Close]),
				"an outline is one closed path: {segments:?}"
			);
			let points = segments.iter().flat_map(|segment| match *segment {
				Segment::MoveTo { x, y } => vec![(x, y)],
				Segment::CubicTo {
					control_a_x,
					control_a_y,
					control_b_x,
					control_b_y,
					x,
					y,
				} => vec![
					(control_a_x, control_a_y),
					(control_b_x, control_b_y),
					(x, y),
				],
				Segment::Close => vec![],
				other => panic!("an outline is cubics, not {other:?}"),
			});
			let (mut min, mut max) = ((f32::MAX, f32::MAX), (f32::MIN, f32::MIN));
			for (x, y) in points {
				min = (min.0.min(x), min.1.min(y));
				max = (max.0.max(x), max.1.max(y));
			}
			let (width, height) = (max.0 - min.0, max.1 - min.1);
			let near = |a: f32, b: f32| (a - b).abs() < 1e-3;
			assert!(
				near(width.max(height), 56.)
					&& near(min.0, 56. - max.0)
					&& near(min.1, 56. - max.1),
				"a shape spans {min:?} to {max:?}"
			);
			paint
		})
		.collect();
	assert!(
		paints.iter().all(|paint| *paint == paints[0]),
		"each shape is filled in the primary color: {paints:?}"
	);
}
