//! Batches become frames, and a batch that would break the tree is refused.

use gpui_native_layout::{ApplyError, Constraint, Frame, LayoutTree, Size};
use gpui_native_wire::{
	AttachmentId, Batch, BatchSeq, BatchWriter, DefiniteLength, Display, FlexDirection, Header,
	Length, NodeId, NodeKind, Prop, PropChange, PropId, Rgba,
};

const SCREEN: Size<Option<f32>> = Size {
	width: Some(400.),
	height: Some(800.),
};

/// Text in these tests is 10 pixels a character and 20 pixels a line.
const CHARACTER: f32 = 10.;
const LINE: f32 = 20.;

type Write = fn(&mut BatchWriter);

fn try_apply(
	tree: &mut LayoutTree, write: impl FnOnce(&mut BatchWriter),
) -> Result<(), ApplyError> {
	let header = Header {
		attachment: AttachmentId(1),
		seq: BatchSeq(1),
	};
	let mut writer = BatchWriter::new(Vec::new(), header);
	write(&mut writer);
	let bytes = writer.finish();
	tree.apply(&Batch::parse(&bytes).expect("the writer writes well-formed batches"))
}

fn apply(tree: &mut LayoutTree, write: impl FnOnce(&mut BatchWriter)) {
	try_apply(tree, write).expect("the batch leaves a well-formed tree");
}

fn set<const N: usize>(writer: &mut BatchWriter, node: u32, props: [Prop<'_>; N]) {
	writer.set_props(NodeId(node), props.map(PropChange::Set));
}

fn children<const N: usize>(writer: &mut BatchWriter, node: u32, children: [u32; N]) {
	writer.set_children(NodeId(node), &children.map(NodeId));
}

/// Measures every text node as `characters` characters, broken into lines at the width it is
/// given.
fn text(characters: f32) -> impl FnMut(NodeId, Size<Constraint>) -> Size<f32> {
	move |_, constraints| {
		let content = characters * CHARACTER;
		let width = match constraints.width {
			Constraint::AtMost(width) => content.min(width),
			Constraint::MinContent => CHARACTER,
			Constraint::MaxContent => content,
		};
		Size {
			width,
			height: (content / width).ceil() * LINE,
		}
	}
}

fn no_text(node: NodeId, _: Size<Constraint>) -> Size<f32> {
	panic!("{node:?} is not a text node, so it is not measured");
}

fn frame(tree: &LayoutTree, node: u32) -> Frame {
	let found = tree.frames().find(|(id, _)| *id == NodeId(node));
	found.expect("the node exists").1
}

/// The frames of the nodes that were last laid out, in the order of their ids.
fn frames(tree: &LayoutTree) -> Vec<[f32; 4]> {
	let mut frames: Vec<(NodeId, Frame)> = tree.frames().collect();
	frames.sort_by_key(|(node, _)| *node);
	let frame = |(_, frame): (NodeId, Frame)| [frame.x, frame.y, frame.width, frame.height];
	frames.into_iter().map(frame).collect()
}

fn content_sizes(tree: &LayoutTree) -> Vec<(NodeId, [f32; 2])> {
	tree.content_sizes()
		.map(|(node, size)| (node, [size.width, size.height]))
		.collect()
}

/// A container with the two containers 1 and 2 as its children.
fn two_children() -> LayoutTree {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		for node in 0..3 {
			writer.create(NodeId(node), NodeKind::Container);
		}
		children(writer, 0, [1, 2]);
		writer.set_root(NodeId(0));
	});
	tree
}

#[test]
fn block_children_stack_at_the_width_of_their_parent() {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Container);
		set(writer, 0, [Prop::Width(Length::Dp(100.))]);
		writer.create(NodeId(1), NodeKind::Text);
		writer.create(NodeId(2), NodeKind::Text);
		children(writer, 0, [1, 2]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, text(15.));
	assert_eq!(
		frames(&tree),
		[[0., 0., 100., 80.], [0., 0., 100., 40.], [
			0., 40., 100., 40.
		]],
		"15 characters take two lines of a 100 pixel parent, and the parent is as tall as both \
		 texts"
	);
}

