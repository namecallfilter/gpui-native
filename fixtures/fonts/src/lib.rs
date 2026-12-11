//! Text in families of fonts that the app brings in its APK, under `assets/fonts/`, and that it
//! adds to its text system as it runs, each made from Ahem, a font for tests whose glyphs are
//! squares as wide as the text's size.
//!
//! The APK brings Ahem and a bold face of it whose glyphs are twice as wide. Lines ask for the
//! family at weights 400, 500, 600, 700 and 900, and in italic, which it has no face of. A text
//! gives its parts the family's fonts by runs, an input and its hint are in the family, and a line
//! asks for a family that neither the app nor the device has. The APK brings a variable face of a
//! family of its own too, "Ahem Variable", whose glyphs widen along its weight axis from 100 to
//! 600, and a line asks for that family at weights 400, 600 and 900.
//!
//! Each button adds fonts of a family of its own, as fonts stay added for as long as the app
//! runs. "Add early" adds "Ahem Early", whose glyphs are three times as wide, and shows a line in
//! it in the same turn. "Add fonts" adds "Ahem Late", whose glyphs are three times as wide too,
//! which a line, a run, an input and a list's row ask for from the start, and a regular face of
//! Ahem three times as wide, which the face that the APK brings is drawn in place of. "Add
//! unreadable" adds "Ahem Never", which a line asks for from the start, with a face of it that
//! Android cannot build, which adds neither. "Add without cmap" adds a face of "Ahem Never" whose
//! `cmap` table is renamed, which Android builds but cannot make a family of, so it is not added
//! either. A line says what the last adding did. "Add quietly" adds a bold face of "Ahem Quiet",
//! whose glyphs are three times as wide, which a line asks for from the start, and shows nothing
//! new: the APK brings a regular face of that family, which the line is drawn in until then.

use std::borrow::Cow;

use gpui::native::{SafeAreaElement, TextInputState, text_input};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Entity, Font, FontWeight, ListAlignment, ListState, Result,
	SharedString, Stateful, StyledText, TextRun, TextStyle, Window, WindowHandle, WindowOptions,
	black, div, font, list, px, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The family of the fonts that the app brings.
const AHEM: &str = "Ahem";

/// The family of the variable face that the app brings.
const AHEM_VARIABLE: &str = "Ahem Variable";

/// The family of [`EARLY`].
const AHEM_EARLY: &str = "Ahem Early";

/// The family of [`LATE`].
const AHEM_LATE: &str = "Ahem Late";

/// The family of [`NEVER`].
const AHEM_NEVER: &str = "Ahem Never";

/// The family of a regular face that the app brings, and of [`QUIET_BOLD`].
const AHEM_QUIET: &str = "Ahem Quiet";

/// A face of "Ahem Early" whose glyphs are three times as wide as the text's size.
const EARLY: &[u8] = include_bytes!("../fonts/AhemEarly.ttf");

/// A face of "Ahem Late" whose glyphs are three times as wide as the text's size.
const LATE: &[u8] = include_bytes!("../fonts/AhemLate.ttf");

/// A face of "Ahem Never" whose glyphs are three times as wide as the text's size.
const NEVER: &[u8] = include_bytes!("../fonts/AhemNever.ttf");

/// A face of "Ahem Never" whose `name` table reads and whose `head` table, which every font has,
/// is renamed, so Android cannot build it.
const BROKEN: &[u8] = include_bytes!("../fonts/AhemNeverBroken.ttf");

/// A face of "Ahem Never" whose `cmap` table, which maps characters to glyphs, is renamed, so
/// Android builds it but cannot make a family of it.
const NO_CMAP: &[u8] = include_bytes!("../fonts/AhemNeverNoCmap.ttf");

/// A regular face of Ahem whose glyphs are three times as wide as the text's size.
const WIDE: &[u8] = include_bytes!("../fonts/AhemWide.ttf");

/// A bold face of "Ahem Quiet" whose glyphs are three times as wide as the text's size.
const QUIET_BOLD: &[u8] = include_bytes!("../fonts/AhemQuietBold.ttf");

/// The size of the text, in dp, which is how wide each glyph of Ahem's regular face is.
const SIZE: f32 = 20.;

/// The app's one screen.
#[derive(Debug)]
pub struct Fonts {
	input: Entity<TextInputState>,
	late_input: Entity<TextInputState>,
	rows: ListState,
	/// Whether "Ahem Early" is added.
	early: bool,
	/// What the last adding of fonts did.
	added: SharedString,
}

