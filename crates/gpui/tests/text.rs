//! The text style a text resolves to reaches the host as the props of its node.

mod batches;
mod support;

use gpui::native::TestApp;
use gpui::prelude::*;
use gpui::{AnyElement, FontWeight, div, px, relative, rems};

/// The props that the one text of `build`'s tree is created with.
fn text_props(build: fn() -> AnyElement) -> String {
	let mut app = TestApp::new();
	support::open(&mut app, build);
	let ops = batches::batches(&mut app).concat();
	let mut props = ops.iter().filter(|op| op.contains("Set(Text("));
	let text = props.next().expect("the tree has a text");
	assert_eq!(props.next(), None, "the tree has one text");
	text.clone()
}

#[test]
fn a_text_is_sent_each_part_of_its_style_that_is_not_the_default() {
	let props = text_props(|| {
		div()
			.font_weight(FontWeight::BOLD)
			.italic()
			.font_family("monospace")
			.line_height(relative(1.25))
			.text_center()
			.whitespace_nowrap()
			.line_clamp(3)
			.underline()
			.child("styled")
			.into_any_element()
	});
	assert_eq!(
		props,
		"SetProps { node: NodeId(1), props: [Set(Text(\"styled\")), Set(FontWeight(700.0)), \
		 Set(FontItalic(true)), Set(FontFamily(\"monospace\")), Set(LineHeight(1.25)), \
		 Set(TextAlign(Center)), Set(TextWrap(false)), Set(LineClamp(Some(3))), \
		 Set(Underline(true))] }"
	);

	let props = text_props(|| {
		div()
			.text_ellipsis()
			.line_through()
			.child("cut")
			.into_any_element()
	});
	assert_eq!(
		props,
		"SetProps { node: NodeId(1), props: [Set(Text(\"cut\")), Set(TextEllipsis(true)), \
		 Set(Strikethrough(true))] }"
	);
}

#[test]
fn text_aligned_to_the_right_is_sent_as_aligned_to_its_end() {
	let props = text_props(|| div().text_right().child("right").into_any_element());
	assert_eq!(
		props,
		"SetProps { node: NodeId(1), props: [Set(Text(\"right\")), Set(TextAlign(End))] }"
	);
}

#[test]
fn a_line_height_is_sent_as_a_multiple_of_the_text_size() {
	let pixels = text_props(|| {
		div()
			.text_size(px(20.))
			.line_height(px(30.))
			.child("pixels")
			.into_any_element()
	});
	assert_eq!(
		pixels,
		"SetProps { node: NodeId(1), props: [Set(Text(\"pixels\")), Set(TextSize(20.0)), \
		 Set(LineHeight(1.5))] }"
	);

	let rems = text_props(|| div().line_height(rems(2.)).child("rems").into_any_element());
	assert_eq!(
		rems,
		"SetProps { node: NodeId(1), props: [Set(Text(\"rems\")), Set(LineHeight(2.0))] }"
	);
}

#[test]
fn text_of_no_size_has_lines_of_no_height() {
	let props = text_props(|| {
		div()
			.text_size(px(0.))
			.line_height(px(30.))
			.child("unseen")
			.into_any_element()
	});
	assert_eq!(
		props,
		"SetProps { node: NodeId(1), props: [Set(Text(\"unseen\")), Set(TextSize(0.0)), \
		 Set(LineHeight(0.0))] }"
	);
}

#[test]
fn a_line_clamp_is_at_most_what_a_host_can_count() {
	let props = text_props(|| div().line_clamp(usize::MAX).child("all").into_any_element());
	assert_eq!(
		props,
		"SetProps { node: NodeId(1), props: [Set(Text(\"all\")), Set(LineClamp(Some(2147483647)))] }"
	);
}

#[test]
fn a_text_whose_style_changes_is_sent_what_changed() {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, || {
		div()
			.italic()
			.underline()
			.child("changing")
			.into_any_element()
	});
	app.take_batches();

	support::show(&mut app, &screen, || {
		div()
			.font_weight(FontWeight::BOLD)
			.underline()
			.child("changing")
			.into_any_element()
	});
	assert_eq!(batches::batches(&mut app), [[
		"SetProps { node: NodeId(1), props: [Set(FontWeight(700.0)), Reset(FontItalic)] }"
	]]);
}
