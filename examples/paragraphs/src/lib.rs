//! Paragraphs with parts that a tap clicks, as links and mentions are, in a page that scrolls,
//! under a line that names each part clicked, in order.
//!
//! A tap on "@ann" in the card clicks the mention, and a tap on the rest of the card opens the
//! card. The link of the narrow paragraph starts at the end of its first line, which a line break
//! ends short, and runs over its last lines, the paragraph that waves starts with an image that a
//! tap clicks, and the Hebrew paragraph, which runs from right to left, starts with a link.
//!
//! A long press on a word of the paragraph that waves or of the one after the Hebrew one selects
//! it, with handles that move its ends and Android's menu, which copies or shares it.
//!
//! The next paragraph has a button on its second line, between its words, and the last one has a
//! badge on a second line that a clamp to one line cuts, and so shows no badge.
//!
//! A click on the line clears it.

use std::ops::Range;

use gpui::native::{InlineElement, InlineImage, SafeAreaElement, StyledTextExt, TextWithElements};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, HighlightStyle, InteractiveText, Result, SharedString, Stateful,
	StyledText, UnderlineStyle, Window, WindowHandle, WindowOptions, div, px, rgb, size, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// A square of one color, as a PNG one pixel wide.
const SQUARE: &str = "data:image/png;base64,\
                      iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGOISP0EAALIAbDfJSJbAAAAAElFTkSuQmCC";

const MENTION: &str = "@ann wrote this";

/// More words than fit on a line of the narrow paragraph, the most of which are a link.
const TERMS: &str = "Read the terms\nof service that apply here";

const WAVE: &str = ":wave: wave back";

/// "Link and more words", in Hebrew.
const HEBREW: &str = "\u{5e7}\u{5d9}\u{5e9}\u{5d5}\u{5e8} \u{5d5}\u{5e2}\u{5d5}\u{5d3} \
                      \u{5de}\u{5d9}\u{5dc}\u{5d9}\u{5dd}";

/// Two lines of words that a long press selects.
const QUOTE: &str = "Hold a word\nto copy it";

/// Two lines with a button in the place of ":like:" on the second.
const LIKE: &str = "Tap the button\nto :like: this";

/// Two lines with a badge in the place of ":new:" on the second, which a clamp to one line cuts.
const CUT: &str = "Only one line\nshows, not :new:";

/// The app's one screen.
#[derive(Debug)]
pub struct Paragraphs {
	/// What each click clicked, the first first.
	clicked: Vec<SharedString>,
}

impl Paragraphs {
	/// A listener that names `what` on the line.
	fn names(
		what: &'static str, cx: &Context<Self>,
	) -> impl Fn(usize, &mut Window, &mut App) + 'static {
		let paragraphs = cx.entity();
		move |_, _, cx| {
			paragraphs.update(cx, |paragraphs, cx| {
				paragraphs.clicked.push(what.into());
				cx.notify();
			});
		}
	}

	fn card(cx: &Context<Self>) -> Stateful<Div> {
		let open = cx.listener(|paragraphs: &mut Self, _, _, cx| {
			paragraphs.clicked.push("Card opened".into());
			cx.notify();
		});
		div()
			.id("card")
			.flex()
			.flex_none()
			.p_4()
			.bg(rgb(0xe0_e0e0))
			.on_click(open)
			.child(linked(
				"mention",
				StyledText::new(MENTION),
				0..4,
				Self::names("Mention", cx),
			))
	}

	fn like(cx: &Context<Self>) -> TextWithElements {
		let like = cx.listener(|paragraphs: &mut Self, _, _, cx| {
			paragraphs.clicked.push("Liked".into());
			cx.notify();
		});
		let button = div()
			.id("like")
			.flex()
			.size_full()
			.items_center()
			.justify_center()
			.bg(rgb(0x1a_5fb4))
			.text_color(white())
			.on_click(like)
			.child("Like");
		StyledText::new(LIKE)
			.with_inline_elements([(18..24, InlineElement::new(button, size(px(56.), px(28.))))])
	}
}

fn cut() -> TextWithElements {
	let badge = div().size_full().bg(rgb(0xe0_e0e0)).child("New");
	StyledText::new(CUT).with_inline_elements([(
		25..CUT.len(),
		InlineElement::new(badge, size(px(40.), px(20.))),
	)])
}

/// `text` with `range` styled as a link, which a tap clicks.
fn linked(
	id: &'static str, text: StyledText, range: Range<usize>,
	clicked: impl Fn(usize, &mut Window, &mut App) + 'static,
) -> InteractiveText {
	let link = HighlightStyle {
		color: Some(rgb(0x1a_5fb4).into()),
		underline: Some(UnderlineStyle {
			thickness: px(1.),
			..UnderlineStyle::default()
		}),
		..HighlightStyle::default()
	};
	InteractiveText::new(id, text.with_highlights([(range.clone(), link)]))
		.on_click(vec![range], clicked)
}

impl Render for Paragraphs {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let line = if self.clicked.is_empty() {
			"Nothing clicked yet".into()
		} else {
			self.clicked.join(", ")
		};
		let clear = cx.listener(|paragraphs: &mut Self, _, _, cx| {
			paragraphs.clicked.clear();
			cx.notify();
		});
		let square = InlineImage::new(SQUARE, size(px(24.), px(24.)));
		let wave = StyledText::new(WAVE)
			.with_inline_images([(0..6, square)])
			.selectable();
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.bg(white())
			.child(div().id("clicked").p_4().on_click(clear).child(line))
			.child(
				div()
					.id("page")
					.flex()
					.flex_col()
					.flex_1()
					.gap_4()
					.p_4()
					.overflow_y_scroll()
					.child(Self::card(cx))
					.child(div().flex_none().w(px(160.)).child(linked(
						"terms",
						StyledText::new(TERMS),
						9..TERMS.len(),
						Self::names("Terms", cx),
					)))
					.child(div().flex().flex_none().child(linked(
						"wave",
						wave,
						0..6,
						Self::names("Wave", cx),
					)))
					.child(div().flex().flex_none().child(linked(
						"hebrew",
						StyledText::new(HEBREW),
						0..10,
						Self::names("Hebrew link", cx),
					)))
					.child(
						div()
							.flex()
							.flex_none()
							.child(StyledText::new(QUOTE).selectable()),
					)
					.child(div().flex().flex_none().child(Self::like(cx)))
					.child(div().flex().flex_none().line_clamp(1).child(cut()))
					.child(div().flex_none().h(px(1200.))),
			)
	}
}

/// Opens the app's window, with nothing clicked.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Paragraphs>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Paragraphs {
			clicked: Vec::new(),
		})
	})
}
