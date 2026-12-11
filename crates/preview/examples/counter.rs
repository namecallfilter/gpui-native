//! Writes the counter example's screen after a click on "Add one" to standard output, as an SVG:
//! `cargo run -p gpui-native-preview --example counter > counter.svg`.

use std::io::{self, Write};
use std::thread;

use gpui_native_preview::Preview;

/// The stack of the thread that Android runs the app on, Rust's default for a spawned thread. A
/// debug build of the engine takes more than the 1 MiB that Windows gives a main thread.
const APP_STACK: usize = 2 << 20;

fn main() -> io::Result<()> {
	let preview = thread::Builder::new().stack_size(APP_STACK).spawn(|| {
		let mut preview = Preview::new(412., 915.);
		let app = preview.app();
		app.update(counter::open)
			.expect("the app has no window yet");
		let add_one = app
			.find_tag("add-one")
			.expect("the counter shows its add-one button");
		app.click(add_one);
		preview.svg()
	})?;
	let svg = preview.join().expect("the preview does not panic");
	io::stdout().write_all(svg.as_bytes())
}
