//! A gpui-native app with overlays: a modal dialog over a text field, a menu anchored to a button
//! in rows that scroll, a snackbar that is not modal, and a box that a button hides, which declares
//! an overlay of its own.
//!
//! The dialog takes every touch, the keys and focus while it is open, and gives focus back when it
//! closes. Its own background is the scrim, with no child under it: a touch there is outside the
//! dialog and closes it, as back and its Close button do. Its card is at the bottom, and its field
//! stays above the keyboard. The menu follows the button as the rows scroll, kept inside the
//! window, and back closes it. A touch beside the snackbar reaches the box beneath it, which counts
//! it, and one on the snackbar does not. The box's overlay is shown only while the box is.
//!
//! The lines at the top say what is open, how the dialog last closed, how many times the menu was
//! picked from, how many touches reached the box beneath and what the dialog's field holds. Each
//! button shows its label, by which the example's tests find it.

use gpui::native::{
	AnchorAlign, AnchorSide, BackHandlingElement, KeyboardAvoidingElement, SafeAreaElement,
	TextInputState, overlay, text_input,
};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Application, ClickEvent, Div, Entity, Result, SharedString, Stateful, Window,
	WindowHandle, WindowOptions, black, div, px, rgb, rgba, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const GREEN: u32 = 0x30_a050;
const PAGE: u32 = 0xdd_e4ee;
const FIELD: u32 = 0xc8_d0dc;
/// Black at half alpha, which dims what is beneath the dialog.
const SCRIM: u32 = 0x0000_0080;
/// How many rows scroll, and the row the menu's button is in.
const ROWS: u32 = 20;
const MENU_ROW: u32 = 2;

/// A part of the screen that a button opens, or shows in the case of the box.
#[derive(Clone, Copy, PartialEq, Eq)]
enum Part {
	Dialog,
	Menu,
	Snackbar,
	Box,
}

/// The app's one screen.
pub struct Screen {
	name: Entity<TextInputState>,
	note: Entity<TextInputState>,
	open: Vec<Part>,
	/// How the dialog last closed.
	closed_by: SharedString,
	picked: u32,
	beneath: u32,
}

impl Render for Screen {
	fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let toggle = |part: Part| {
			cx.listener(move |screen: &mut Self, _: &ClickEvent, _, cx| screen.toggle(part, cx))
		};
		let count_beneath = cx.listener(|screen: &mut Self, _: &ClickEvent, _, cx| {
			screen.beneath += 1;
			cx.notify();
		});
		let note = self.note.read(cx).text().clone();
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.text_color(black())
			.child(format!("Dialog: {}", self.open_or_closed(Part::Dialog)))
			.child(format!("Closed by: {}", self.closed_by))
			.child(format!("Menu: {}", self.open_or_closed(Part::Menu)))
			.child(format!("Picked: {}", self.picked))
			.child(format!("Note: {note}"))
			.child(text_input(&self.name).hint("Name").p(px(8.)).bg(rgb(FIELD)))
			.child(
				div()
					.flex()
					.gap_x(px(8.))
					.child(button("dialog", "Open dialog").on_click(toggle(Part::Dialog)))
					.child(button("snackbar", "Snackbar").on_click(toggle(Part::Snackbar)))
					.child(button("box", "Box").on_click(toggle(Part::Box))),
			)
			.child(
				div()
					.id("rows")
					.overflow_y_scroll()
					.h(px(200.))
					.bg(rgb(PAGE))
					.children((1..=ROWS).map(|row| self.row(row, cx))),
			)
			.child(
				div()
					.when(!self.is_open(Part::Box), Styled::invisible)
					.child("Box")
					.child(
						overlay()
							.safe_area_padding()
							.p(px(16.))
							.flex()
							.flex_col()
							.items_end()
							.child(div().p(px(8.)).bg(rgb(GREEN)).child("Box overlay")),
					),
			)
			.child(
				div()
					.id("beneath")
					.flex_1()
					.p(px(8.))
					.bg(rgb(PAGE))
					.on_click(count_beneath)
					.child(format!("Beneath: {}", self.beneath)),
			)
			.when(self.is_open(Part::Snackbar), |screen| {
				screen.child(snackbar())
			})
			.when(self.is_open(Part::Dialog), |screen| {
				screen.child(self.dialog(cx))
			})
	}
}

