//! The example's canvases are bound to their looping values, and a click on "Star" binds the
//! shape's canvas to new drawings, which end in the star, and binds nothing else.

use gpui::native::{NodeId, TestApp, ValueId};
use gpui_native_wire::{Batch, Mapping, Op, PropChange};

// The root is node 0, the ring's canvas node 1 and the shape's canvas node 2. The line that counts
// how often the app has woken follows, then the "Star" and "Block" buttons, each with its label.
const RING: NodeId = NodeId(1);
const SHAPE: NodeId = NodeId(2);
const STAR: NodeId = NodeId(4);

/// A canvas bound to a value in the batches submitted since the last call: its node, the value,
/// and the last list of its last interval.
fn bound(app: &mut TestApp) -> Vec<(NodeId, ValueId, String)> {
	let mut bound = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			let Op::SetProps { node, props } = op else {
				continue;
			};
			for change in props {
				if let PropChange::Bind(binding) = change
					&& let Mapping::Drawings(drawings) = binding.mapping
				{
					let last = drawings
						.intervals()
						.last()
						.expect("drawings have an interval");
					bound.push((node, binding.value, format!("{:?}", last.to)));
				}
			}
		}
	}
	bound
}

#[test]
fn each_canvas_is_bound_to_its_value_and_a_click_on_star_binds_the_shape_s_again() {
	let mut app = TestApp::new();
	app.update(morph::open).expect("the app has no window yet");
	let opened = bound(&mut app);
	let nodes: Vec<_> = opened
		.iter()
		.map(|&(node, value, _)| (node, value))
		.collect();
	assert_eq!(nodes, [(RING, ValueId(0)), (SHAPE, ValueId(1))]);
	let blue = "Solid(Rgba(0x0000ffff))";
	assert!(
		opened[1].2.contains(blue),
		"the shape ends in the blue triangle: {opened:#?}"
	);

	app.click(STAR);
	let starred = bound(&mut app);
	let gold = "Solid(Rgba(0xffcc00ff))";
	assert!(
		matches!(&starred[..], [(SHAPE, ValueId(1), last)] if last.contains(gold)),
		"only the shape is bound again, to drawings that end in the gold star: {starred:#?}"
	);
}