#[test]
fn text_is_measured_in_the_room_its_padding_leaves() {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Container);
		set(writer, 0, [Prop::Width(Length::Dp(100.))]);
		writer.create(NodeId(1), NodeKind::Text);
		set(writer, 1, [Prop::PaddingLeft(DefiniteLength::Dp(50.))]);
		children(writer, 0, [1]);
		writer.set_root(NodeId(0));
	});

	let mut widths = Vec::new();
	tree.compute(SCREEN, |node, constraints| {
		widths.push(constraints.width);
		text(15.)(node, constraints)
	});
	assert_eq!(
		frame(&tree, 1),
		Frame {
			x: 0.,
			y: 0.,
			width: 100.,
			height: 60.
		},
		"15 characters take three lines of the 50 pixels beside the padding"
	);
	assert!(
		widths.iter().all(|width| *width == Constraint::AtMost(50.)),
		"the text is never measured at the width of its whole box: {widths:?}"
	);

	apply(&mut tree, |writer| {
		set(writer, 0, [Prop::Width(Length::Dp(20.))]);
	});
	widths.clear();
	tree.compute(SCREEN, |_, constraints| {
		widths.push(constraints.width);
		Size {
			width: 0.,
			height: LINE,
		}
	});
	assert!(
		widths.iter().all(|width| *width == Constraint::AtMost(0.)),
		"a box narrower than its padding leaves no room, not a negative one: {widths:?}"
	);
}

