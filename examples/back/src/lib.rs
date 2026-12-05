//! Pages that a button opens one above the other and back closes, the last opened first. A guard,
//! which a button turns on, takes back once it is on, though it is around the pages, and asks
//! before it leaves the app: the first back says so, and the next finishes the Activity. A page that
//! a button opens hidden takes no back, and nor do the rows of the list in it. A button opens a list
//! whose rows each take back, those that the list holds out of sight as well as those in sight. With
//! no page open and the guard off, back leaves the app as Android has it.
//!
//! The lines at the top say how many pages are open, what took the last back and how, and what the
//! guard, the hidden page and the row list are. Each button shows its label, by which the example's
//! tests find it.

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

/// How tall a row of a list is. A list shows a blank of 48 dp for each row that the app has yet to
/// give it, and asks for rows by how many of those are in sight. With rows no shorter, no more are
/// in sight once the rows come, so the list holds all it wants from the first rows it is given.
const ROW_HEIGHT: f32 = 64.;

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
	row_list: bool,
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
		let toggle_row_list = cx.listener(|pages: &mut Self, _: &ClickEvent, _, cx| {
			pages.row_list = !pages.row_list;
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
		let row_list_line = if self.row_list {
			"Row list: open"
		} else {
			"Row list: closed"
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
			.child(row_list_line)
			.child(button("open", "Open page").on_click(open_page))
			.child(button("guard", "Guard").on_click(toggle_guard))
			.child(button("hidden", "Hidden page").on_click(toggle_hidden_page))
			.child(button("row-list", "Row list").on_click(toggle_row_list))
			.child(button("leave", "Leave").on_click(leave))
			.when(self.row_list, |root| {
				let rows = cx.processor(|_, rows, _, cx| back_rows("Row", rows, cx));
				root.child(uniform_list("rows", 20, rows).h(px(96.)))
			})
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
				let rows = cx.processor(|_, rows, _, cx| back_rows("Hidden row", rows, cx));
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

/// The rows of a list, each of which shows `label` and its index and says that it took back and
/// how.
fn back_rows(
	label: &'static str, rows: Range<usize>, cx: &mut Context<Pages>,
) -> Vec<Stateful<Div>> {
	let row = |row: usize| {
		let took = cx.listener(move |pages: &mut Pages, event: &BackEvent, _, cx| {
			pages.last_back = format!("{label} {row} {}", how(*event)).into();
			cx.notify();
		});
		div()
			.id((label, row))
			.h(px(ROW_HEIGHT))
			.child(format!("{label} {row}"))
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
			row_list: false,
			last_back: "none".into(),
		})
	})
}
