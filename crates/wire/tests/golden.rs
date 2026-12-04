//! Pins the byte format. A change that fails here changes what an already-built host reads, so it
//! needs a new `WIRE_VERSION`.

use gpui_native_wire::{
	AttachmentId, Batch, BatchSeq, BatchWriter, ClickSource, DecodeError, DecodeErrorKind,
	DefiniteLength, Display, Header, Length, NodeId, NodeKind, PointerPhase, Prop, PropChange,
	PropId, Rgba, WIRE_VERSION,
};

const HEADER: Header = Header {
	attachment: AttachmentId(7),
	seq: BatchSeq(0x0102),
};

#[rustfmt::skip]
const HEADER_BYTES: [u8; 12] = [
	6, 0, 0, 0,
	7, 0, 0, 0,
	2, 1, 0, 0,
];

/// A container holding the text "hi", as a first render sends it.
fn hello() -> Vec<u8> {
	let mut writer = BatchWriter::new(Vec::new(), HEADER);
	writer.create(NodeId(0), NodeKind::Container);
	writer.create(NodeId(1), NodeKind::Text);
	writer.set_props(NodeId(0), [
		PropChange::Set(Prop::Display(Display::Flex)),
		PropChange::Set(Prop::Width(Length::Fraction(1.0))),
		PropChange::Set(Prop::Height(Length::Auto)),
		PropChange::Set(Prop::PaddingTop(DefiniteLength::Dp(8.0))),
		PropChange::Set(Prop::Background(Rgba(0x1122_33ff))),
	]);
	writer.set_props(NodeId(1), [
		PropChange::Set(Prop::Text("hi")),
		PropChange::Set(Prop::TextSize(16.0)),
	]);
	writer.set_children(NodeId(0), &[NodeId(1)]);
	writer.set_root(NodeId(0));
	writer.finish()
}

#[rustfmt::skip]
const HELLO_OPS: &[u8] = &[
	// Create 0 Container
	1, 0, 0, 0, 0, 0,
	// Create 1 Text
	1, 1, 0, 0, 0, 1,
	// SetProps 0
	3, 0, 0, 0, 0,
	1, 0, 1,                          // Display = Flex
	4, 0, 2, 0x00, 0x00, 0x80, 0x3f,  // Width = Fraction(1.0)
	5, 0, 0,                          // Height = Auto
	6, 0, 1, 0x00, 0x00, 0x00, 0x41,  // PaddingTop = Dp(8.0)
	10, 0, 0xff, 0x33, 0x22, 0x11,    // Background
	0, 0,
	// SetProps 1
	3, 1, 0, 0, 0,
	11, 0, 2, 0, 0, 0, b'h', b'i',    // Text = "hi"
	13, 0, 0x00, 0x00, 0x80, 0x41,    // TextSize = 16.0
	0, 0,
	// SetChildren 0 [1]
	4, 0, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0,
	// SetRoot 0
	5, 0, 0, 0, 0,
];

fn debug_ops(bytes: &[u8]) -> Vec<String> {
	let batch = Batch::parse(bytes).expect("the test wrote a well-formed batch");
	batch.ops().map(|op| format!("{op:?}")).collect()
}

#[test]
fn first_render_has_the_pinned_bytes() {
	assert_eq!(WIRE_VERSION, 6, "these bytes are version 6");
	let bytes = hello();
	let (header, ops) = bytes.split_at(HEADER_BYTES.len());
	assert_eq!(header, HEADER_BYTES);
	assert_eq!(ops, HELLO_OPS);
}

#[test]
fn first_render_decodes_to_the_ops_that_were_written() {
	let bytes = hello();
	assert_eq!(Batch::parse(&bytes).unwrap().header(), HEADER);
	assert_eq!(debug_ops(&bytes), [
		"Create { node: NodeId(0), kind: Container }",
		"Create { node: NodeId(1), kind: Text }",
		"SetProps { node: NodeId(0), props: [Set(Display(Flex)), Set(Width(Fraction(1.0))), Set(Height(Auto)), \
		 Set(PaddingTop(Dp(8.0))), Set(Background(Rgba(0x112233ff)))] }",
		"SetProps { node: NodeId(1), props: [Set(Text(\"hi\")), Set(TextSize(16.0))] }",
		"SetChildren { node: NodeId(0), children: [NodeId(1)] }",
		"SetRoot { node: NodeId(0) }",
	]);
}

#[test]
fn a_reset_is_the_prop_id_with_the_high_bit_and_no_value() {
	let mut writer = BatchWriter::new(Vec::new(), HEADER);
	writer.set_props(NodeId(3), [
		PropChange::Reset(PropId::Background),
		PropChange::Set(Prop::FlexGrow(1.0)),
	]);
	let bytes = writer.finish();
	#[rustfmt::skip]
	assert_eq!(bytes[HEADER_BYTES.len()..], [
		3, 3, 0, 0, 0,
		10, 0x80,
		3, 0, 0x00, 0x00, 0x80, 0x3f,
		0, 0,
	]);
	assert_eq!(debug_ops(&bytes), [
		"SetProps { node: NodeId(3), props: [Reset(Background), Set(FlexGrow(1.0))] }"
	]);
}

