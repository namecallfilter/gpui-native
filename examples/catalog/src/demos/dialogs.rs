//! Alert dialogs, one with an icon, and a basic dialog of the app's own content.

use gpui::components::{
	AlertDialog, BasicAlertDialog, Button, DismissRequest, ListItem, RadioButton, TypeStyleExt,
};
use gpui::prelude::*;
use gpui::{AnyElement, AnyView, App, ClickEvent, Window, div, material_symbols as symbols, px};

use crate::ui::Ui;

/// The ringtones that the basic dialog picks from.
const RINGTONES: [&str; 4] = ["Bright morning", "Callisto", "Hello", "Sunrise"];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Dialogs {
		shown: None,
		ringtone: 0,
		closed: None,
	})
	.into()
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Dialog {
	Basic,
	Icon,
	Ringtone,
}

struct Dialogs {
	shown: Option<Dialog>,
	ringtone: usize,
	closed: Option<&'static str>,
}

impl Dialogs {
	fn close(
		by: &'static str, cx: &Context<Self>,
	) -> impl Fn(&ClickEvent, &mut Window, &mut App) + 'static {
		cx.listener(move |dialogs, _, _, cx| {
			dialogs.shown = None;
			dialogs.closed = Some(by);
			cx.notify();
		})
	}

	fn dialog(&self, dialog: Dialog, ui: &Ui, cx: &Context<Self>) -> AnyElement {
		let dismiss = cx.listener(|dialogs, request: &DismissRequest, _, cx| {
			dialogs.shown = None;
			dialogs.closed = Some(match request {
				DismissRequest::Back => "back",
				_ => "a tap outside",
			});
			cx.notify();
		});
		match dialog {
			Dialog::Basic => AlertDialog::new(
				dismiss,
				Button::text("delete", "Delete").on_click(Self::close("Delete", cx)),
			)
			.dismiss_button(Button::text("cancel", "Cancel").on_click(Self::close("Cancel", cx)))
			.title("Delete this draft?")
			.text("The draft and its attachments will be removed from this device.")
			.into_any_element(),
			Dialog::Icon => AlertDialog::new(
				dismiss,
				Button::text("reset", "Reset").on_click(Self::close("Reset", cx)),
			)
			.dismiss_button(Button::text("keep", "Keep").on_click(Self::close("Keep", cx)))
			.icon(symbols::REFRESH.svg())
			.title("Reset settings?")
			.text(
				"This resets your app preferences back to their defaults. Your files stay as they are.",
			)
			.into_any_element(),
			Dialog::Ringtone => {
				let options = RINGTONES.iter().enumerate().map(|(index, &name)| {
					let selected = self.ringtone == index;
					ListItem::selectable(("ringtone", index), name, selected)
						.leading(RadioButton::new(("ringtone radio", index), name, selected))
						.on_click(cx.listener(move |dialogs, _, _, cx| {
							dialogs.ringtone = index;
							cx.notify();
						}))
				});
				BasicAlertDialog::new("Phone ringtone", dismiss)
					.child(
						div()
							.flex()
							.flex_col()
							.pt(px(24.))
							.pb(px(16.))
							.rounded(ui.shapes.extra_large)
							.bg(ui.scheme.surface_container_high)
							.child(
								div()
									.px(px(24.))
									.pb(px(16.))
									.type_style(ui.type_scale.headline_small)
									.text_color(ui.scheme.on_surface)
									.child("Phone ringtone"),
							)
							.child(
								div()
									.flex()
									.flex_col()
									.mx(px(12.))
									.rounded(ui.shapes.large)
									.overflow_hidden()
									.children(options),
							)
							.child(
								div()
									.flex()
									.justify_end()
									.gap_x(px(8.))
									.px(px(24.))
									.pt(px(16.))
									.child(
										Button::text("ringtone-cancel", "Cancel")
											.on_click(Self::close("Cancel", cx)),
									)
									.child(
										Button::text("ringtone-ok", "OK")
											.on_click(Self::close("OK", cx)),
									),
							),
					)
					.into_any_element()
			}
		}
	}
}

impl Render for Dialogs {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let show = |dialog: Dialog| {
			cx.listener(move |dialogs: &mut Self, _: &ClickEvent, _, cx| {
				dialogs.shown = Some(dialog);
				cx.notify();
			})
		};
		let shown = self.shown.map(|dialog| self.dialog(dialog, &ui, cx));
		let closed = match self.closed {
			Some(by) => format!("Closed by {by}, ringtone {}", RINGTONES[self.ringtone]),
			None => format!("Ringtone {}", RINGTONES[self.ringtone]),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Alert dialogs",
				"Interrupt with a decision: a confirming action and a dismissing one. A tap outside or back dismisses.",
				div()
					.flex()
					.flex_wrap()
					.gap(px(8.))
					.child(Button::filled("show-basic", "Basic").on_click(show(Dialog::Basic)))
					.child(Button::tonal("show-icon", "With icon").icon(symbols::REFRESH.svg()).on_click(show(Dialog::Icon))),
			))
			.child(ui.sample(
				"Custom content",
				"A basic dialog holds the app's own content, here a list of choices.",
				div()
					.flex()
					.flex_col()
					.items_start()
					.gap_y(px(12.))
					.child(Button::outlined("show-ringtone", "Choose a ringtone").icon(symbols::NOTIFICATIONS.svg()).on_click(show(Dialog::Ringtone)))
					.child(ui.status(closed)),
			))
			.children(shown)
	}
}
