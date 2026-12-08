//! A text field's label rests in the middle of a single-line field's container, and below a
//! multi-line one's top padding, between its icons. It is minimized into the line under a filled
//! field's top padding, and onto an outlined field's top edge at the start of its padding, where a
//! gap in the outline as wide as the minimized label is open from the first frame. A disabled field
//! is drawn disabled even when it is in error. An icon that comes in takes a node of its own.

use std::cell::Cell;
use std::collections::{HashMap, HashSet};
use std::rc::Rc;

use gpui::native::{Environment, NodeId, TestApp, TextInputState};
use gpui::prelude::*;
use gpui::{Entity, div, px};
use gpui_native_components::TextField;
use gpui_native_layout::{LayoutTree, Size};
use gpui_native_wire::{Batch, DefiniteLength, Length, NodeKind, Op, Prop, Rgba};

use crate::support;

/// `on_surface` at 38%.
const DISABLED: Rgba = Rgba(0x1d1b_2061);

/// `on_surface` at 12%.
const DISABLED_OUTLINE: Rgba = Rgba(0x1d1b_201f);

/// The baseline light `outline`.
const OUTLINE: Rgba = Rgba(0x7974_7eff);

/// The baseline light `error`.
const ERROR: Rgba = Rgba(0xb326_1eff);

/// The baseline light `primary`.
const PRIMARY: Rgba = Rgba(0x6750_a4ff);

/// The baseline light `on_surface_variant`.
const VARIANT: Rgba = Rgba(0x4945_4fff);