#[test]
fn a_bool_is_one_byte() {
	let mut writer = BatchWriter::new(Vec::new(), HEADER);
	writer.set_props(NodeId(3), [PropChange::Set(Prop::Clickable(true))]);
	let bytes = writer.finish();
	#[rustfmt::skip]
	assert_eq!(bytes[HEADER_BYTES.len()..], [
		3, 3, 0, 0, 0,
		14, 0, 1,
		0, 0,
	]);
	assert_eq!(debug_ops(&bytes), [
		"SetProps { node: NodeId(3), props: [Set(Clickable(true))] }"
	]);
}

#[test]
fn an_option_is_a_bool_and_then_its_value_if_it_has_one() {
	let mut writer = BatchWriter::new(Vec::new(), HEADER);
	writer.set_props(NodeId(3), [PropChange::Set(Prop::PressedBackground(Some(
		Rgba(0x1122_33ff),
	)))]);
	writer.set_props(NodeId(4), [PropChange::Set(Prop::PressedBackground(None))]);
	let bytes = writer.finish();
	#[rustfmt::skip]
	assert_eq!(bytes[HEADER_BYTES.len()..], [
		3, 3, 0, 0, 0,
		15, 0, 1, 0xff, 0x33, 0x22, 0x11,
		0, 0,
		3, 4, 0, 0, 0,
		15, 0, 0,
		0, 0,
	]);
	assert_eq!(debug_ops(&bytes), [
		"SetProps { node: NodeId(3), props: [Set(PressedBackground(Some(Rgba(0x112233ff))))] }",
		"SetProps { node: NodeId(4), props: [Set(PressedBackground(None))] }",
	]);
}

#[test]
fn a_click_source_is_one_of_three_codes() {
	assert_eq!(ClickSource::from_code(0), Some(ClickSource::Touch));
	assert_eq!(ClickSource::from_code(1), Some(ClickSource::Keyboard));
	assert_eq!(ClickSource::from_code(2), Some(ClickSource::Accessibility));
	assert_eq!(ClickSource::from_code(3), None);
}

#[test]
fn a_pointer_phase_is_one_of_four_codes() {
	assert_eq!(PointerPhase::from_code(0), Some(PointerPhase::Down));
	assert_eq!(PointerPhase::from_code(1), Some(PointerPhase::Move));
	assert_eq!(PointerPhase::from_code(2), Some(PointerPhase::Up));
	assert_eq!(PointerPhase::from_code(3), Some(PointerPhase::Cancel));
	assert_eq!(PointerPhase::from_code(4), None);
}

#[test]
fn delete_is_its_code_and_the_node() {
	let mut writer = BatchWriter::new(Vec::new(), HEADER);
	writer.delete(NodeId(0x0a0b_0c0d));
	let bytes = writer.finish();
	assert_eq!(bytes[HEADER_BYTES.len()..], [2, 0x0d, 0x0c, 0x0b, 0x0a]);
	assert_eq!(debug_ops(&bytes), ["Delete { node: NodeId(168496141) }"]);
}

#[test]
fn a_batch_can_hold_only_a_command() {
	let mut writer = BatchWriter::new(Vec::new(), HEADER);
	writer.focus(NodeId(9));
	let bytes = writer.finish();
	assert_eq!(bytes[HEADER_BYTES.len()..], [6, 9, 0, 0, 0]);
	assert_eq!(debug_ops(&bytes), ["Focus { node: NodeId(9) }"]);
}

#[test]
fn scroll_to_is_its_code_the_node_and_two_floats() {
	let mut writer = BatchWriter::new(Vec::new(), HEADER);
	writer.scroll_to(NodeId(9), 1., -2.);
	let bytes = writer.finish();
	assert_eq!(bytes[HEADER_BYTES.len()..], [
		7, 9, 0, 0, 0, 0x00, 0x00, 0x80, 0x3f, 0x00, 0x00, 0x00, 0xc0
	]);
	assert_eq!(debug_ops(&bytes), [
		"ScrollTo { node: NodeId(9), x: 1.0, y: -2.0 }"
	]);
}

#[test]
fn a_batch_with_no_ops_is_valid() {
	let bytes = BatchWriter::new(Vec::new(), HEADER).finish();
	assert_eq!(bytes, HEADER_BYTES);
	assert_eq!(debug_ops(&bytes), [""; 0]);
}

#[test]
fn the_writer_clears_the_buffer_it_reuses() {
	let reused = BatchWriter::new(hello(), HEADER).finish();
	assert_eq!(reused, HEADER_BYTES);
}