#[test]
fn a_flex_row_shares_what_its_padding_leaves_in_pixels_of_the_density() {
	let mut tree = LayoutTree::new(2.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Container);
		set(writer, 0, [
			Prop::Display(Display::Flex),
			Prop::Width(Length::Dp(150.)),
			Prop::Height(Length::Dp(50.)),
			Prop::PaddingLeft(DefiniteLength::Dp(10.)),
		]);
		writer.create(NodeId(1), NodeKind::Container);
		set(writer, 1, [Prop::Width(Length::Dp(40.))]);
		writer.create(NodeId(2), NodeKind::Container);
		set(writer, 2, [Prop::FlexGrow(1.)]);
		children(writer, 0, [1, 2]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(
		frames(&tree),
		[[0., 0., 300., 100.], [20., 0., 80., 100.], [
			100., 0., 200., 100.
		]],
		"a dp is two pixels, and the child that grows takes the rest of the row"
	);
}

#[test]
fn a_node_that_scrolls_fits_its_parent_and_its_children_keep_their_size() {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Container);
		set(writer, 0, [
			Prop::Display(Display::Flex),
			Prop::FlexDirection(FlexDirection::Column),
			Prop::Width(Length::Fraction(1.)),
			Prop::Height(Length::Fraction(1.)),
		]);
		writer.create(NodeId(1), NodeKind::Container);
		set(writer, 1, [
			Prop::Height(Length::Dp(100.)),
			Prop::FlexShrink(0.),
		]);
		writer.create(NodeId(2), NodeKind::ScrollY);
		set(writer, 2, [Prop::FlexGrow(1.)]);
		for row in 3..6 {
			writer.create(NodeId(row), NodeKind::Container);
			set(writer, row, [Prop::Height(Length::Dp(400.))]);
		}
		children(writer, 2, [3, 4, 5]);
		children(writer, 0, [1, 2]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(
		frames(&tree)[2..],
		[
			[0., 100., 400., 700.],
			[0., 0., 400., 400.],
			[0., 400., 400., 400.],
			[0., 800., 400., 400.]
		],
		"the node takes what the header leaves of the screen, and its rows run past its end"
	);
	assert_eq!(content_sizes(&tree), [(NodeId(2), [400., 1200.])]);
}

#[test]
fn a_node_that_scrolls_sideways_fits_its_parent_and_what_it_scrolls_is_as_tall_as_its_tallest_child()
 {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Container);
		set(writer, 0, [
			Prop::Display(Display::Flex),
			Prop::FlexDirection(FlexDirection::Row),
			Prop::Width(Length::Fraction(1.)),
			Prop::Height(Length::Fraction(1.)),
		]);
		writer.create(NodeId(1), NodeKind::Container);
		set(writer, 1, [
			Prop::Width(Length::Dp(100.)),
			Prop::FlexShrink(0.),
		]);
		writer.create(NodeId(2), NodeKind::ScrollX);
		set(writer, 2, [
			Prop::Display(Display::Flex),
			Prop::FlexDirection(FlexDirection::Row),
			Prop::FlexGrow(1.),
		]);
		for (chip, height) in [(3, 50.), (4, 20.), (5, 20.)] {
			writer.create(NodeId(chip), NodeKind::Container);
			set(writer, chip, [
				Prop::Width(Length::Dp(400.)),
				Prop::Height(Length::Dp(height)),
				Prop::FlexShrink(0.),
			]);
		}
		children(writer, 2, [3, 4, 5]);
		children(writer, 0, [1, 2]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(
		frames(&tree)[2..],
		[
			[100., 0., 300., 800.],
			[0., 0., 400., 50.],
			[400., 0., 400., 20.],
			[800., 0., 400., 20.]
		],
		"the node takes what the header leaves of the screen, and its chips run past its end"
	);
	assert_eq!(content_sizes(&tree), [(NodeId(2), [1200., 50.])]);
}

#[test]
fn what_a_node_scrolls_ends_with_its_padding() {
	let mut tree = LayoutTree::new(2.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::ScrollY);
		set(writer, 0, [
			Prop::Height(Length::Dp(100.)),
			Prop::PaddingTop(DefiniteLength::Dp(10.)),
			Prop::PaddingRight(DefiniteLength::Dp(20.)),
			Prop::PaddingBottom(DefiniteLength::Dp(30.)),
			Prop::PaddingLeft(DefiniteLength::Dp(40.)),
		]);
		writer.create(NodeId(1), NodeKind::Container);
		set(writer, 1, [Prop::Height(Length::Dp(500.))]);
		children(writer, 0, [1]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(frame(&tree, 1), Frame {
		x: 80.,
		y: 20.,
		width: 280.,
		height: 1000.
	});
	assert_eq!(
		content_sizes(&tree),
		[(NodeId(0), [400., 1080.])],
		"the padding after the child is scrolled into view as the child is"
	);
}

#[test]
fn only_a_child_that_does_not_shrink_runs_past_the_end_of_a_flex_node_that_scrolls() {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::ScrollX);
		set(writer, 0, [
			Prop::Display(Display::Flex),
			Prop::Width(Length::Fraction(1.)),
		]);
		for child in 1..4 {
			writer.create(NodeId(child), NodeKind::Container);
			set(writer, child, [Prop::Width(Length::Dp(300.))]);
		}
		children(writer, 0, [1, 2, 3]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(
		content_sizes(&tree),
		[(NodeId(0), [400., 0.])],
		"children that can shrink share the row, as they do in CSS"
	);

	apply(&mut tree, |writer| {
		for child in 1..4 {
			set(writer, child, [Prop::FlexShrink(0.)]);
		}
	});
	tree.compute(SCREEN, no_text);
	assert_eq!(content_sizes(&tree), [(NodeId(0), [900., 0.])]);
	assert_eq!(frame(&tree, 0).width, 400.);
}

#[test]
fn a_flex_column_stacks_its_children() {
	let mut tree = two_children();
	apply(&mut tree, |writer| {
		set(writer, 0, [
			Prop::Display(Display::Flex),
			Prop::FlexDirection(FlexDirection::Column),
			Prop::Width(Length::Fraction(1.)),
		]);
		set(writer, 1, [Prop::Height(Length::Dp(30.))]);
		set(writer, 2, [Prop::Height(Length::Dp(50.))]);
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(frame(&tree, 2), Frame {
		x: 0.,
		y: 30.,
		width: 400.,
		height: 50.
	});
}

#[test]
fn a_fraction_is_of_the_parent_and_for_the_root_of_the_space_available() {
	let mut tree = two_children();
	apply(&mut tree, |writer| {
		set(writer, 0, [
			Prop::Width(Length::Fraction(1.)),
			Prop::Height(Length::Fraction(1.)),
			Prop::PaddingTop(DefiniteLength::Fraction(0.25)),
		]);
		set(writer, 1, [
			Prop::Width(Length::Fraction(0.5)),
			Prop::Height(Length::Dp(10.)),
		]);
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(
		frames(&tree)[..2],
		[[0., 0., 400., 800.], [0., 100., 200., 10.]],
		"a padding fraction is of the parent's width on every side, as in CSS"
	);
}

#[test]
fn frames_are_whole_pixels() {
	let mut tree = LayoutTree::new(2.625);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Container);
		set(writer, 0, [
			Prop::PaddingLeft(DefiniteLength::Dp(5.)),
			Prop::PaddingTop(DefiniteLength::Dp(5.)),
		]);
		writer.create(NodeId(1), NodeKind::Container);
		set(writer, 1, [Prop::Height(Length::Dp(5.))]);
		children(writer, 0, [1]);
		writer.set_root(NodeId(0));
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(
		frames(&tree),
		[[0., 0., 400., 26.], [13., 13., 387., 13.]],
		"5 dp is 13.125 pixels"
	);
}

#[test]
fn a_tree_with_no_bound_takes_the_size_of_its_content() {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Text);
		writer.set_root(NodeId(0));
	});

	let mut asked = Vec::new();
	let unbounded = Size {
		width: None,
		height: None,
	};
	tree.compute(unbounded, |node, constraints| {
		asked.push((node, constraints));
		text(7.)(node, constraints)
	});
	assert_eq!(frames(&tree), [[0., 0., 70., 20.]]);
	assert!(
		asked.contains(&(NodeId(0), Size {
			width: Constraint::MaxContent,
			height: Constraint::MaxContent
		})),
		"the text was asked for its natural size: {asked:?}"
	);
}

#[test]
fn text_is_measured_again_only_when_what_it_measures_changed() {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Container);
		writer.create(NodeId(1), NodeKind::Text);
		set(writer, 1, [Prop::Text("hello")]);
		children(writer, 0, [1]);
		writer.set_root(NodeId(0));
	});
	let mut measured = 0;
	let mut count = |tree: &mut LayoutTree, characters| {
		measured = 0;
		tree.compute(SCREEN, |node, constraints| {
			measured += 1;
			text(characters)(node, constraints)
		});
		measured
	};
	assert!(count(&mut tree, 5.) > 0, "new text is measured");

	assert_eq!(count(&mut tree, 5.), 0, "nothing changed");

	apply(&mut tree, |writer| {
		set(writer, 0, [Prop::Background(Rgba(0xff00_00ff))]);
		set(writer, 1, [Prop::TextColor(Rgba(0xff00_00ff))]);
	});
	assert_eq!(count(&mut tree, 5.), 0, "colors do not change a size");

	apply(&mut tree, |writer| {
		set(writer, 1, [Prop::Text("hello, world")]);
	});
	assert!(count(&mut tree, 12.) > 0, "other text has another size");
	assert_eq!(frame(&tree, 1).height, LINE);

	apply(&mut tree, |writer| {
		set(writer, 1, [Prop::TextSize(32.)]);
	});
	assert!(count(&mut tree, 12.) > 0, "so does text of another size");
}

