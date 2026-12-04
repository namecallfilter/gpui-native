//! The example builds against the crate the way an app does, and its styles reach the host.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange, Rgba, TextAlign, TextRun, TextRunsBuf};

// The root is node 0, and each text is in an element of its own, which is the node before the
// text's: the button's, and then those of the other texts in the order they are on the screen.
const RESTYLE_BUTTON: NodeId = NodeId(1);

fn runs<const N: usize>(runs: [TextRun<'_>; N]) -> TextRunsBuf {
	let mut buf = TextRunsBuf::default();
	for run in &runs {
		buf.push(run);
	}
	buf
}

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
	assert_eq!(texts.len(), 32, "the screen has thirty-two texts");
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

	let bold = |start, end| TextRun {
		font_weight: Some(700.),
		..TextRun::new(start, end)
	};
	let yellow = Rgba(0xffff_00ff);
	let expected = [
		runs([bold(0, 22)]),
		runs([bold(0, 6)]),
		runs([TextRun {
			font_family: Some("monospace"),
			..TextRun::new(0, 8)
		}]),
		runs([TextRun {
			font_italic: Some(true),
			..TextRun::new(0, 8)
		}]),
		runs([TextRun {
			text_color: Some(Rgba(0xff00_00ff)),
			..TextRun::new(0, 3)
		}]),
		runs([]),
		runs([TextRun {
			text_background: Some(yellow),
			..TextRun::new(6, 12)
		}]),
		runs([TextRun {
			underline: Some(true),
			..TextRun::new(0, 10)
		}]),
		runs([TextRun {
			strikethrough: Some(true),
			..TextRun::new(0, 6)
		}]),
		runs([TextRun {
			underline: Some(false),
			..TextRun::new(0, 14)
		}]),
		runs([bold(0, 22)]),
		runs([]),
	];
	for (text, expected) in texts[20..].iter().zip(&expected) {
		let sent = text.iter().find_map(|prop| match prop {
			Prop::TextRuns(sent) => Some(*sent),
			_ => None,
		});
		let sent = sent.map(|sent| sent.iter().collect::<Vec<_>>());
		let expected: Vec<_> = expected.as_runs().iter().collect();
		assert_eq!(sent.unwrap_or_default(), expected);
	}
	assert_eq!(texts[23][0], Prop::FontFamily("monospace"));
	assert_eq!(texts[25], [Prop::TextBackground(yellow)]);
	assert_eq!(texts[29][0], Prop::Underline(true));
}

#[test]
fn the_button_gives_texts_another_style_other_words_or_other_runs_and_takes_them_back() {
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
		"SetProps { node: NodeId(62), props: [Set(Text(\"Sphinx of black quartz\"))] }",
		"SetProps { node: NodeId(64), props: [Set(TextRuns([TextRun { start: 0, end: 22, text_color: \
		 None, text_background: None, font_weight: Some(700.0), font_italic: None, font_family: \
		 None, underline: None, strikethrough: None }]))] }",
	]);
	assert_eq!(restyle(), [
		"SetProps { node: NodeId(36), props: [Reset(FontWeight)] }",
		"SetProps { node: NodeId(38), props: [Reset(LineHeight)] }",
		"SetProps { node: NodeId(40), props: [Reset(TextAlign), Reset(Underline)] }",
		"SetProps { node: NodeId(62), props: [Set(Text(\"SPHINX OF BLACK QUARTZ\"))] }",
		"SetProps { node: NodeId(64), props: [Reset(TextRuns)] }",
	]);
}
