//! Buttons that show a modal bottom sheet: one taller than half the window, which shows partially
//! expanded, with "Hide", "Block", which blocks the app thread for three seconds, and a list of
//! thirty items that scrolls, and a short one. A line under them says what closed the last sheet:
//! "Hide", a tap outside it, back, a drag or its drag handle.

use std::thread;
use std::time::Duration;

use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, Entity, ReadGlobal, Window, div, px};
use gpui_native_components::{
	Button, DismissRequest, ModalBottomSheet, SheetState, Theme, TypeStyleExt,
};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Bottom sheets",
	view,
};

/// How many items the tall sheet's list has.
const ITEMS: usize = 30;

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx| BottomSheets {
		state: cx.new(SheetState::new),
		shown: None,
		closed_by: "nothing yet",
	})
	.into()
}

/// A sheet that the set shows.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Sheet {
	Tall,
	Short,
}

struct BottomSheets {
	state: Entity<SheetState>,
	/// The sheet that is shown, if one is.
	shown: Option<Sheet>,
	/// What closed the sheet last.
	closed_by: &'static str,
}

impl Render for BottomSheets {
	fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let show = |sheet: Sheet| {
			cx.listener(move |sheets: &mut Self, _: &ClickEvent, _, cx| {
				sheets.shown = Some(sheet);
				cx.notify();
			})
		};
		let dismiss = cx.listener(|sheets: &mut Self, request: &DismissRequest, _, cx| {
			let by = match request {
				DismissRequest::ClickOutside => "a tap outside",
				DismissRequest::Back => "back",
				DismissRequest::Drag => "a drag",
				DismissRequest::DragHandle => "the drag handle",
				_ => "something else",
			};
			sheets.close(by, cx);
		});
		let theme = Theme::global(cx);
		let body = theme.typography.body_large;
		let sheet = self.shown.map(|shown| {
			let sheet = ModalBottomSheet::new(&self.state, dismiss)
				.pane_title("Sheet")
				.drag_handle("Drag handle");
			match shown {
				Sheet::Tall => {
					let items = (1..=ITEMS).map(|item| {
						div()
							.px(px(16.))
							.py(px(12.))
							.type_style(body)
							.child(format!("Item {item}"))
					});
					sheet
						.child(
							div()
								.flex()
								.gap_x(px(8.))
								.px(px(16.))
								.child(
									Button::filled("hide", "Hide")
										.on_click(cx.listener(|sheets, _, _, cx| sheets.hide(cx))),
								)
								.child(
									Button::tonal("block", "Block")
										.on_click(|_, _, _| thread::sleep(Duration::from_secs(3))),
								),
						)
						.child(
							div()
								.id("items")
								.flex()
								.flex_col()
								.min_h(px(0.))
								.overflow_y_scroll()
								.children(items),
						)
				}
				Sheet::Short => sheet.child(
					div()
						.px(px(16.))
						.pb(px(16.))
						.type_style(body)
						.child("A sheet no taller than half the window"),
				),
			}
		});
		div()
			.flex()
			.flex_col()
			.items_start()
			.gap_y(px(8.))
			.child(Button::filled("show-tall", "Show bottom sheet").on_click(show(Sheet::Tall)))
			.child(Button::filled("show-short", "Show short sheet").on_click(show(Sheet::Short)))
			.child(format!("Closed by: {}", self.closed_by))
			.children(sheet)
	}
}

impl BottomSheets {
	fn close(&mut self, by: &'static str, cx: &mut Context<Self>) {
		self.shown = None;
		self.closed_by = by;
		cx.notify();
	}

	/// Hides the sheet, and closes it once it is hidden, unless something showed it again
	/// meanwhile.
	fn hide(&mut self, cx: &mut Context<Self>) {
		let hidden = self.state.update(cx, SheetState::hide);
		cx.spawn(async move |sheets, cx| {
			hidden.await;
			// Nothing is told once the set is gone.
			let _ = sheets.update(cx, |sheets, cx| {
				if !sheets.state.read(cx).is_visible() {
					sheets.close("Hide", cx);
				}
			});
		})
		.detach();
	}
}