/// A text field's constructor.
type Kind = fn(&'static str, &Entity<TextInputState>) -> TextField;

/// A text field shown at a font scale, 0.75 unless a test says otherwise, which makes its content
/// shorter than its least height, and the batches it has sent the host.
struct Shown {
	app: TestApp,
	state: Entity<TextInputState>,
	batches: Vec<Vec<u8>>,
}

impl Shown {
	/// Shows the field that `kind` makes, labelled "Name", with `text` in it, after `field` changes
	/// it.
	fn new(
		kind: Kind, text: &'static str, field: impl Fn(TextField) -> TextField + 'static,
	) -> Self {
		Self::unlabelled(kind, text, move |unlabelled| {
			field(unlabelled.label("Name"))
		})
	}

	/// Shows the field that `kind` makes, with `text` in it, after `field` changes it.
	fn unlabelled(
		kind: Kind, text: &'static str, field: impl Fn(TextField) -> TextField + 'static,
	) -> Self {
		Self::scaled(0.75, kind, text, field)
	}

	/// Shows the field that `kind` makes, with `text` in it, after `field` changes it, at
	/// `font_scale`.
	fn scaled(
		font_scale: f32, kind: Kind, text: &'static str,
		field: impl Fn(TextField) -> TextField + 'static,
	) -> Self {
		let mut app = TestApp::new();
		app.environment_changed(Environment {
			font_scale,
			..Environment::default()
		});
		let state: Entity<TextInputState> = app.update(|cx| {
			cx.new(|cx| {
				let mut state = TextInputState::new(cx);
				state.set_text(text, cx);
				state
			})
		});
		let shown = state.clone();
		support::open(&mut app, move || {
			field(kind("name", &shown)).into_any_element()
		});
		let batches = vec![support::batch(&mut app)];
		Self {
			app,
			state,
			batches,
		}
	}

	/// Puts `text` in the field, as typing does.
	fn set_text(&mut self, text: &'static str) {
		self.app.update(|cx| {
			self.state.update(cx, |state, cx| state.set_text(text, cx));
		});
		self.batches.extend(self.app.take_batches());
	}

	/// Gives the field's input focus, as the host does when the user taps it.
	fn focus(&mut self) {
		let input = self.input();
		self.app.focus_changed(Some(input));
		self.batches.extend(self.app.take_batches());
	}

	/// The node of the field's input.
	fn input(&self) -> NodeId {
		let batch = Batch::parse(&self.batches[0]).expect("the engine writes well-formed batches");
		batch
			.ops()
			.find_map(|op| match op {
				Op::Create {
					node,
					kind: NodeKind::TextInput,
				} => Some(node),
				_ => None,
			})
			.expect("a node is the input")
	}

	/// The props that take their lengths from frames, at those lengths, by node, once a host lays
	/// out what the batches show, with each text `width` dp wide and 18 dp tall.
	fn lengths(&self, width: f32) -> Vec<(NodeId, Prop<'static>)> {
		let mut tree = LayoutTree::new(1.);
		for bytes in &self.batches {
			let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
			tree.apply(&batch)
				.expect("the engine sends a well-formed tree");
		}
		let screen = Size {
			width: Some(400.),
			height: Some(800.),
		};
		support::lay_out(&mut tree, screen, |_, _| Size { width, height: 18. })
	}

	/// The props that the last batch sets each node, by node.
	fn last(&self) -> HashMap<NodeId, Vec<Prop<'_>>> {
		support::props(self.batches.last().expect("the field has sent a batch"))
	}

	/// The node that the first batch sets props that `pick` takes.
	fn with(&self, pick: impl Fn(&[Prop<'_>]) -> bool) -> NodeId {
		*support::props(&self.batches[0])
			.iter()
			.find(|(_, props)| pick(props))
			.expect("a node has the props looked for")
			.0
	}

	/// The node that the first batch puts `node` in.
	fn parent(&self, node: NodeId) -> NodeId {
		let batch = Batch::parse(&self.batches[0]).expect("the engine writes well-formed batches");
		*support::children(batch.ops())
			.iter()
			.find(|(_, children)| children.contains(&node))
			.expect("a node holds the one looked for")
			.0
	}

	/// The props that the first batch sets `node`.
	fn props(&self, node: NodeId) -> Vec<Prop<'_>> {
		support::props(&self.batches[0])
			.remove(&node)
			.expect("the node is set props")
	}

	/// The props of the node that places the drawn label.
	fn placed_label(&self) -> Vec<Prop<'_>> {
		let text = self.with(|props| props.contains(&Prop::Text("Name")));
		self.props(self.parent(self.parent(text)))
	}

	/// The props of the node that draws an outlined field's outline, which has a gap in its border.
	fn outlined(&self) -> Vec<Prop<'_>> {
		self.props(self.with(|props| props.contains(&Prop::BorderGapStart(12.))))
	}
}

