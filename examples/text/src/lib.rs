//! Text in each of the styles an app can give it, and two texts that a button gives another style.

use gpui::prelude::*;
use gpui::{
	App, Application, Div, FontWeight, Result, Window, WindowHandle, WindowOptions, div, px,
	relative, rgb, white,
};

/// More words than fit on two lines of a phone.
const LONG: &str = "Sphinx of black quartz, judge my vow, and then judge it again for as long as \
                    it takes to fill more lines than this text is given on any screen.";

/// A line of more words than fit across a phone, and a short one.
const TWO_LINES: &str = "Sphinx of black quartz, judge my vow, and then judge it again for as \
                         long as it takes to fill this line.\nEnd";

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Text {
	restyled: bool,
}

impl Render for Text {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let restyle = cx.listener(|text: &mut Self, _, _, cx| {
			text.restyled = !text.restyled;
			cx.notify();
		});
		div()
			.id("texts")
			.size_full()
			.overflow_y_scroll()
			.p_4()
			.bg(white())
			.child(
				div()
					.id("restyle")
					.p_3()
					.bg(rgb(0xe3_e5e8))
					.active(|style| style.bg(rgb(0xc4_c9ce)))
					.on_click(restyle)
					.child("Restyle"),
			)
			.child(as_wide_as_it_is().child("Sphinx of black quartz"))
			.child(
				as_wide_as_it_is()
					.font_weight(FontWeight::BOLD)
					.child("Sphinx of black quartz"),
			)
			.child(div().italic().child("Sphinx of black quartz"))
			.child(
				as_wide_as_it_is()
					.font_family("monospace")
					.child("iiiiiiii"),
			)
			.child(
				as_wide_as_it_is()
					.font_family("monospace")
					.child("mmmmmmmm"),
			)
			.child(div().line_height(px(40.)).child("Forty high"))
			.child(
				div()
					.text_size(px(20.))
					.line_height(relative(2.))
					.child("Twice its size"),
			)
			.child(div().text_center().child("Center"))
			.child(div().text_right().child("Right"))
			.child(as_wide_as_it_is().whitespace_nowrap().child(LONG))
			.child(div().whitespace_nowrap().child(TWO_LINES))
			.child(div().truncate().child(LONG))
			.child(div().line_clamp(2).child(LONG))
			.child(div().line_clamp(2).text_ellipsis().child(LONG))
			.child(div().underline().child("Underlined"))
			.child(div().line_through().child("Struck"))
			.child(
				as_wide_as_it_is()
					.when(self.restyled, |text| text.font_weight(FontWeight::BOLD))
					.child("Sphinx of black quartz"),
			)
			.child(
				div()
					.when(self.restyled, |text| {
						text.line_height(px(40.)).text_center()
					})
					.child("Changing"),
			)
	}
}

/// A row, which leaves the text in it as wide as the text is. Text in any other element is as
/// wide as the element.
fn as_wide_as_it_is() -> Div {
	div().flex()
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Text>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Text { restyled: false })
	})
}
