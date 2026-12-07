//! Bars that move as the user scrolls, with no render from the app.
//!
//! A page of lines has a header over its top, which fades out as the page is scrolled down from
//! its top, and a tool bar over its bottom, which slides out as the user scrolls the page down and
//! back in as the user scrolls it up. "Top" scrolls the page to its top, which fades the header
//! back in and leaves the tool bar where it is. "Untrack" has the page stop tracking its scroll
//! handle, so that its scrolls move neither the header nor the tool bar, and "Track" has it track
//! the handle again. Under the page, a gauge is as wide as the page is scrolled down from its top,
//! up to as far as the header fades over, laid out again on each frame the page moves, a jump to
//! its top included.
//!
//! Under the gauge, a box of notes has a footer under them, which gives the notes its room as they
//! near their end. "End" jumps the notes as far as they go, which takes the footer in; the notes,
//! taller then, go less far, so they come back up, which brings some of the footer back out on
//! the next frame. "Top" scrolls the notes to their top too.
//!
//! Below the page, a list of messages has a bar over its bottom that slides out and back in the
//! same way as the user scrolls the list. "Message" adds a message at the top of the list, which
//! moves the messages without the user scrolling them, so the bar stays where it is. "Block"
//! blocks the app thread for three seconds, through which the header and the bars follow the
//! scrolls. A line reads how far the page is scrolled and how far the list's bar is out, so the
//! app observes those values.
//!
//! The header and the bars each take every touch that starts on them, so a drag on one scrolls
//! nothing under it. Each has a label, by which the example's tests find them, in a color that
//! cannot be seen.

use std::thread;
use std::time::Duration;

use gpui::native::{Bound, DrivenElement, DrivenValue, SafeAreaElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Axis, Div, Entity, ListAlignment, ListState, Result, ScrollHandle, Window,
	WindowHandle, WindowOptions, div, list, point, px, rgb, transparent_black, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const GRAY: u32 = 0xdd_dddd;
const BLUE: u32 = 0x3b_6ea5;

/// How tall the page is, in dp.
const PAGE: f32 = 280.;

/// How many lines the page has.
const LINES: usize = 30;

/// How many messages the list starts with.
const MESSAGES: usize = 40;

/// How tall each line of the page and each message is, in dp.
const LINE: f32 = 40.;

/// How far down from its top the page is scrolled once the header has faded out, in dp.
const FADE: f32 = 80.;

/// How tall the header and each bar are, in dp, which is as far as a bar slides out.
const BAR: f32 = 40.;

/// How tall the gauge is, in dp.
const GAUGE: f32 = 16.;

/// How many notes there are.
const NOTES: u8 = 10;

/// How tall the notes and their footer are together, in dp.
const NOTE_BOX: f32 = 80.;

/// The app's one screen.
#[derive(Debug)]
pub struct Bars {
	page: ScrollHandle,
	/// Whether the page tracks `page`, so that its scrolls move the header and the tool bar.
	tracked: bool,
	/// How far the page is scrolled down from its top.
	scrolled: Entity<DrivenValue>,
	/// How far the tool bar is out.
	tools: Entity<DrivenValue>,
	notes: ScrollHandle,
	/// How far the notes are scrolled down from their top, which the footer's height follows.
	notes_scrolled: Entity<DrivenValue>,
	messages: ListState,
	/// How far the list's bar is out.
	bar: Entity<DrivenValue>,
	/// How many messages the list has.
	count: usize,
}

impl Render for Bars {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let lines = (1..=LINES).map(|line| row(format!("Line {line}")));
		let page = div()
			.relative()
			.h(px(PAGE))
			.bg(rgb(GRAY))
			.child(
				div()
					.id("page")
					.size_full()
					.overflow_y_scroll()
					.when(self.tracked, |page| page.track_scroll(&self.page))
					.children(lines),
			)
			.child(
				bar("Header")
					.top_0()
					.bind(&self.scrolled, Bound::opacity([(0., 1.), (FADE, 0.)])),
			)
			.child(bar("Tools").bottom_0().bind(&self.tools, slide()));
		let count = self.count;
		let messages = list(self.messages.clone(), move |item, _, _| {
			row(format!("Message {}", count - item)).into_any_element()
		})
		.size_full();
		let gauge = div()
			.h(px(GAUGE))
			.overflow_hidden()
			.bg(rgb(BLUE))
			.text_color(transparent_black())
			.child("Gauge")
			.bind(
				&self.scrolled,
				Bound::width([(0., px(0.)), (FADE, px(FADE))]),
			);
		let scrolled = self.scrolled.read(cx).number();
		let out = self.bar.read(cx).number();
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.bg(white())
			.text_xs()
			.child(page)
			.child(gauge)
			.child(notes(&self.notes, &self.notes_scrolled))
			.child(format!(
				"Scrolled: {scrolled:.0}, bar out: {out:.0}, messages: {count}"
			))
			.child(
				div()
					.flex()
					.gap_x(px(24.))
					.px(px(16.))
					.child(
						div()
							.id("block")
							.child("Block")
							.on_click(|_, _, _| thread::sleep(Duration::from_secs(3))),
					)
					.child(div().id("top").child("Top").on_click(cx.listener(
						|bars: &mut Self, _, _, _| {
							bars.page.set_offset(point(px(0.), px(0.)));
							bars.notes.set_offset(point(px(0.), px(0.)));
						},
					)))
					.child(div().id("end").child("End").on_click(cx.listener(
						|bars: &mut Self, _, _, _| {
							bars.notes
								.set_offset(point(px(0.), px(-f32::from(NOTES) * LINE)));
						},
					)))
					.child(div().id("message").child("Message").on_click(cx.listener(
						|bars: &mut Self, _, _, _| {
							bars.count += 1;
							bars.messages.splice(0..0, 1);
						},
					)))
					.child(
						div()
							.id("track")
							.child(if self.tracked { "Untrack" } else { "Track" })
							.on_click(cx.listener(|bars: &mut Self, _, _, cx| {
								bars.tracked = !bars.tracked;
								cx.notify();
							})),
					),
			)
			.child(
				div()
					.relative()
					.flex_1()
					.child(messages)
					.child(bar("Bar").bottom_0().bind(&self.bar, slide())),
			)
	}
}