#[test]
fn a_reset_prop_is_back_at_its_default() {
	let mut tree = two_children();
	apply(&mut tree, |writer| {
		set(writer, 1, [
			Prop::Width(Length::Dp(50.)),
			Prop::Height(Length::Dp(10.)),
		]);
	});
	tree.compute(SCREEN, no_text);
	assert_eq!(frame(&tree, 1).width, 50.);

	apply(&mut tree, |writer| {
		writer.set_props(NodeId(1), [PropChange::Reset(PropId::Width)]);
	});
	tree.compute(SCREEN, no_text);
	assert_eq!(
		frame(&tree, 1),
		Frame {
			x: 0.,
			y: 0.,
			width: 400.,
			height: 10.
		},
		"an automatic width fills the parent, and the height was not reset"
	);
}

#[test]
fn a_node_that_is_not_displayed_takes_no_space() {
	let mut tree = two_children();
	apply(&mut tree, |writer| {
		set(writer, 1, [
			Prop::Height(Length::Dp(30.)),
			Prop::Display(Display::None),
		]);
		set(writer, 2, [Prop::Height(Length::Dp(50.))]);
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(frames(&tree)[1..], [[0., 0., 0., 0.], [0., 0., 400., 50.]]);
}

#[test]
fn children_are_laid_out_in_the_order_last_given() {
	let mut tree = two_children();
	apply(&mut tree, |writer| {
		set(writer, 1, [Prop::Height(Length::Dp(30.))]);
		set(writer, 2, [Prop::Height(Length::Dp(50.))]);
		children(writer, 0, [2, 1]);
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(frame(&tree, 1).y, 50.);
	assert_eq!(frame(&tree, 2).y, 0.);
}

#[test]
fn a_removed_subtree_and_a_replaced_root_are_deleted_top_down() {
	let mut tree = two_children();
	apply(&mut tree, |writer| {
		writer.create(NodeId(3), NodeKind::Text);
		children(writer, 1, [3]);
	});

	apply(&mut tree, |writer| {
		children(writer, 0, [2]);
		writer.delete(NodeId(1));
		writer.delete(NodeId(3));
	});
	tree.compute(SCREEN, no_text);
	assert_eq!(frames(&tree).len(), 2, "nodes 0 and 2 are left");

	apply(&mut tree, |writer| {
		writer.create(NodeId(1), NodeKind::Text);
		writer.set_root(NodeId(1));
		writer.delete(NodeId(0));
		writer.delete(NodeId(2));
	});
	tree.compute(SCREEN, text(4.));
	assert_eq!(
		tree.frames().collect::<Vec<_>>(),
		[(NodeId(1), Frame {
			x: 0.,
			y: 0.,
			width: 400.,
			height: LINE
		})],
		"the freed id was used again, and the new root is the tree"
	);
}

#[test]
fn an_empty_tree_has_no_frames() {
	let mut tree = LayoutTree::new(1.);
	tree.compute(SCREEN, no_text);
	assert_eq!(tree.frames().count(), 0);
}

#[test]
fn a_batch_that_would_break_the_tree_is_refused() {
	let node = NodeId;
	let cases: [(Write, ApplyError); 14] = [
		(
			|writer| writer.create(NodeId(1), NodeKind::Text),
			ApplyError::Exists { node: node(1) },
		),
		(
			|writer| writer.create(NodeId(4), NodeKind::Text),
			ApplyError::SparseId { node: node(4) },
		),
		(|writer| writer.set_root(NodeId(3)), ApplyError::Missing {
			node: node(3),
		}),
		(|writer| writer.focus(NodeId(3)), ApplyError::Missing {
			node: node(3),
		}),
		(|writer| children(writer, 0, [1, 3]), ApplyError::Missing {
			node: node(3),
		}),
		(
			|writer| {
				writer.create(NodeId(3), NodeKind::Text);
				children(writer, 3, []);
			},
			ApplyError::NotAContainer {
				node: node(3),
				kind: NodeKind::Text,
			},
		),
		(
			|writer| writer.scroll_to(NodeId(1), 0., 10.),
			ApplyError::NotAScroll {
				node: node(1),
				kind: NodeKind::Container,
			},
		),
		(
			|writer| children(writer, 1, [2]),
			ApplyError::ChildHasParent {
				parent: node(1),
				child: node(2),
			},
		),
		(
			|writer| children(writer, 0, [1, 1]),
			ApplyError::ChildHasParent {
				parent: node(0),
				child: node(1),
			},
		),
		(|writer| children(writer, 1, [0]), ApplyError::Cycle {
			parent: node(1),
			child: node(0),
		}),
		(
			|writer| {
				writer.create(NodeId(3), NodeKind::Container);
				writer.create(NodeId(4), NodeKind::Container);
				writer.create(NodeId(5), NodeKind::Container);
				children(writer, 3, [4]);
				children(writer, 4, [5]);
				children(writer, 5, [3]);
			},
			ApplyError::Cycle {
				parent: node(5),
				child: node(3),
			},
		),
		(
			|writer| {
				writer.create(NodeId(3), NodeKind::Container);
				children(writer, 3, [0]);
			},
			ApplyError::ChildIsRoot {
				parent: node(3),
				child: node(0),
			},
		),
		(
			|writer| writer.set_root(NodeId(1)),
			ApplyError::RootHasParent { node: node(1) },
		),
		(
			|writer| writer.delete(NodeId(1)),
			ApplyError::DeletedInUse { node: node(1) },
		),
	];
	for (write, error) in cases {
		assert_eq!(try_apply(&mut two_children(), write), Err(error));
	}
}

#[test]
fn a_node_left_outside_the_tree_is_refused_at_the_end_of_the_batch() {
	let detached: [(Write, u32); 4] = [
		(|writer| writer.create(NodeId(3), NodeKind::Text), 3),
		(|writer| children(writer, 0, [1]), 2),
		(
			|writer| {
				writer.create(NodeId(3), NodeKind::Text);
				writer.set_root(NodeId(3));
			},
			0,
		),
		(
			|writer| {
				writer.create(NodeId(3), NodeKind::Text);
				children(writer, 1, [3]);
				children(writer, 0, [2]);
				writer.delete(NodeId(1));
			},
			3,
		),
	];
	for (write, node) in detached {
		assert_eq!(
			try_apply(&mut two_children(), write),
			Err(ApplyError::Detached { node: NodeId(node) })
		);
	}

	let mut tree = two_children();
	apply(&mut tree, |writer| {
		children(writer, 0, []);
		children(writer, 0, [2, 1]);
	});
	tree.compute(SCREEN, no_text);
	assert_eq!(
		tree.frames().count(),
		3,
		"a node may be out of the tree in the middle of a batch"
	);
}

#[test]
fn a_tree_cannot_be_deleted_from_under_its_root() {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::Text);
		writer.set_root(NodeId(0));
	});
	assert_eq!(
		try_apply(&mut tree, |writer| writer.delete(NodeId(0))),
		Err(ApplyError::DeletedInUse { node: NodeId(0) })
	);
}

/// A list of `count` rows that fills the screen, as the root. Nodes 1 and 2 are containers, and
/// show the rows at `first` and after it.
fn list(count: u32, first: u32) -> LayoutTree {
	let mut tree = LayoutTree::new(1.);
	apply(&mut tree, |writer| {
		writer.create(NodeId(0), NodeKind::List);
		set(writer, 0, [
			Prop::Width(Length::Fraction(1.)),
			Prop::Height(Length::Fraction(1.)),
		]);
		writer.set_root(NodeId(0));
		writer.list_splice(NodeId(0), 1, 0, 0, count);
		writer.create(NodeId(1), NodeKind::Container);
		writer.create(NodeId(2), NodeKind::Container);
		writer.list_rows(NodeId(0), first, &[NodeId(1), NodeId(2)]);
	});
	tree
}

#[test]
fn a_list_is_laid_out_without_its_rows_and_a_row_at_the_width_it_is_given() {
	let mut tree = list(100, 40);
	apply(&mut tree, |writer| {
		writer.create(NodeId(3), NodeKind::Text);
		children(writer, 1, [3]);
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(
		frames(&tree),
		[[0., 0., 400., 800.]],
		"the list has the size its style gives it, and its rows are not laid out with it"
	);

	tree.compute_row(NodeId(1), 300., text(45.));
	assert_eq!(
		frames(&tree),
		[[0., 0., 300., 2. * LINE], [0., 0., 300., 2. * LINE]],
		"the row is as wide as it was asked to be and as tall as its text, which takes two lines"
	);

	tree.compute_row(NodeId(2), 300., no_text);
	assert_eq!(
		frames(&tree),
		[[0., 0., 300., 0.]],
		"each row is laid out on its own"
	);
}

#[test]
fn what_a_node_in_a_row_scrolls_is_told_with_the_row() {
	let mut tree = list(100, 0);
	apply(&mut tree, |writer| {
		writer.create(NodeId(3), NodeKind::ScrollX);
		writer.create(NodeId(4), NodeKind::Container);
		set(writer, 4, [
			Prop::Width(Length::Dp(900.)),
			Prop::Height(Length::Dp(30.)),
		]);
		children(writer, 3, [4]);
		children(writer, 1, [3]);
	});

	tree.compute(SCREEN, no_text);
	assert_eq!(content_sizes(&tree), [], "no node of the list scrolls");

	tree.compute_row(NodeId(1), 400., no_text);
	assert_eq!(content_sizes(&tree), [(NodeId(3), [900., 30.])]);
}

#[test]
#[should_panic(expected = "a host lays out on its own only a node that shows a row")]
fn a_node_that_shows_no_row_is_not_laid_out_as_one() {
	let mut tree = two_children();
	tree.compute_row(NodeId(1), 300., no_text);
}

#[test]
fn a_batch_that_would_break_a_list_is_refused() {
	let node = NodeId;
	let out_of_range = ApplyError::RowsOutOfRange { node: node(0) };
	let cases: [(Write, ApplyError); 12] = [
		(
			|writer| writer.list_rows(NodeId(1), 0, &[]),
			ApplyError::NotAList {
				node: node(1),
				kind: NodeKind::Container,
			},
		),
		(
			|writer| writer.list_splice(NodeId(1), 2, 0, 0, 1),
			ApplyError::NotAList {
				node: node(1),
				kind: NodeKind::Container,
			},
		),
		(
			|writer| children(writer, 0, []),
			ApplyError::NotAContainer {
				node: node(0),
				kind: NodeKind::List,
			},
		),
		(
			|writer| writer.list_splice(NodeId(0), 2, 9, 2, 0),
			out_of_range,
		),
		(
			|writer| writer.list_splice(NodeId(0), 2, u32::MAX, 2, 0),
			out_of_range,
		),
		(
			|writer| writer.list_splice(NodeId(0), 2, 0, 0, u32::MAX),
			out_of_range,
		),
		(
			|writer| {
				writer.create(NodeId(3), NodeKind::Container);
				writer.list_rows(NodeId(0), 10, &[NodeId(3)]);
			},
			out_of_range,
		),
		(
			|writer| writer.list_rows(NodeId(0), 6, &[NodeId(1)]),
			ApplyError::ChildHasParent {
				parent: node(0),
				child: node(1),
			},
		),
		(
			|writer| writer.list_rows(NodeId(0), 6, &[NodeId(0)]),
			ApplyError::Cycle {
				parent: node(0),
				child: node(0),
			},
		),
		(
			|writer| writer.list_rows(NodeId(0), 6, &[NodeId(9)]),
			ApplyError::Missing { node: node(9) },
		),
		(
			|writer| writer.delete(NodeId(1)),
			ApplyError::DeletedInUse { node: node(1) },
		),
		(
			|writer| writer.set_root(NodeId(1)),
			ApplyError::RootHasParent { node: node(1) },
		),
	];
	for (write, error) in cases {
		assert_eq!(try_apply(&mut list(10, 4), write), Err(error));
	}
}

#[test]
fn a_node_whose_row_goes_is_deleted_in_the_same_batch() {
	let let_go: [(Write, u32); 4] = [
		(|writer| writer.list_splice(NodeId(0), 2, 4, 1, 0), 1),
		(|writer| writer.list_splice(NodeId(0), 2, 0, 10, 3), 1),
		(
			|writer| {
				writer.create(NodeId(3), NodeKind::Container);
				writer.list_rows(NodeId(0), 5, &[NodeId(3)]);
			},
			2,
		),
		(
			|writer| {
				writer.create(NodeId(3), NodeKind::Container);
				writer.set_root(NodeId(3));
				writer.delete(NodeId(0));
			},
			1,
		),
	];
	for (write, node) in let_go {
		assert_eq!(
			try_apply(&mut list(10, 4), write),
			Err(ApplyError::Detached { node: NodeId(node) })
		);
	}

	let mut tree = list(10, 4);
	apply(&mut tree, |writer| {
		writer.list_splice(NodeId(0), 2, 4, 1, 0);
		writer.delete(NodeId(1));
	});
	tree.compute_row(NodeId(2), 300., no_text);
}

#[test]
fn a_splice_moves_the_rows_after_it() {
	let mut tree = list(10, 4);
	apply(&mut tree, |writer| {
		writer.list_splice(NodeId(0), 2, 0, 0, 3);
		writer.create(NodeId(3), NodeKind::Container);
		writer.list_rows(NodeId(0), 4, &[NodeId(3)]);
	});
	for row in 1..=3 {
		tree.compute_row(NodeId(row), 300., no_text);
	}

	assert_eq!(
		try_apply(&mut tree, |writer| {
			writer.create(NodeId(4), NodeKind::Container);
			writer.list_rows(NodeId(0), 7, &[NodeId(4)]);
		}),
		Err(ApplyError::Detached { node: NodeId(1) }),
		"node 1 shows the row that is now at 7, and the list now has 13 rows"
	);
}

#[test]
fn a_node_that_the_host_let_go_of_shows_no_row_until_it_is_given_one_again() {
	let mut tree = list(10, 4);
	tree.release_row(NodeId(0), NodeId(1));

	apply(&mut tree, |writer| {
		writer.create(NodeId(3), NodeKind::Container);
		writer.list_rows(NodeId(0), 4, &[NodeId(3)]);
	});
	apply(&mut tree, |writer| {
		writer.list_rows(NodeId(0), 9, &[NodeId(1)]);
	});
	tree.compute_row(NodeId(1), 300., no_text);

	tree.release_row(NodeId(0), NodeId(1));
	apply(&mut tree, |writer| writer.delete(NodeId(1)));
}

#[test]
#[should_panic(expected = "a host lets go of a row it was given")]
fn a_host_lets_go_of_a_row_once() {
	let mut tree = list(10, 4);
	tree.release_row(NodeId(0), NodeId(1));
	tree.release_row(NodeId(0), NodeId(1));
}
