//! The screen says what the user has typed in each input and how many edits of the message the app
//! heard, the send key sends the message and clears it, inserting puts a smiley in the place of what
//! is selected of the message, and starting over clears every input whatever the user has typed in
//! it.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

// The root is node 0 and what scrolls above the buttons is node 1, with the five lines of text in
// it as nodes 2 to 6, the box that outlines the message as node 7 and the inputs after it. Each
// button follows, with its label after it.
const MESSAGE: NodeId = NodeId(8);
const PASSWORD: NodeId = NodeId(9);
const NOTES: NodeId = NodeId(10);
const INSERT_SMILEY: NodeId = NodeId(13);
const START_OVER: NodeId = NodeId(15);

/// The texts shown and the texts the inputs are given, with whether each is forced, by the
/// batches submitted since the last call.
fn changes(app: &mut TestApp) -> (Vec<String>, Vec<(NodeId, String, bool)>) {
	let mut texts = Vec::new();
	let mut given = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			match op {
				Op::SetProps { props, .. } => {
					for change in props {
						if let PropChange::Set(Prop::Text(text)) = change {
							texts.push(text.to_owned());
						}
					}
				}
				Op::SetText {
					node, forced, text, ..
				} => given.push((node, text.to_owned(), forced)),
				_ => {}
			}
		}
	}
	(texts, given)
}

#[test]
fn the_screen_says_what_is_typed_and_sending_or_clearing_empties_an_input() {
	let mut app = TestApp::new();
	app.update(input::open).expect("the app has no window yet");
	let (texts, given) = changes(&mut app);
	assert_eq!(texts[..5], [
		"Message: ",
		"Sent: ",
		"Password: 0 characters",
		"Notes: 0 lines",
		"Message edits: 0"
	]);
	assert_eq!(given, [
		(MESSAGE, String::new(), true),
		(PASSWORD, String::new(), true),
		(NOTES, String::new(), true)
	]);

	app.edit_text(MESSAGE, 1, "hi");
	app.edit_text(PASSWORD, 1, "secret");
	app.edit_text(NOTES, 1, "a\nb");
	assert_eq!(changes(&mut app).0, [
		"Message: hi",
		"Message edits: 1",
		"Password: 6 characters",
		"Notes: 2 lines"
	]);

	app.submit_text(MESSAGE, 1, "hi");
	assert_eq!(
		changes(&mut app),
		(vec!["Message: ".to_owned(), "Sent: hi".to_owned()], vec![(
			MESSAGE,
			String::new(),
			false
		)])
	);

	app.edit_text(NOTES, 2, "a\nbc");
	app.click(START_OVER);
	assert_eq!(
		changes(&mut app),
		(
			vec![
				"Sent: ".to_owned(),
				"Password: 0 characters".to_owned(),
				"Notes: 0 lines".to_owned(),
				"Message edits: 0".to_owned()
			],
			vec![
				(MESSAGE, String::new(), true),
				(PASSWORD, String::new(), true),
				(NOTES, String::new(), true)
			]
		)
	);
}

#[test]
fn inserting_puts_a_smiley_in_the_place_of_the_selection_and_the_cursor_after_it() {
	let mut app = TestApp::new();
	app.update(input::open).expect("the app has no window yet");
	app.edit_text(MESSAGE, 1, "hello");
	app.select_text(MESSAGE, 1, 1..3);
	changes(&mut app);

	app.click(INSERT_SMILEY);
	assert_eq!(
		changes(&mut app),
		(vec!["Message: h:)lo".to_owned()], vec![(
			MESSAGE,
			"h:)lo".to_owned(),
			false
		)])
	);
	app.click(INSERT_SMILEY);
	assert_eq!(
		changes(&mut app).1,
		[(MESSAGE, "h:):)lo".to_owned(), false)],
		"the cursor is after the smiley the app put in"
	);
}
