//! Text in each of the styles an app can give it or a part of it, and texts that a button gives
//! another style, other words or other parts.

use std::ops::Range;

use gpui::prelude::*;
use gpui::{
	App, Application, Div, FontStyle, FontWeight, HighlightStyle, Result, StrikethroughStyle,
	StyledText, TextStyle, UnderlineStyle, Window, WindowHandle, WindowOptions, div, font, px, red,
	relative, rgb, white, yellow,
};

const PANGRAM: &str = "Sphinx of black quartz";

/// More words than fit on two lines of a phone. Each ends in a letter that is as high as the
/// line's other letters or higher, which the dots of an ellipsis are not.
const LONG: &str = "Each bold child held each kind old lord and told all which wild cold wind had \
                    chilled each hill and filled each field with dark and dread until all had fled \
                    and hid and each would hold still and look";

/// A line of more words than fit across a phone, and a short one.
const TWO_LINES: &str = "Each bold child held each kind old lord and told all which wild cold \
                         wind had chilled each hill\nEnd";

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
			.children(styles())
			.children(self.restyled_styles())
			.children(runs())
			.children(self.restyled_runs())
	}
}

/// A text in each of the styles that all of a text can have.
fn styles() -> [Div; 16] {
	[
		as_wide_as_it_is().child(PANGRAM),
		as_wide_as_it_is()
			.font_weight(FontWeight::BOLD)
			.child(PANGRAM),
		div().italic().child(PANGRAM),
		as_wide_as_it_is()
			.font_family("monospace")
			.child("iiiiiiii"),
		as_wide_as_it_is()
			.font_family("monospace")
			.child("mmmmmmmm"),
		div().line_height(px(40.)).child("Forty high"),
		div()
			.text_size(px(20.))
			.line_height(relative(2.))
			.child("Twice its size"),
		div().text_center().child("Center"),
		div().text_right().child("Right"),
		as_wide_as_it_is().whitespace_nowrap().child(LONG),
		div().whitespace_nowrap().child(TWO_LINES),
		div().truncate().child(LONG),
		div().line_clamp(2).child(LONG),
		div().line_clamp(2).text_ellipsis().child(LONG),
		div().underline().child("Underlined"),
		div().line_through().child("Struck"),
	]
}

/// A text for each way that a part of a text can have another style than the rest of it.
fn runs() -> [Div; 10] {
	[
		as_wide_as_it_is().child(highlighted(PANGRAM, 0..PANGRAM.len(), FontWeight::BOLD)),
		as_wide_as_it_is().child(StyledText::new("iiiiiiii").with_runs(vec![
			gpui::TextRun {
				font: font("monospace"),
				..TextStyle::default().to_run(4)
			},
			TextStyle::default().to_run(4),
		])),
		as_wide_as_it_is().child(StyledText::new("iiiiiiii").with_runs(vec![gpui::TextRun {
			font: font("monospace"),
			..TextStyle::default().to_run(8)
		}])),
		as_wide_as_it_is()
			.font_family("monospace")
			.child(highlighted("iiiiiiii", 0..8, FontStyle::Italic)),
		div().child(highlighted("Red and black", 0..3, red())),
		div().text_bg(yellow()).child("Marked"),
		div().child(highlighted("Plain marked", 6..12, HighlightStyle {
			background_color: Some(yellow()),
			..HighlightStyle::default()
		})),
		div().child(highlighted("Underlined", 0..10, HighlightStyle {
			underline: Some(UnderlineStyle::default()),
			..HighlightStyle::default()
		})),
		div().child(highlighted("Struck", 0..6, HighlightStyle {
			strikethrough: Some(StrikethroughStyle::default()),
			..HighlightStyle::default()
		})),
		div().underline().child(
			StyledText::new("Not underlined").with_runs(vec![TextStyle::default().to_run(14)]),
		),
	]
}

impl Text {
	/// Three texts that the button gives another style: one that is laid out again because it
	/// is another width, one because it is another height, and one that is only drawn again.
	fn restyled_styles(&self) -> [Div; 3] {
		[
			as_wide_as_it_is()
				.when(self.restyled, |text| text.font_weight(FontWeight::BOLD))
				.child(PANGRAM),
			as_wide_as_it_is()
				.when(self.restyled, |text| text.line_height(px(40.)))
				.child("Higher"),
			div()
				.when(self.restyled, |text| text.text_center().underline())
				.child("Centered"),
		]
	}

	/// A bold text that the button gives other words, a text that it makes bold, and a text that
	/// it gives a background.
	fn restyled_runs(&self) -> [Div; 3] {
		let words = if self.restyled {
			PANGRAM
		} else {
			"SPHINX OF BLACK QUARTZ"
		};
		let bold = if self.restyled { PANGRAM.len() } else { 0 };
		[
			as_wide_as_it_is().child(highlighted(words, 0..words.len(), FontWeight::BOLD)),
			as_wide_as_it_is().child(highlighted(PANGRAM, 0..bold, FontWeight::BOLD)),
			div()
				.when(self.restyled, |text| text.text_bg(yellow()))
				.child("Marked"),
		]
	}
}

/// `text` with `highlight` over the bytes in `range`.
fn highlighted(
	text: &'static str, range: Range<usize>, highlight: impl Into<HighlightStyle>,
) -> StyledText {
	StyledText::new(text).with_highlights([(range, highlight.into())])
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
