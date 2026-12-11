//! Writes the counter example's screen after a click on "Add one" to standard output, as an SVG:
//! `cargo run -p gpui-native-preview --example counter > counter.svg`.

use std::io::{self, Write};

use gpui_native_preview::Preview;

fn main() -> io::Result<()> {
	let mut preview = Preview::new(412., 915.);
	let app = preview.app();
	app.update(counter::open)
		.expect("the app has no window yet");
	let add_one = app
		.find_tag("add-one")
		.expect("the counter shows its add-one button");
	app.click(add_one);
	io::stdout().write_all(preview.svg().as_bytes())
}