impl Screen {
	fn is_open(&self, part: Part) -> bool {
		self.open.contains(&part)
	}

	fn open_or_closed(&self, part: Part) -> &'static str {
		if self.is_open(part) { "open" } else { "closed" }
	}

	fn toggle(&mut self, part: Part, cx: &mut Context<Self>) {
		if self.is_open(part) {
			self.shut(part, cx);
		} else {
			self.open.push(part);
			cx.notify();
		}
	}

	fn shut(&mut self, part: Part, cx: &mut Context<Self>) {
		self.open.retain(|&open| open != part);
		cx.notify();
	}

	/// The row `row` of those that scroll, which has the menu's button if it is the menu's row.
	fn row(&self, row: u32, cx: &mut Context<Self>) -> Div {
		let row_box = div().h(px(48.)).px(px(16.)).flex().items_center();
		if row != MENU_ROW {
			return row_box.child(format!("Row {row}"));
		}
		let toggle =
			cx.listener(|screen: &mut Self, _: &ClickEvent, _, cx| screen.toggle(Part::Menu, cx));
		let menu = self.is_open(Part::Menu).then(|| menu(cx));
		row_box.child(button("menu", "Menu").on_click(toggle).children(menu))
	}

	/// The modal dialog, with its card at the bottom and the scrim over the rest.
	fn dialog(&self, cx: &mut Context<Self>) -> AnyElement {
		let close = |how: &'static str| {
			cx.listener(move |screen: &mut Self, _: &ClickEvent, _, cx| screen.close(how, cx))
		};
		let back = cx.listener(|screen: &mut Self, _, _, cx| screen.close("back", cx));
		overlay()
			.modal()
			.safe_area_padding()
			.avoid_keyboard()
			.p(px(16.))
			.flex()
			.flex_col()
			.justify_end()
			.bg(rgba(SCRIM))
			.on_click_outside(close("outside"))
			.on_back(back)
			.child(
				div()
					.flex()
					.flex_col()
					.gap_y(px(8.))
					.p(px(16.))
					.bg(white())
					.child("Dialog")
					.child(text_input(&self.note).hint("Note").p(px(8.)).bg(rgb(FIELD)))
					.child(button("close", "Close").on_click(close("close"))),
			)
			.into_any_element()
	}

	fn close(&mut self, how: &'static str, cx: &mut Context<Self>) {
		self.closed_by = how.into();
		self.shut(Part::Dialog, cx);
	}
}

/// The menu under the button that opens it, which is picked from with a click and closed with one
/// or with back.
fn menu(cx: &Context<Screen>) -> AnyElement {
	let pick = cx.listener(|screen: &mut Screen, _: &ClickEvent, _, cx| {
		screen.picked += 1;
		screen.shut(Part::Menu, cx);
	});
	let close = cx.listener(|screen: &mut Screen, _, _, cx| screen.shut(Part::Menu, cx));
	overlay()
		.anchor(AnchorSide::Bottom, AnchorAlign::Start)
		.on_back(close)
		.child(
			div()
				.id("menu item")
				.w(px(160.))
				.p(px(12.))
				.bg(rgb(GREEN))
				.on_click(pick)
				.child("Menu item"),
		)
		.into_any_element()
}

/// The snackbar at the bottom of the window, which takes no click.
fn snackbar() -> AnyElement {
	overlay()
		.safe_area_padding()
		.p(px(16.))
		.flex()
		.flex_col()
		.justify_end()
		.child(
			div()
				.p(px(16.))
				.bg(rgb(0x1e_1f22))
				.text_color(white())
				.child("Snackbar message"),
		)
		.into_any_element()
}

/// A button with the text `label` in it.
fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div().id(id).p(px(8.)).bg(rgb(GREEN)).child(label)
}

/// Opens the app's window, with nothing open and the box hidden.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Screen>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Screen {
			name: cx.new(TextInputState::new),
			note: cx.new(TextInputState::new),
			open: Vec::new(),
			closed_by: "none".into(),
			picked: 0,
			beneath: 0,
		})
	})
}