impl Fonts {
	fn add(&mut self, fonts: Vec<Cow<'static, [u8]>>, cx: &mut Context<Self>) {
		self.added = match cx.text_system().add_fonts(fonts) {
			Ok(()) => "Added: fonts".into(),
			Err(error) => format!("Added: none, {error}").into(),
		};
		cx.notify();
	}
}

impl Render for Fonts {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let weights = [
			("Regular", FontWeight::NORMAL),
			("Medium", FontWeight::MEDIUM),
			("Semibold", FontWeight::SEMIBOLD),
			("Bold", FontWeight::BOLD),
			("Black", FontWeight::BLACK),
		];
		let variable = [
			("V4", FontWeight::NORMAL),
			("V6", FontWeight::SEMIBOLD),
			("V9", FontWeight::BLACK),
		];
		let row = cx.processor(|_: &mut Self, _, _, _| {
			line("Row").font_family(AHEM_LATE).into_any_element()
		});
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
			.child(div().flex().gap_x(px(8.)).children(
				variable.map(|(text, weight)| {
					line(text).font_family(AHEM_VARIABLE).font_weight(weight)
				}),
			))
			.child(div().flex().child(runs("RunBold", font(AHEM).bold())))
			.child(text_input(&self.input).hint("Hint").font_family(AHEM))
			.child(line("Unknown").font_family("No such family"))
			.child(
				div()
					.flex()
					.flex_wrap()
					.gap(px(8.))
					.child(button("Add early").on_click(cx.listener(
						|fonts: &mut Self, _, _, cx| {
							fonts.add(vec![Cow::Borrowed(EARLY)], cx);
							fonts.early = true;
						},
					)))
					.child(button("Add fonts").on_click(cx.listener(
						|fonts: &mut Self, _, _, cx| {
							fonts.add(vec![Cow::Borrowed(LATE), Cow::Borrowed(WIDE)], cx);
						},
					)))
					.child(button("Add unreadable").on_click(cx.listener(
						|fonts: &mut Self, _, _, cx| {
							fonts.add(vec![Cow::Borrowed(NEVER), Cow::Borrowed(BROKEN)], cx);
						},
					)))
					.child(button("Add without cmap").on_click(cx.listener(
						|fonts: &mut Self, _, _, cx| {
							fonts.add(vec![Cow::Borrowed(NO_CMAP)], cx);
						},
					)))
					.child(button("Add quietly").on_click(|_, _, cx| {
						cx.text_system()
							.add_fonts(vec![Cow::Borrowed(QUIET_BOLD)])
							.expect("the bold face of Ahem Quiet is a font that the host reads");
					})),
			)
			.child(line(self.added.clone()))
			.children(self.early.then(|| line("Early").font_family(AHEM_EARLY)))
			.child(line("Late").font_family(AHEM_LATE))
			.child(div().flex().child(runs("RunLate", font(AHEM_LATE))))
			.child(
				text_input(&self.late_input)
					.hint("Later")
					.font_family(AHEM_LATE),
			)
			.child(list(self.rows.clone(), row).h(px(SIZE * 2.)))
			.child(line("Never").font_family(AHEM_NEVER))
			.child(
				line("Quiet")
					.font_family(AHEM_QUIET)
					.font_weight(FontWeight::BOLD),
			)
	}
}

/// A line of `text`, as wide as the text.
fn line(text: impl Into<SharedString>) -> Div {
	div().flex().child(text.into())
}

/// `text`, whose first three characters are in Ahem's regular face and the rest in `rest`.
fn runs(text: &'static str, rest: Font) -> StyledText {
	StyledText::new(text).with_runs(vec![
		TextRun {
			font: font(AHEM),
			..TextStyle::default().to_run(3)
		},
		TextRun {
			font: rest,
			..TextStyle::default().to_run(text.len() - 3)
		},
	])
}

/// A button that shows `label`.
fn button(label: &'static str) -> Stateful<Div> {
	div().id(label).p(px(8.)).bg(rgb(0x00dd_dddd)).child(label)
}

/// Opens the app's window, with the inputs empty and nothing added since the app started.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Fonts>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Fonts {
			input: cx.new(TextInputState::new),
			late_input: cx.new(TextInputState::new),
			rows: ListState::new(1, ListAlignment::Top, px(0.)),
			early: false,
			added: "Added: nothing".into(),
		})
	})
}
