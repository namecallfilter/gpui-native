//! Text in a family of fonts that the app brings in its APK, under `assets/fonts/`: Ahem, a font
//! for tests whose glyphs are squares as wide as the text's size, and a bold face of it whose
//! glyphs are twice as wide. Lines ask for the family at weights 400, 500, 600 and 700, and in
//! italic, which it has no face of. A text gives its parts the family's fonts by runs, an input
//! and its hint are in the family, and a line asks for a family that neither the app nor the
//! device has.

use gpui::native::{SafeAreaElement, TextInputState, text_input};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Entity, FontWeight, Result, StyledText, TextRun, TextStyle, Window,
	WindowHandle, WindowOptions, black, div, font, px, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The family of the fonts that the app brings.
const AHEM: &str = "Ahem";

/// The size of the text, in dp, which is how wide each glyph of Ahem's regular face is.
const SIZE: f32 = 20.;

/// The app's one screen.
#[derive(Debug)]
pub struct Fonts {
	input: Entity<TextInputState>,
}

impl Render for Fonts {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		let weights = [
			("Regular", FontWeight::NORMAL),
			("Medium", FontWeight::MEDIUM),
			("Semibold", FontWeight::SEMIBOLD),
			("Bold", FontWeight::BOLD),
		];
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.p_4()
			.bg(white())
			.text_color(black())
			.text_size(px(SIZE))
			.children(
				weights.map(|(text, weight)| line(text).font_family(AHEM).font_weight(weight)),
			)
			.child(line("Italic").font_family(AHEM).italic())
			.child(
				div()
					.flex()
					.child(StyledText::new("RunBold").with_runs(vec![
						TextRun {
							font: font(AHEM),
							..TextStyle::default().to_run(3)
						},
						TextRun {
							font: font(AHEM).bold(),
							..TextStyle::default().to_run(4)
						},
					])),
			)
			.child(text_input(&self.input).hint("Hint").font_family(AHEM))
			.child(line("Unknown").font_family("No such family"))
	}
}

/// A line of `text`, as wide as the text.
fn line(text: &'static str) -> Div {
	div().flex().child(text)
}

/// Opens the app's window, with the input empty.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Fonts>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Fonts {
			input: cx.new(TextInputState::new),
		})
	})
}