/// The notes, which track `handle`, and their footer, whose height follows `scrolled`, how far the
/// notes are scrolled: all the way out until they near as far as they go with it out, and in once
/// they are there.
fn notes(handle: &ScrollHandle, scrolled: &Entity<DrivenValue>) -> Div {
	let end = f32::from(NOTES) * LINE - (NOTE_BOX - BAR);
	div()
		.flex()
		.flex_col()
		.h(px(NOTE_BOX))
		.bg(rgb(GRAY))
		.child(
			div()
				.id("notes")
				.flex_1()
				.overflow_y_scroll()
				.track_scroll(handle)
				.children((1..=NOTES).map(|note| row(format!("Note {note}")))),
		)
		.child(
			div()
				.overflow_hidden()
				.bg(rgb(BLUE))
				.text_color(transparent_black())
				.child("Footer")
				.bind(
					scrolled,
					Bound::height([(end - 2. * BAR, px(BAR)), (end, px(0.))]),
				),
		)
}

fn row(text: String) -> Div {
	div().h(px(LINE)).px(px(16.)).child(text)
}

/// A bar over the width of what it is in, which occludes it, with the text `label` in it, drawn
/// in no color.
fn bar(label: &'static str) -> Div {
	div()
		.occlude()
		.absolute()
		.left_0()
		.w_full()
		.h(px(BAR))
		.bg(rgb(BLUE))
		.text_color(transparent_black())
		.child(label)
}

/// A bar's translation down, which slides it out of what it is in as its value goes from 0 to
/// [`BAR`].
fn slide() -> Bound {
	Bound::translate_y([(0., px(0.)), (BAR, px(BAR))])
}

/// Opens the app's window, with the page at its top and the bars in.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Bars>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| {
			let page = ScrollHandle::new();
			let notes = ScrollHandle::new();
			let messages = ListState::new(MESSAGES, ListAlignment::Top, px(0.));
			Bars {
				scrolled: cx.new(|cx| DrivenValue::scroll_offset(&page, Axis::Vertical, cx)),
				tools: cx
					.new(|cx| DrivenValue::scroll_movement(&page, Axis::Vertical, 0.0..=BAR, cx)),
				bar: cx.new(|cx| DrivenValue::list_movement(&messages, 0.0..=BAR, cx)),
				notes_scrolled: cx.new(|cx| DrivenValue::scroll_offset(&notes, Axis::Vertical, cx)),
				page,
				tracked: true,
				notes,
				messages,
				count: MESSAGES,
			}
		})
	})
}
