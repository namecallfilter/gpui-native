//! A border takes room in a node as its padding does.

use gpui_native_layout::LayoutTree;
use gpui_native_wire::{DefiniteLength, Length, NodeId, NodeKind, Prop};

use crate::support::{SCREEN, apply, children, content_sizes, frames, no_text, set};

/// The props of a node with a border 1, 2, 3 and 4 dp wide along its top, right, bottom and left
/// edges, and padding of 10 dp inside it.
fn bordered() -> [Prop<'static>; 8] {
	[
		Prop::BorderTopWidth(1.),
		Prop::BorderRightWidth(2.),
		Prop::BorderBottomWidth(3.),
		Prop::BorderLeftWidth(4.),
		Prop::PaddingTop(DefiniteLength::Dp(10.)),
		Prop::PaddingRight(DefiniteLength::Dp(10.)),
		Prop::PaddingBottom(DefiniteLength::Dp(10.)),
		Prop::PaddingLeft(DefiniteLength::Dp(10.)),
	]
}

#[test]
fn a_border_is_inside_a_node_and_outside_its_padding() {
	let mut tree = LayoutTree::new(2.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Container);
		set(writer, 0, [Prop::Width(Length::Dp(100.))]);
		set(writer, 0, bordered());
		writer.create(NodeId(1), NodeKind::Container);
		set(writer, 1, [Prop::Height(Length::Dp(50.))]);
		children(writer, 0, [1]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(
		frames(&tree),
		[[0., 0., 200., 148.], [28., 22., 148., 100.]],
		"the child is inside the border and the padding, and the node is as tall as the child and \
		 both, in pixels of the density"
	);
}

#[test]
fn what_a_node_scrolls_ends_with_its_padding_and_its_border() {
	let mut tree = LayoutTree::new(2.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::ScrollY);
		set(writer, 0, [Prop::Height(Length::Dp(100.))]);
		set(writer, 0, bordered());
		writer.create(NodeId(1), NodeKind::Container);
		set(writer, 1, [Prop::Height(Length::Dp(500.))]);
		children(writer, 0, [1]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(frames(&tree)[1], [28., 22., 348., 1000.]);
	assert_eq!(
		content_sizes(&tree),
		[(NodeId(0), [400., 1048.])],
		"the padding and the border after the child are scrolled into view as the child is"
	);
}
