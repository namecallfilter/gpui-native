//! The example's button focuses the email field, which the host is told to focus, and the screen
//! says which field has focus however it moved.

use gpui::native::{NodeId, TestApp};
use gpui_native_wire::{Batch, Op, Prop, PropChange};

// The root is node 0 and the three lines of text are nodes 1 to 3. Each field and button is in a
// node of its own, and its label follows it.
const NAME: NodeId = NodeId(5);
const EMAIL: NodeId = NodeId(8);
const FOCUS_EMAIL: NodeId = NodeId(14);
const CLEAR_FOCUS: NodeId = NodeId(17);

/// The texts set and the nodes focused by the batches submitted since the last call.
fn changes(app: &mut TestApp) -> (Vec<String>, Vec<NodeId>) {
	let mut texts = Vec::new();
	let mut focused = Vec::new();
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
				Op::Focus { node } => focused.push(node),
				_ => {}
			}
		}
	}
	(texts, focused)
}

#[test]
fn the_screen_says_which_field_has_focus_and_the_button_focuses_the_email_field() {
	let mut app = TestApp::new();
	app.update(focus::open).expect("the app has no window yet");
	assert_eq!(changes(&mut app).0[..3], [
		"Focused: none",
		"Window: inactive, lost focus 0 times",
		"Last focused: none, last blurred: none"
	]);

	app.window_active(true);
	assert_eq!(changes(&mut app).0, ["Window: active, lost focus 0 times"]);

	app.focus_changed(Some(NAME));
	assert_eq!(changes(&mut app).0, [
		"Focused: Name",
		"Last focused: Name, last blurred: none"
	]);

	app.click(FOCUS_EMAIL);
	assert_eq!(
		changes(&mut app),
		(
			vec![
				"Focused: Email".to_owned(),
				"Last focused: Email, last blurred: Name".to_owned()
			],
			vec![EMAIL]
		)
	);

	app.click(CLEAR_FOCUS);
	assert_eq!(changes(&mut app).0, [
		"Focused: none",
		"Last focused: Email, last blurred: Email"
	]);

	app.window_active(false);
	assert_eq!(changes(&mut app).0, [
		"Window: inactive, lost focus 1 times"
	]);
}