#[test]
fn the_writer_is_empty_until_its_first_op() {
	let mut writer = BatchWriter::new(hello(), HEADER);
	assert!(
		writer.is_empty(),
		"the header and a reused buffer's old bytes are not ops"
	);
	writer.set_root(NodeId(0));
	assert!(!writer.is_empty(), "`SetRoot` is an op");
}

#[test]
fn a_batch_cut_short_is_rejected_unless_the_cut_is_between_ops() {
	let bytes = hello();
	let op_ends = [12, 18, 24, 57, 78, 91, 96];
	assert_eq!(
		bytes.len(),
		96,
		"`op_ends` lists the end of every op in the hello batch"
	);
	for len in 0..=bytes.len() {
		let result = Batch::parse(&bytes[..len]).map(|batch| batch.ops().count());
		if let Some(ops) = op_ends.iter().position(|&end| end == len) {
			assert_eq!(
				result,
				Ok(ops),
				"a batch cut after {ops} ops, at byte {len}, is whole"
			);
		} else {
			let kind = result
				.expect_err("a batch cut inside an op is not whole")
				.kind;
			assert_eq!(kind, DecodeErrorKind::Truncated, "cut at byte {len}");
		}
	}
}

#[test]
fn a_cut_is_reported_at_the_read_that_ran_out() {
	let bytes = hello();
	let truncated_at = |offset| DecodeError {
		offset,
		kind: DecodeErrorKind::Truncated,
	};
	// The first op's node id starts at byte 13.
	assert_eq!(Batch::parse(&bytes[..14]), Err(truncated_at(13)));
	// The first prop id of the first `SetProps` starts at byte 29.
	assert_eq!(Batch::parse(&bytes[..30]), Err(truncated_at(29)));
	// The text's two bytes start at byte 68.
	assert_eq!(Batch::parse(&bytes[..69]), Err(truncated_at(68)));
}

fn parse_error(header: [u8; 12], ops: &[u8]) -> DecodeError {
	let bytes = [&header[..], ops].concat();
	Batch::parse(&bytes).expect_err("the batch is malformed")
}

#[test]
fn another_wire_version_is_rejected() {
	let mut header = HEADER_BYTES;
	header[0] = 1;
	assert_eq!(parse_error(header, &[]), DecodeError {
		offset: 0,
		kind: DecodeErrorKind::UnsupportedVersion { found: 1 },
	});
}

#[test]
fn unknown_codes_are_rejected_where_they_occur() {
	let unknown = |type_name, code| DecodeErrorKind::UnknownCode { type_name, code };
	let cases: [(&[u8], usize, DecodeErrorKind); 8] = [
		(&[0, 0, 0, 0, 0], 12, unknown("OpCode", 0)),
		(&[1, 0, 0, 0, 0, 200], 17, unknown("NodeKind", 200)),
		(&[3, 0, 0, 0, 0, 0xff, 0x7f], 17, unknown("PropId", 0x7fff)),
		(&[3, 0, 0, 0, 0, 1, 0, 9], 19, unknown("Display", 9)),
		(&[3, 0, 0, 0, 0, 4, 0, 3], 19, unknown("LengthTag", 3)),
		// A padding is never automatic.
		(&[3, 0, 0, 0, 0, 6, 0, 0], 19, unknown("DefiniteLength", 0)),
		(&[3, 0, 0, 0, 0, 14, 0, 2], 19, unknown("bool", 2)),
		(&[3, 0, 0, 0, 0, 16, 0, 3], 19, unknown("PointerEvents", 3)),
	];
	for (ops, offset, kind) in cases {
		assert_eq!(parse_error(HEADER_BYTES, ops), DecodeError { offset, kind });
	}
}

#[test]
fn a_reset_of_an_unknown_prop_is_rejected() {
	let error = parse_error(HEADER_BYTES, &[3, 0, 0, 0, 0, 0xff, 0xff]);
	assert_eq!(error.kind, DecodeErrorKind::UnknownCode {
		type_name: "PropId",
		code: 0xffff,
	});
}

#[test]
fn text_that_is_not_utf8_is_rejected() {
	let error = parse_error(HEADER_BYTES, &[3, 0, 0, 0, 0, 11, 0, 1, 0, 0, 0, 0xff]);
	assert_eq!(error, DecodeError {
		offset: 19,
		kind: DecodeErrorKind::InvalidUtf8,
	});
}

#[test]
fn a_child_count_larger_than_the_batch_is_rejected() {
	// 0x4000_0001 children: the byte length wraps to 4 in 32 bits, which is what follows.
	let error = parse_error(HEADER_BYTES, &[4, 0, 0, 0, 0, 1, 0, 0, 0x40, 1, 0, 0, 0]);
	assert_eq!(error, DecodeError {
		offset: 21,
		kind: DecodeErrorKind::Truncated,
	});
}
