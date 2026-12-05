//! Pages that a button opens one above the other and back closes, the last opened first. A guard,
//! which a button turns on, takes back once it is on, though it is around the pages, and asks
//! before it leaves the app: the first back says so, and the next finishes the Activity. A page that
//! a button opens hidden takes no back, and nor do the rows of the list in it. With no page open
//! and the guard off, back leaves the app as Android has it.
//!
//! The lines at the top say how many pages are open, what took the last back and how, and what the
//! guard and the hidden page are. Each button shows its label, by which the example's tests find
//! it.

use std::ops::Range;

use gpui::native::{BackEvent, BackHandlingElement, SafeAreaElement, WindowExt};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, Result, SharedString, Stateful, Window, WindowHandle,
	WindowOptions, black, div, px, rgb, uniform_list, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const GREEN: u32 = 0x30_a050;
const PAGE: u32 = 0xdd_e4ee;

/// Where the guard is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Guard {
	Off,
	On,
	/// It took back and said that the next leaves the app.
	Asked,
}

/// The app's one screen.
#[derive(Debug)]
pub struct Pages {
	open: u32,
	guard: Guard,
	hidden_page: bool,
	/// What took the last back and how.
	last_back: SharedString,
}

impl Render for Pages {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let open_page = cx.listener(|pages: &mut Self, _: &ClickEvent, _, cx| {
			pages.open += 1;
			cx.notify();
		});
		let toggle_guard = cx.listener(|pages: &mut Self, _: &ClickEvent, _, cx| {
			pages.guard = if pages.guard == Guard::Off {
				Guard::On
			} else {
				Guard::Off
			};
			cx.notify();
		});
		let toggle_hidden_page = cx.listener(|pages: &mut Self, _: &ClickEvent, _, cx| {
			pages.hidden_page = !pages.hidden_page;
			cx.notify();
		});
		let leave = |_: &ClickEvent, window: &mut Window, _: &mut App| window.finish_activity();
		let guard = cx.listener(|pages: &mut Self, event: &BackEvent, window, cx| {
			if pages.guard == Guard::Asked {
				window.finish_activity();
			} else {
				pages.guard = Guard::Asked;
				pages.last_back = format!("guard {}", how(*event)).into();
				cx.notify();
			}
		});
		let guard_line = match self.guard {
			Guard::Off => "Guard: off",
			Guard::On => "Guard: on",
			Guard::Asked => "Guard: back again leaves",
		};
		let hidden_line = if self.hidden_page {
			"Hidden page: open"
		} else {
			"Hidden page: closed"
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.text_color(black())
			.when(self.guard != Guard::Off, |root| root.on_back(guard))
			.child(format!("Pages: {}", self.open))
			.child(format!("Last back: {}", self.last_back))
			.child(guard_line)
			.child(hidden_line)
			.child(button("open", "Open page").on_click(open_page))
			.child(button("guard", "Guard").on_click(toggle_guard))
			.child(button("hidden", "Hidden page").on_click(toggle_hidden_page))
			.child(button("leave", "Leave").on_click(leave))
			.children((1..=self.open).map(|page| {
				let close = cx.listener(move |pages: &mut Self, event: &BackEvent, _, cx| {
					pages.open = page - 1;
					pages.last_back = format!("page {page} {}", how(*event)).into();
					cx.notify();
				});
				div()
					.id(("page", page))
					.p(px(8.))
					.bg(rgb(PAGE))
					.child(format!("Page {page}"))
					.on_back(close)
			}))
			.when(self.hidden_page, |root| {
				let took = cx.listener(|pages: &mut Self, _: &BackEvent, _, cx| {
					pages.last_back = "hidden page".into();
					cx.notify();
				});
				let rows = cx.processor(|_, rows, _, cx| hidden_rows(rows, cx));
				root.child(
					div()
						.invisible()
						.child("Hidden")
						.child(uniform_list("hidden rows", 2, rows).h(px(96.)))
						.on_back(took),
				)
			})
	}
}

/// The rows of the hidden page's list, each of which says that it took back.
fn hidden_rows(rows: Range<usize>, cx: &mut Context<Pages>) -> Vec<Stateful<Div>> {
	let row = |row: usize| {
		let took = cx.listener(move |pages: &mut Pages, _: &BackEvent, _, cx| {
			pages.last_back = format!("hidden row {row}").into();
			cx.notify();
		});
		div()
			.id(("hidden row", row))
			.child(format!("Hidden row {row}"))
			.on_back(took)
	};
	rows.map(row).collect()
}

fn how(event: BackEvent) -> &'static str {
	if event.gesture { "gesture" } else { "at once" }
}

/// A button with the text `label` in it.
fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div().id(id).p(px(8.)).bg(rgb(GREEN)).child(label)
}

/// Opens the app's window, with no page open and the guard off.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Pages>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Pages {
			open: 0,
			guard: Guard::Off,
			hidden_page: false,
			last_back: "none".into(),
		})
	})
}
