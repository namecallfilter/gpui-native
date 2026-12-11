//! Standard button groups, whose buttons give way to the one that is pressed.

use gpui::components::{Button, ButtonGroup, ButtonSize};
use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, SharedString, Window, div, material_symbols as symbols, px};

use crate::ui::Ui;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| ButtonGroups { tapped: None }).into()
}

struct ButtonGroups {
	tapped: Option<SharedString>,
}

impl ButtonGroups {
	fn tap(
		label: &'static str, cx: &Context<Self>,
	) -> impl Fn(&ClickEvent, &mut Window, &mut App) + 'static {
		cx.listener(move |groups, _, _, cx| {
			groups.tapped = Some(label.into());
			cx.notify();
		})
	}
}

impl Render for ButtonGroups {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let player = ButtonGroup::new("player")
			.button(
				Button::tonal("previous", "Back")
					.icon(symbols::SKIP_PREVIOUS.svg())
					.on_click(Self::tap("Back", cx)),
			)
			.button(
				Button::filled("play", "Play")
					.icon(symbols::PLAY_ARROW.svg())
					.button_size(ButtonSize::Medium)
					.on_click(Self::tap("Play", cx)),
			)
			.button(
				Button::tonal("next", "Next")
					.icon(symbols::SKIP_NEXT.svg())
					.on_click(Self::tap("Next", cx)),
			);
		let editor = ButtonGroup::new("editor").buttons([
			Button::outlined("cut", "Cut")
				.icon(symbols::CONTENT_CUT.svg())
				.on_click(Self::tap("Cut", cx)),
			Button::outlined("copy", "Copy")
				.icon(symbols::CONTENT_COPY.svg())
				.on_click(Self::tap("Copy", cx)),
			Button::outlined("paste", "Paste")
				.icon(symbols::CONTENT_PASTE.svg())
				.on_click(Self::tap("Paste", cx)),
		]);
		let steps = ButtonGroup::new("steps").buttons([
			Button::text("undo", "Undo")
				.icon(symbols::UNDO.svg())
				.on_click(Self::tap("Undo", cx)),
			Button::text("redo", "Redo")
				.icon(symbols::REDO.svg())
				.disabled(true),
			Button::filled("done", "Done").on_click(Self::tap("Done", cx)),
		]);
		let tapped = match &self.tapped {
			Some(label) => format!("Tapped {label}"),
			None => "Press and hold a button".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Standard groups",
				"Pressing a button widens it, and its neighbors make room: the motion that makes a group expressive.",
				div()
					.flex()
					.flex_col()
					.items_start()
					.gap_y(px(16.))
					.child(player)
					.child(editor)
					.child(steps)
					.child(ui.status(tapped)),
			))
	}
}
