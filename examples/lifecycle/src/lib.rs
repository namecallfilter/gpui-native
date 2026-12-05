//! A gpui-native app whose state lives in views that a new Activity gets back from the app: a
//! column of items that scrolls, a long list, and a note, which can have the focus. The line at the
//! top says whether the Activity is resumed, and how many times it was resumed and paused.

use std::ops::Range;

use gpui::native::{
	ContextExt, KeyboardAvoidingElement, SafeAreaElement, TextInputState, WindowExt, text_input,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Entity, Result, Subscription, Window, WindowHandle, WindowOptions,
	black, div, px, rgb, uniform_list, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// How many items the column has.
const ITEMS: usize = 40;
/// How many rows the list has.
const ROWS: usize = 1000;

const FIELD: u32 = 0xdd_e4ee;

/// The app's one screen.
pub struct Screen {
	note: Entity<TextInputState>,
	resumed: bool,
	resumes: u32,
	pauses: u32,
	_resumption: Subscription,
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let state = if self.resumed { "Resumed" } else { "Paused" };
		let rows = cx.processor(|_, rows: Range<usize>, _, _| rows.map(row).collect::<Vec<_>>());
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.avoid_keyboard()
			.p_4()
			.bg(white())
			.text_color(black())
			.child(format!(
				"{state}: resumed {} times, paused {} times",
				self.resumes, self.pauses
			))
			.child(format!("Note: {}", self.note.read(cx).text()))
			.child(
				text_input(&self.note)
					.hint("Note")
					.mt_2()
					.p_2()
					.bg(rgb(FIELD)),
			)
			.child(
				div()
					.id("items")
					.overflow_y_scroll()
					.h(px(160.))
					.mt_2()
					.children((0..ITEMS).map(|item| div().p_2().child(format!("Item {item}")))),
			)
			.child(uniform_list("rows", ROWS, rows).h(px(160.)).mt_2())
	}
}

fn row(row: usize) -> Div {
	div().p_2().child(format!("Row {row}"))
}

/// Opens the app's window, with the note empty and nothing scrolled.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Screen>> {
	cx.open_window(WindowOptions::default(), |window, cx| {
		cx.new(|cx: &mut Context<Screen>| Screen {
			note: cx.new(TextInputState::new),
			resumed: window.is_activity_resumed(),
			resumes: 0,
			pauses: 0,
			_resumption: cx.observe_activity_resumption(window, |screen, window, cx| {
				screen.resumed = window.is_activity_resumed();
				if screen.resumed {
					screen.resumes += 1;
				} else {
					screen.pauses += 1;
				}
				cx.notify();
			}),
		})
	})
}
