//! The batches a test app submitted, as the tests that compare whole batches read them.

use gpui::native::TestApp;
use gpui_native_wire::Batch;

/// The ops of each batch submitted since the last call.
pub fn batches(app: &mut TestApp) -> Vec<Vec<String>> {
	let ops = |bytes: &Vec<u8>| {
		let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
		batch.ops().map(|op| format!("{op:?}")).collect()
	};
	app.take_batches().iter().map(ops).collect()
}
