//! The example builds against the crate the way an app does, and its styles reach the host.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange, TextAlign};

// The root is node 0, and each text is in an element of its own: the one of the button, the
// sixteen that keep their style and the three that the button gives another.
const RESTYLE_BUTTON: NodeId = NodeId(1);

/// The one batch submitted since the last call.
fn batch(app: &mut TestApp) -> Vec<u8> {
	let mut batches = app.take_batches();
	assert_eq!(batches.len(), 1, "expected one batch");
	batches.remove(0)
}

#[test]
fn each_text_is_sent_the_style_it_is_given() {
	let mut app = TestApp::new();
	app.update(text::open).expect("the app has no window yet");

	let bytes = batch(&mut app);
	let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
	let mut texts = Vec::new();
	for op in batch.ops() {
		let Op::SetProps { mut props, .. } = op else {
			continue;
		};
		if let Some(PropChange::Set(Prop::Text(_))) = props.next() {
			let style = props.map(|change| match change {
				PropChange::Set(prop) => prop,
				PropChange::Reset(id) => panic!("a new node has no {id:?} to reset"),
			});
			texts.push(style.collect::<Vec<_>>());
		}
	}
	assert_eq!(texts.len(), 20, "the screen has twenty texts");
	assert_eq!(texts[1], []);
	assert_eq!(texts[2], [Prop::FontWeight(700.)]);
	assert_eq!(texts[3], [Prop::FontItalic(true)]);
	assert_eq!(texts[4], [Prop::FontFamily("monospace")]);
	assert_eq!(texts[6], [Prop::LineHeight(2.5)]);
	assert_eq!(texts[7], [Prop::TextSize(20.), Prop::LineHeight(2.)]);
	assert_eq!(texts[8], [Prop::TextAlign(TextAlign::Center)]);
	assert_eq!(texts[9], [Prop::TextAlign(TextAlign::End)]);
	assert_eq!(texts[10], [Prop::TextWrap(false)]);
	assert_eq!(texts[11], [Prop::TextWrap(false)]);
	assert_eq!(texts[12], [Prop::TextWrap(false), Prop::TextEllipsis(true)]);
	assert_eq!(texts[13], [Prop::LineClamp(Some(2))]);
	assert_eq!(texts[14], [
		Prop::TextEllipsis(true),
		Prop::LineClamp(Some(2))
	]);
	assert_eq!(texts[15], [Prop::Underline(true)]);
	assert_eq!(texts[16], [Prop::Strikethrough(true)]);
	assert_eq!(texts[17], []);
	assert_eq!(texts[18], []);
	assert_eq!(texts[19], []);
}

#[test]
fn the_button_gives_three_texts_another_style_and_takes_it_back() {
	let mut app = TestApp::new();
	app.update(text::open).expect("the app has no window yet");
	app.take_batches();
	let mut restyle = || {
		app.click(RESTYLE_BUTTON);
		let bytes = batch(&mut app);
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		batch.ops().map(|op| format!("{op:?}")).collect::<Vec<_>>()
	};

	assert_eq!(restyle(), [
		"SetProps { node: NodeId(36), props: [Set(FontWeight(700.0))] }",
		"SetProps { node: NodeId(38), props: [Set(LineHeight(2.5))] }",
		"SetProps { node: NodeId(40), props: [Set(TextAlign(Center)), Set(Underline(true))] }",
	]);
	assert_eq!(restyle(), [
		"SetProps { node: NodeId(36), props: [Reset(FontWeight)] }",
		"SetProps { node: NodeId(38), props: [Reset(LineHeight)] }",
		"SetProps { node: NodeId(40), props: [Reset(TextAlign), Reset(Underline)] }",
	]);
}
