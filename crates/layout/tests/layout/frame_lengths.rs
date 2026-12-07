//! A prop that follows another node's laid-out frame takes its length once both are laid out, and
//! a layout prop does so only where its length cannot move that frame.

use gpui_native_layout::{ApplyError, LayoutTree};
use gpui_native_wire::{
	BatchWriter, DefiniteLength, Display, FrameId, FrameLength, FrameLengthsBuf, FrameQuantity,
	Length, NodeId, NodeKind, Position, Prop, PropId,
};

use crate::support::{SCREEN, apply, children, frames, no_text, set, try_apply};

const TAB: FrameId = FrameId(7);

/// A flex row, at 2 pixels to the dp, of the containers 1 and 2, 60 and 100 dp wide and 20 dp
/// tall, with 2 tracking [`TAB`], and then the container 3, 3 dp tall, which is absolutely
/// positioned if it is `out_of_flow`.
fn tabs(out_of_flow: bool) -> LayoutTree {
	let mut tree = LayoutTree::new(2.);
	apply(&mut tree, |writer| {
		for node in 0..4 {
			writer.create(NodeId(node), NodeKind::Container);
		}
		set(writer, 0, [Prop::Display(Display::Flex)]);
		for (node, width) in [(1, 60.), (2, 100.)] {
			set(writer, node, [
				Prop::Width(Length::Dp(width)),
				Prop::Height(Length::Dp(20.)),
			]);
		}
		set(writer, 2, [Prop::TrackedFrame(Some(TAB))]);
		set(writer, 3, [Prop::Height(Length::Dp(3.))]);
		if out_of_flow {
			set(writer, 3, [Prop::Position(Position::Absolute)]);
		}
		children(writer, 0, [1, 2, 3]);
		writer.set_root(NodeId(0));
	});
	tree
}

/// `quantity` of the frame of [`TAB`], for `prop`.
fn of_tab(prop: PropId, quantity: FrameQuantity) -> FrameLength {
	FrameLength {
		prop,
		frame: TAB,
		quantity,
		scale: 1.,
		offset: 0.,
	}
}

fn follow<const N: usize>(writer: &mut BatchWriter, node: u32, lengths: [FrameLength; N]) {
	let mut buf = FrameLengthsBuf::default();
	for length in &lengths {
		buf.push(length);
	}
	set(writer, node, [Prop::FrameLengths(buf.as_records())]);
}

/// Lays `tree` out and resolves its frame lengths.
fn resolved(tree: &mut LayoutTree) -> Vec<(u32, Prop<'static>)> {
	tree.compute(SCREEN, no_text);
	let mut shown = Vec::new();
	tree.resolve_frame_lengths(|node, prop| shown.push((node.0, prop)));
	shown
}

#[test]
fn a_prop_takes_its_length_in_dp_from_the_frame_that_its_id_names() {
	let mut tree = tabs(true);
	apply(&mut tree, |writer| {
		set(writer, 3, [Prop::InsetLeft(Length::Dp(30.))]);
		let gap = FrameLength {
			scale: 0.75,
			offset: 8.,
			..of_tab(PropId::BorderGapLength, FrameQuantity::Width)
		};
		follow(writer, 3, [
			of_tab(PropId::Width, FrameQuantity::Width),
			of_tab(PropId::TranslateX, FrameQuantity::Left),
			gap,
		]);
	});
	assert_eq!(resolved(&mut tree), [
		(3, Prop::Width(Length::Dp(100.))),
		// From where the container is laid out, 30 dp in.
		(3, Prop::TranslateX(DefiniteLength::Dp(30.))),
		(3, Prop::BorderGapLength(83.)),
	]);
	assert_eq!(resolved(&mut tree), [], "nothing changed");
}

#[test]
fn a_width_shown_at_once_is_laid_out_again_and_moves_no_frame_that_is_followed() {
	let mut tree = tabs(true);
	apply(&mut tree, |writer| {
		follow(writer, 3, [of_tab(PropId::Width, FrameQuantity::Width)]);
	});
	let shown = resolved(&mut tree);
	let first = frames(&tree);
	for (node, prop) in shown {
		tree.show(NodeId(node), prop);
	}
	let again = resolved(&mut tree);
	let second = frames(&tree);
	assert_eq!(second[..3], first[..3]);
	assert_eq!(second[3], [0., 0., 200., 6.]);
	assert_eq!(again, [], "the second layout resolves the same length");
}

#[test]
fn a_width_in_flow_shows_its_own_and_a_drawn_length_follows_anyway() {
	let mut tree = tabs(false);
	apply(&mut tree, |writer| {
		follow(writer, 3, [
			of_tab(PropId::Width, FrameQuantity::Width),
			of_tab(PropId::TranslateX, FrameQuantity::Left),
		]);
	});
	// The container is laid out after both tabs, 160 dp in.
	assert_eq!(resolved(&mut tree), [(
		3,
		Prop::TranslateX(DefiniteLength::Dp(-100.))
	)]);
}

/// The width of the frame that `frame` names.
fn width_of(frame: FrameId) -> FrameLength {
	FrameLength {
		frame,
		..of_tab(PropId::Width, FrameQuantity::Width)
	}
}

