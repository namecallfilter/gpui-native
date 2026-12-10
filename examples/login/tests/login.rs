//! The example's inputs tell the host what autofill services may fill them with.

use gpui::native::TestApp;
use gpui_native_wire::{Batch, Op, Prop, PropChange};

#[test]
fn each_input_has_the_autofill_hints_of_what_it_holds() {
	let mut app = TestApp::new();
	app.update(login::open).expect("the app has no window yet");

	let mut hints = Vec::new();
	for bytes in app.take_batches() {
		let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
		for op in batch.ops() {
			let Op::SetProps { props, .. } = op else {
				continue;
			};
			for change in props {
				if let PropChange::Set(Prop::AutofillHints(names)) = change {
					hints.push(names.to_owned());
				}
			}
		}
	}
	assert_eq!(hints, ["username emailAddress", "password"]);
}