/// Whether `props` open a gap in the border.
fn opens_gap(props: &[Prop<'_>]) -> bool {
	props
		.iter()
		.any(|prop| matches!(prop, Prop::BorderGapLength(length) if *length > 0.))
}

/// Whether `props` give a transition of the border's gap.
fn moves_gap(props: &[Prop<'_>]) -> bool {
	props.iter().any(|prop| {
		matches!(prop, Prop::Transitions(transitions) if format!("{transitions:?}").contains("BorderGapLength"))
	})
}

#[test]
fn the_label_rests_where_compose_lays_it_out_between_the_icons_and_is_minimized_into_its_line() {
	// At a font scale of 0.75, a line of body large is 18 dp and one of body small 12 dp. A filled
	// field's minimized label's middle is 8 + 6 dp below the top. A single-line field's container
	// is 56 dp, its least height, and a multi-line one's label rests 8 + 6 dp below its top.
	for (single_line, rest) in [(true, 19.), (false, 14.)] {
		let icons = move |field: TextField| {
			field
				.when(single_line, TextField::single_line)
				.leading_icon(div())
				.trailing_icon(div())
		};
		let resting = Shown::new(TextField::filled, "", icons);
		let label = resting.placed_label();
		for prop in [
			Prop::InsetTop(Length::Dp(rest)),
			Prop::InsetLeft(Length::Dp(52.)),
			Prop::InsetRight(Length::Dp(52.)),
		] {
			assert!(
				label.contains(&prop),
				"single line {single_line}: {prop:?} is not in {label:?}"
			);
		}
		let shown = Shown::new(TextField::filled, "Ada", icons);
		let label = shown.placed_label();
		let rise = rest + 9. - 14.;
		assert!(
			label.contains(&Prop::TranslateY(DefiniteLength::Dp(-rise))),
			"single line {single_line}: the label rises {rise} dp: {label:?}"
		);
	}
}

#[test]
fn an_outlined_field_s_label_is_minimized_onto_the_top_edge_at_the_start_of_its_padding() {
	// An outlined field's content is 16 dp from each edge, so a multi-line one's label rests 16 dp
	// below the top. Minimized, its middle is on the top edge, 16 dp from the left, where it rests
	// 52 dp from the left beside a leading icon. Half a line of body small, 6 dp, is above the
	// container for it.
	for (single_line, rest) in [(true, 19.), (false, 16.)] {
		let icons = move |field: TextField| {
			field
				.when(single_line, TextField::single_line)
				.leading_icon(div())
				.trailing_icon(div())
		};
		let resting = Shown::new(TextField::outlined, "", icons);
		let label = resting.placed_label();
		for prop in [
			Prop::InsetTop(Length::Dp(rest)),
			Prop::InsetLeft(Length::Dp(52.)),
			Prop::InsetRight(Length::Dp(52.)),
		] {
			assert!(
				label.contains(&prop),
				"single line {single_line}: {prop:?} is not in {label:?}"
			);
		}
		let outline = resting.with(|props| props.contains(&Prop::BorderGapStart(12.)));
		let column = resting.props(resting.parent(resting.parent(outline)));
		assert!(
			column.contains(&Prop::PaddingTop(DefiniteLength::Dp(6.))),
			"half a minimized line is above the container: {column:?}"
		);
		let minimized = Shown::new(TextField::outlined, "Ada", icons);
		let label = minimized.placed_label();
		for prop in [
			Prop::TranslateX(DefiniteLength::Dp(16. - 52.)),
			Prop::TranslateY(DefiniteLength::Dp(-(rest + 9.))),
		] {
			assert!(
				label.contains(&prop),
				"single line {single_line}: {prop:?} is not in {label:?}"
			);
		}
	}
}

#[test]
fn the_gap_in_the_outline_is_open_around_a_minimized_label_from_the_first_frame() {
	let mut shown = Shown::new(TextField::outlined, "Ada", |field| field);
	let outline = shown.with(|props| props.contains(&Prop::BorderGapStart(12.)));
	assert!(moves_gap(&shown.outlined()), "the gap moves");
	// The label is laid out 40 dp wide in body large, so it is drawn 30 dp wide, and the gap has
	// 4 dp more at each end.
	assert_eq!(shown.lengths(40.), [(outline, Prop::BorderGapLength(38.))]);

	shown.set_text("");
	assert_eq!(
		shown.lengths(40.),
		[],
		"a label that comes to rest leaves the outline whole"
	);
	let resting = Shown::new(TextField::outlined, "", |field| field);
	assert!(!opens_gap(&resting.outlined()) && moves_gap(&resting.outlined()));
	assert_eq!(
		resting.lengths(40.),
		[],
		"a label at rest leaves the outline whole"
	);
}

#[test]
fn an_outlined_field_s_outline_is_one_dp_of_outline_and_in_error_or_disabled_takes_their_color() {
	let outline = |field: fn(TextField) -> TextField| {
		let shown = Shown::new(TextField::outlined, "", field);
		let props = shown.outlined();
		let color = props.iter().find_map(|prop| match prop {
			Prop::BorderColor(color) => Some(*color),
			_ => None,
		});
		assert!(
			props.contains(&Prop::BorderTopWidth(1.)),
			"the outline is 1 dp: {props:?}"
		);
		color
	};
	assert_eq!(outline(|field| field), Some(OUTLINE));
	assert_eq!(outline(|field| field.error(true)), Some(ERROR));
	assert_eq!(
		outline(|field| field.error(true).disabled(true)),
		Some(DISABLED_OUTLINE)
	);
}

#[test]
fn a_disabled_field_in_error_is_drawn_disabled() {
	for kind in [TextField::filled as Kind, TextField::outlined] {
		let shown = Shown::new(kind, "", |field| {
			field
				.supporting_text("Letters and digits only")
				.error(true)
				.disabled(true)
		});
		let nodes = support::props(&shown.batches[0]);
		for text in ["Name", "Letters and digits only"] {
			let props = nodes
				.values()
				.find(|props| props.contains(&Prop::Text(text)))
				.unwrap_or_else(|| panic!("no node shows {text}"));
			assert!(
				props.contains(&Prop::TextColor(DISABLED)),
				"{text} is on surface at 38%: {props:?}"
			);
		}
	}
	let shown = Shown::new(TextField::filled, "", |field| {
		field.error(true).disabled(true)
	});
	let nodes = support::props(&shown.batches[0]);
	assert!(
		nodes
			.values()
			.any(|props| props.contains(&Prop::Background(DISABLED))),
		"the indicator is on surface at 38%: {nodes:?}"
	);
}

#[test]
fn a_label_and_icons_that_come_in_take_nodes_of_their_own() {
	// Given the node of a sibling that had their place, such as the filled field's indicator, they
	// would be moved from what it showed by its transitions.
	for kind in [TextField::filled as Kind, TextField::outlined] {
		let searched = Rc::new(Cell::new(false));
		let comes_in = Rc::clone(&searched);
		let mut shown = Shown::unlabelled(kind, "", move |field| {
			field.when(comes_in.get(), |field| {
				field.label("Name").leading_icon(div()).trailing_icon(div())
			})
		});
		let had: HashSet<NodeId> = support::props(&shown.batches[0]).into_keys().collect();
		searched.set(true);
		shown.set_text("Ada");
		let last = shown.last();
		// The icons' boxes are 48 dp wide, and the label is 52 dp from the left, beside one.
		let came_in: Vec<NodeId> = last
			.iter()
			.filter(|(_, props)| {
				props.contains(&Prop::Width(Length::Dp(48.)))
					|| props.contains(&Prop::InsetLeft(Length::Dp(52.)))
			})
			.map(|(node, _)| *node)
			.collect();
		assert_eq!(came_in.len(), 3, "a label and two icons come in: {last:?}");
		assert!(
			came_in.iter().all(|node| !had.contains(node)),
			"none of {came_in:?} is a node the field had, {had:?}"
		);
	}
}

/// The transitions that `props` give, as text.
fn transitions(props: &[Prop<'_>]) -> String {
	props
		.iter()
		.filter_map(|prop| match prop {
			Prop::Transitions(transitions) => Some(format!("{transitions:?}")),
			_ => None,
		})
		.collect()
}

#[test]
fn the_placeholder_is_the_hint_of_a_field_with_no_label_and_of_a_labelled_one_while_it_is_focused()
{
	let placeholder = |field: TextField| field.placeholder("Ada Lovelace");
	let unlabelled = Shown::unlabelled(TextField::outlined, "", placeholder);
	let input = unlabelled.props(unlabelled.input());
	assert!(input.contains(&Prop::Hint("Ada Lovelace")), "{input:?}");

	let mut labelled = Shown::new(TextField::outlined, "", placeholder);
	let input = labelled.input();
	assert!(
		!labelled.props(input).contains(&Prop::Hint("Ada Lovelace")),
		"the label is in the placeholder's place"
	);
	labelled.focus();
	let last = labelled.last();
	assert!(
		last.get(&input)
			.is_some_and(|props| props.contains(&Prop::Hint("Ada Lovelace"))),
		"{last:?}"
	);
}

#[test]
fn accessibility_services_read_the_supporting_text_with_the_label_or_in_error_as_the_error() {
	let supported = |error: bool| {
		Shown::new(TextField::filled, "", move |field| {
			field.supporting_text("Letters only").error(error)
		})
	};
	let fine = supported(false);
	let input = fine.props(fine.input());
	assert!(
		input.contains(&Prop::AccessibilityLabel("Name, Letters only")),
		"{input:?}"
	);
	assert!(
		!input
			.iter()
			.any(|prop| matches!(prop, Prop::AccessibilityError(Some(_)))),
		"{input:?}"
	);
	let in_error = supported(true);
	let input = in_error.props(in_error.input());
	for prop in [
		Prop::AccessibilityLabel("Name"),
		Prop::AccessibilityError(Some("Letters only")),
	] {
		assert!(input.contains(&prop), "{prop:?} is not in {input:?}");
	}
}

#[test]
fn a_field_wraps_its_text_onto_more_lines_unless_it_is_single_line() {
	for single_line in [false, true] {
		let shown = Shown::new(TextField::outlined, "", move |field| {
			field.when(single_line, TextField::single_line)
		});
		let input = shown.props(shown.input());
		assert_eq!(
			input.contains(&Prop::MultiLine(true)),
			!single_line,
			"single line {single_line}: {input:?}"
		);
	}
}

#[test]
fn the_app_s_style_places_and_sizes_the_field_s_box() {
	let shown = Shown::new(TextField::outlined, "", |field| {
		field.w(px(320.)).mt(px(8.))
	});
	let frames = support::frames(&shown.batches[0], 40.);
	let [x, y, width, _] = frames[0];
	assert_eq!([x, y, width], [0., 8., 320.], "{frames:?}");
}

#[test]
fn only_an_outlined_field_with_a_label_tracks_its_label_s_frame_and_cuts_a_gap_for_it() {
	let sent = |shown: &Shown, pick: &dyn Fn(&Prop<'_>) -> bool| {
		support::props(&shown.batches[0])
			.values()
			.any(|props| props.iter().any(pick))
	};
	let tracks = |prop: &Prop<'_>| matches!(prop, Prop::TrackedFrame(Some(_)));
	let gapped = |prop: &Prop<'_>| matches!(prop, Prop::BorderGapStart(_));
	let notched = Shown::new(TextField::outlined, "", |field| field);
	assert!(sent(&notched, &tracks) && sent(&notched, &gapped));
	let filled = Shown::new(TextField::filled, "", |field| field);
	assert!(
		!sent(&filled, &tracks),
		"a filled field's label cuts nothing"
	);
	let unlabelled = Shown::unlabelled(TextField::outlined, "", |field| field);
	assert!(
		!sent(&unlabelled, &gapped),
		"an outlined field with no label has its outline whole"
	);
}

#[test]
fn a_filled_field_s_input_is_under_the_line_of_its_minimized_label() {
	// At a font scale of 0.75, a line of body small is 12 dp, so the input of a field with a label
	// is 8 + 12 dp below the container's top and 8 dp above its bottom. One with no label is 16 dp
	// from each.
	for (labelled, top, bottom) in [(true, 20., 8.), (false, 16., 16.)] {
		let shown = Shown::unlabelled(TextField::filled, "", move |field| {
			field.when(labelled, |field| field.label("Name"))
		});
		let input = shown.props(shown.input());
		for prop in [
			Prop::PaddingTop(DefiniteLength::Dp(top)),
			Prop::PaddingBottom(DefiniteLength::Dp(bottom)),
		] {
			assert!(
				input.contains(&prop),
				"labelled {labelled}: {prop:?} is not in {input:?}"
			);
		}
	}
}

#[test]
fn a_single_line_field_that_its_line_makes_taller_than_its_least_height_rests_its_label_in_its_middle()
 {
	// At a font scale of 1.5, a line of body large is 36 dp and one of body small 24 dp. An
	// outlined field's container is then 16 + 36 + 16 dp tall, past its least height of 56 dp, and a
	// filled one's 8 + 24 + 36 + 8 dp.
	for (kind, rest) in [(TextField::outlined as Kind, 16.), (TextField::filled, 20.)] {
		let shown = Shown::scaled(1.5, kind, "", |field| field.label("Name").single_line());
		let label = shown.placed_label();
		assert!(
			label.contains(&Prop::InsetTop(Length::Dp(rest))),
			"the label rests {rest} dp down: {label:?}"
		);
	}
}

#[test]
fn the_outline_and_the_indicator_move_to_their_thickness_and_color_unless_the_field_is_disabled() {
	for disabled in [false, true] {
		let outlined = Shown::new(TextField::outlined, "", move |field| {
			field.disabled(disabled)
		});
		let outline = transitions(&outlined.outlined());
		assert_eq!(
			outline.contains("prop: BorderTopWidth") && outline.contains("prop: BorderColor"),
			!disabled,
			"disabled {disabled}: {outline}"
		);
		let filled = Shown::new(TextField::filled, "", move |field| field.disabled(disabled));
		let indicator = filled.with(|props| props.contains(&Prop::Height(Length::Dp(1.))));
		let indicator = transitions(&filled.props(indicator));
		assert_eq!(
			indicator.contains("prop: Height") && indicator.contains("prop: Background"),
			!disabled,
			"disabled {disabled}: {indicator}"
		);
	}
}

#[test]
fn a_focused_field_s_outline_and_indicator_are_2_dp_thick_and_they_and_its_label_in_primary() {
	let mut outlined = Shown::new(TextField::outlined, "", |field| field);
	let outline = outlined.with(|props| props.contains(&Prop::BorderGapStart(12.)));
	let label = outlined.with(|props| props.contains(&Prop::Text("Name")));
	assert!(
		outlined.props(label).contains(&Prop::TextColor(VARIANT)),
		"a field that is not focused has its label in on surface variant"
	);
	outlined.focus();
	let last = outlined.last();
	for (node, prop) in [
		(outline, Prop::BorderTopWidth(2.)),
		(outline, Prop::BorderColor(PRIMARY)),
		(label, Prop::TextColor(PRIMARY)),
	] {
		assert!(
			last.get(&node).is_some_and(|props| props.contains(&prop)),
			"{prop:?} is not set: {last:?}"
		);
	}

	let mut filled = Shown::new(TextField::filled, "", |field| field);
	let indicator = filled.with(|props| props.contains(&Prop::Height(Length::Dp(1.))));
	assert!(filled.props(indicator).contains(&Prop::Background(VARIANT)));
	filled.focus();
	let last = filled.last();
	for prop in [Prop::Height(Length::Dp(2.)), Prop::Background(PRIMARY)] {
		assert!(
			last.get(&indicator)
				.is_some_and(|props| props.contains(&prop)),
			"{prop:?} is not set: {last:?}"
		);
	}
}

#[test]
fn a_minimized_label_is_drawn_at_three_quarters_of_its_size_from_where_it_starts() {
	// Body small is 12 sp and body large 16, so the label is drawn at 0.75 of its size about its
	// middle, and moved back by half of the quarter of its width that it loses.
	let shown = Shown::new(TextField::outlined, "Ada", |field| field);
	let text = shown.with(|props| props.contains(&Prop::Text("Name")));
	let drawn = shown.props(shown.parent(text));
	for prop in [
		Prop::ScaleX(0.75),
		Prop::ScaleY(0.75),
		Prop::TranslateX(DefiniteLength::Fraction(-0.125)),
	] {
		assert!(drawn.contains(&prop), "{prop:?} is not in {drawn:?}");
	}
}
