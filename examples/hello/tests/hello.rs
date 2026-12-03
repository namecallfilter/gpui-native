//! The example builds against the crate the way an app does, and its screen reaches the host.

use gpui::native::TestApp;
use gpui_native_wire::{Batch, Op, Prop, PropChange};

#[test]
fn the_screen_shows_the_greeting_and_the_caption() {
	let mut app = TestApp::new();
	app.update(|cx| hello::open("Android".into(), cx))
		.expect("the app has no window yet");

	let batches = app.take_batches();
	let [bytes] = batches.as_slice() else {
		panic!("expected one batch, got {}", batches.len());
	};
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let mut texts = Vec::new();
	for op in batch.ops() {
		let Op::SetProps { props, .. } = op else {
			continue;
		};
		for change in props {
			if let PropChange::Set(Prop::Text(text)) = change {
				texts.push(text);
			}
		}
	}
	assert_eq!(texts, [
		"Hello, Android!",
		"Every node on this screen is an Android view, placed by a layout that runs on the main thread."
	]);
}