#[test]
fn a_width_shows_its_own_where_the_node_out_of_flow_holds_the_frame() {
	let mut tree = tabs(true);
	// 4 and 5 are in the container 3, which is out of flow, and 5 follows the frame of 4.
	apply(&mut tree, |writer| {
		for node in [4, 5] {
			writer.create(NodeId(node), NodeKind::Container);
		}
		set(writer, 4, [
			Prop::Width(Length::Dp(10.)),
			Prop::TrackedFrame(Some(FrameId(8))),
		]);
		follow(writer, 5, [width_of(FrameId(8))]);
		children(writer, 3, [4, 5]);
	});
	assert_eq!(resolved(&mut tree), []);
}

#[test]
fn a_width_shows_its_own_where_it_follows_its_own_frame_or_one_around_it() {
	let mut tree = tabs(true);
	apply(&mut tree, |writer| {
		set(writer, 3, [Prop::TrackedFrame(Some(FrameId(8)))]);
		follow(writer, 3, [width_of(FrameId(8))]);
	});
	assert_eq!(resolved(&mut tree), []);
	apply(&mut tree, |writer| {
		set(writer, 0, [Prop::TrackedFrame(Some(FrameId(9)))]);
		follow(writer, 3, [width_of(FrameId(9))]);
	});
	assert_eq!(resolved(&mut tree), []);
}

#[test]
fn a_prop_shows_its_own_where_the_frame_is_laid_out_apart_from_it() {
	let mut tree = tabs(true);
	apply(&mut tree, |writer| {
		writer.create(NodeId(4), NodeKind::Overlay);
		follow(writer, 4, [of_tab(PropId::TranslateX, FrameQuantity::Left)]);
		children(writer, 0, [1, 2, 3, 4]);
	});
	assert_eq!(resolved(&mut tree), []);
}

#[test]
fn of_two_nodes_that_track_one_id_the_last_in_tree_order_is_followed() {
	let mut tree = tabs(true);
	// 4, 30 dp wide, is in the tab 1, so it comes before the tab 2 in tree order, though it is laid
	// out after it.
	apply(&mut tree, |writer| {
		writer.create(NodeId(4), NodeKind::Container);
		set(writer, 4, [
			Prop::Width(Length::Dp(30.)),
			Prop::TrackedFrame(Some(TAB)),
		]);
		children(writer, 1, [4]);
		follow(writer, 3, [of_tab(PropId::Width, FrameQuantity::Width)]);
	});
	assert_eq!(resolved(&mut tree), [(3, Prop::Width(Length::Dp(100.)))]);
}

#[test]
fn a_prop_shows_its_own_value_while_no_node_tracks_its_frame_and_once_it_stops_following() {
	let mut tree = tabs(true);
	apply(&mut tree, |writer| {
		set(writer, 2, [Prop::TrackedFrame(None)]);
		follow(writer, 3, [of_tab(PropId::TranslateX, FrameQuantity::Left)]);
	});
	assert_eq!(resolved(&mut tree), []);
	apply(&mut tree, |writer| {
		set(writer, 1, [Prop::TrackedFrame(Some(TAB))]);
	});
	assert_eq!(resolved(&mut tree), []);
	apply(&mut tree, |writer| {
		set(writer, 2, [Prop::TrackedFrame(Some(TAB))]);
	});
	assert_eq!(resolved(&mut tree), [(
		3,
		Prop::TranslateX(DefiniteLength::Dp(60.))
	)]);
	apply(&mut tree, |writer| follow(writer, 3, []));
	assert_eq!(resolved(&mut tree), [(
		3,
		Prop::TranslateX(DefiniteLength::Dp(0.))
	)]);
}

#[test]
fn a_prop_that_a_batch_gives_a_value_as_it_stops_following_shows_that_value() {
	let mut tree = tabs(true);
	apply(&mut tree, |writer| {
		follow(writer, 3, [of_tab(PropId::Width, FrameQuantity::Width)]);
	});
	resolved(&mut tree);
	apply(&mut tree, |writer| {
		set(writer, 3, [Prop::Width(Length::Dp(50.))]);
		follow(writer, 3, []);
	});
	assert_eq!(resolved(&mut tree), [], "the host shows the batch's width");
	assert_eq!(frames(&tree)[3], [0., 0., 100., 6.]);
}

#[test]
fn a_length_for_a_prop_that_follows_no_frame_or_a_second_one_for_a_prop_is_refused() {
	let mut tree = tabs(true);
	let height = try_apply(&mut tree, |writer| {
		follow(writer, 3, [of_tab(PropId::Height, FrameQuantity::Width)]);
	});
	assert_eq!(
		height,
		Err(ApplyError::FrameLengthForUnsupportedProp {
			node: NodeId(3),
			prop: PropId::Height,
		})
	);
	let mut tree = tabs(true);
	let twice = try_apply(&mut tree, |writer| {
		let width = of_tab(PropId::Width, FrameQuantity::Width);
		follow(writer, 3, [width, width]);
	});
	assert_eq!(
		twice,
		Err(ApplyError::TwoFrameLengthsForProp {
			node: NodeId(3),
			prop: PropId::Width,
		})
	);
}
