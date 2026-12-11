//! A modal side sheet of filters, and a standard side sheet beside the content it describes.

use gpui::components::{
	Button, Checkbox, DrawerState, DrawerValue, IconButton, ListItem, ModalSideSheet,
	StandardSideSheet, TypeStyleExt,
};
use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, Entity, Window, div, material_symbols as symbols, px};

use crate::ui::Ui;

/// The modal sheet's filters.
const FILTERS: [&str; 4] = ["Unread", "Starred", "Has attachments", "From contacts"];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx| {
		let modal = cx.new(|cx| DrawerState::new(DrawerValue::Closed, cx));
		let standard = cx.new(|cx| DrawerState::new(DrawerValue::Open, cx));
		cx.observe(&modal, |_, _, cx| cx.notify()).detach();
		cx.observe(&standard, |_, _, cx| cx.notify()).detach();
		SideSheets {
			modal,
			standard,
			filters: [true, false, false, true],
		}
	})
	.into()
}

struct SideSheets {
	modal: Entity<DrawerState>,
	standard: Entity<DrawerState>,
	filters: [bool; FILTERS.len()],
}

impl SideSheets {
	fn close_modal(&mut self, _: &ClickEvent, _: &mut Window, cx: &mut Context<Self>) {
		self.modal.update(cx, |state, cx| state.close(cx).detach());
	}

	fn modal_sheet(&self, ui: &Ui, cx: &Context<Self>) -> ModalSideSheet {
		let filters = FILTERS.iter().enumerate().map(|(index, &name)| {
			let checked = self.filters[index];
			ListItem::toggleable(("filter", index), name, checked)
				.trailing(Checkbox::new(("filter box", index), name, checked))
				.on_change(cx.listener(move |sheets, checked: &bool, _, cx| {
					sheets.filters[index] = *checked;
					cx.notify();
				}))
		});
		ModalSideSheet::new(&self.modal)
			.child(
				div()
					.flex()
					.items_center()
					.justify_between()
					.pl(px(24.))
					.pr(px(12.))
					.py(px(12.))
					.type_style(ui.type_scale.title_large)
					.child("Filters")
					.child(
						IconButton::standard("close", "Close", symbols::CLOSE.svg())
							.on_click(cx.listener(Self::close_modal)),
					),
			)
			.child(div().flex().flex_col().flex_1().children(filters))
			.child(
				div()
					.flex()
					.gap_x(px(8.))
					.p(px(24.))
					.child(
						Button::filled("apply", "Apply").on_click(cx.listener(Self::close_modal)),
					)
					.child(
						Button::outlined("cancel", "Cancel")
							.on_click(cx.listener(Self::close_modal)),
					),
			)
	}

	fn standard_sheet(&self, ui: &Ui) -> StandardSideSheet {
		StandardSideSheet::new(&self.standard)
			.child(
				div()
					.px(px(24.))
					.py(px(16.))
					.type_style(ui.type_scale.title_large)
					.child("Details"),
			)
			.child(
				div()
					.px(px(24.))
					.type_style(ui.type_scale.body_medium)
					.text_color(ui.scheme.on_surface_variant)
					.child("Shared by Ali, edited yesterday, 2.4 MB."),
			)
	}
}

impl Render for SideSheets {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let standard_open = self.standard.read(cx).target_value() == DrawerValue::Open;
		let active = self.filters.iter().filter(|&&on| on).count();
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Modal side sheet",
				"Slides in from the edge over a scrim, for filters or settings that don't need to stay in view.",
				div()
					.flex()
					.flex_col()
					.items_start()
					.gap_y(px(12.))
					.child(Button::filled("open-modal", "Filters").icon(symbols::FILTER_LIST.svg()).on_click(cx.listener(
						|sheets, _, _, cx| {
							sheets.modal.update(cx, |state, cx| state.open(cx).detach());
						},
					)))
					.child(ui.status(format!("{active} filters on")))
					.child(self.modal_sheet(&ui, cx)),
			))
			.child(ui.sample(
				"Standard side sheet",
				"Shares the screen with the content beside it, and pushes it aside as it opens.",
				div()
					.flex()
					.flex_col()
					.gap_y(px(12.))
					.child(
						div().flex().child(
							Button::tonal("toggle-standard", if standard_open { "Hide details" } else { "Show details" })
								.icon(symbols::INFO.svg())
								.on_click(cx.listener(move |sheets, _, _, cx| {
									sheets.standard.update(cx, |state, cx| {
										if standard_open {
											state.close(cx).detach();
										} else {
											state.open(cx).detach();
										}
									});
								})),
						),
					)
					.child(
						ui.frame(px(240.)).flex_row().child(div().flex().flex_col().flex_1().min_w_0().children(ui.rows(4))).child(self.standard_sheet(&ui)),
					),
			))
	}
}
