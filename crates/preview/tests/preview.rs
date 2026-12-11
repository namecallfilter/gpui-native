//! What a preview draws of an app's screen.

use gpui::prelude::*;
use gpui::{Window, WindowOptions, div, rgb};
use gpui_native_preview::Preview;
use resvg::usvg::{Options, Tree};

struct Card;

impl Render for Card {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div()
			.flex()
			.flex_col()
			.size_full()
			.p_2()
			.bg(rgb(0x10_2030))
			.child(
				div()
					.p_1()
					.rounded_md()
					.border_2()
					.border_color(rgb(0xff_0000))
					.bg(rgb(0xff_ffff))
					.opacity(0.5)
					.text_color(rgb(0x00_0000))
					.child("Fish & <chips>"),
			)
			.child(div().hidden().bg(rgb(0x00_ff00)).child("Not shown"))
	}
}

#[test]
fn a_screen_is_drawn_as_an_svg_that_a_renderer_reads() {
	let mut preview = Preview::new(200., 100.);
	preview
		.app()
		.update(|cx| cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Card)))
		.expect("the app has no window yet");

	let svg = preview.svg();

	assert_eq!(
		svg,
		concat!(
			r##"<svg xmlns="http://www.w3.org/2000/svg" width="200" height="100" viewBox="0 0 200 100" font-family="sans-serif">"##,
			r##"<g transform="translate(0 0)"><rect x="0" y="0" width="200" height="100" fill="#102030ff"/>"##,
			r##"<g transform="translate(8 8)" opacity="0.5">"##,
			r##"<path d="M6 0H178A6 6 0 0 1 184 6V32A6 6 0 0 1 178 38H6A6 6 0 0 1 0 32V6A6 6 0 0 1 6 0Z" fill="#ffffffff"/>"##,
			r##"<g transform="translate(6 6)">"##,
			r##"<text y="12.944272" dominant-baseline="central" font-size="16" font-weight="400" fill="#000000ff">Fish &amp; &lt;chips&gt;</text>"##,
			"</g>",
			r##"<path d="M6 1H178A5 5 0 0 1 183 6V32A5 5 0 0 1 178 37H6A5 5 0 0 1 1 32V6A5 5 0 0 1 6 1Z" fill="none" stroke="#ff0000ff" stroke-width="2"/>"##,
			"</g></g></svg>\n",
		)
	);
	Tree::from_str(&svg, &Options::default()).expect("the preview writes a well-formed SVG");
}

#[test]
fn a_click_draws_the_count_it_made() {
	let mut preview = Preview::new(412., 915.);
	let app = preview.app();
	app.update(counter::open)
		.expect("the app has no window yet");
	assert_eq!(texts(&preview.svg())[0], "Count: 0");

	let app = preview.app();
	let add_one = app
		.find_tag("add-one")
		.expect("the counter shows its add-one button");
	app.click(add_one);

	assert_eq!(texts(&preview.svg())[0], "Count: 1");
}

const CAPTION: &str = "Every text on this screen is an Android view, placed by a layout that runs on the main thread.";

struct Caption;

impl Render for Caption {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div().size_full().p_4().child(CAPTION)
	}
}

#[test]
fn a_text_wider_than_the_screen_is_drawn_on_several_lines() {
	let mut preview = Preview::new(200., 600.);
	preview
		.app()
		.update(|cx| cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Caption)))
		.expect("the app has no window yet");

	let svg = preview.svg();

	let lines = texts(&svg);
	assert!(lines.len() > 2, "{lines:?}");
	assert_eq!(lines.join(" "), CAPTION);
}

/// The text of each `text` element of `svg`, in order.
fn texts(svg: &str) -> Vec<&str> {
	let ends = svg.match_indices("</text>").map(|(end, _)| end);
	let text = |end| {
		let (_, text) = svg[..end]
			.rsplit_once('>')
			.expect("a text element has a start tag");
		text
	};
	ends.map(text).collect()
}
