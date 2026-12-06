//! A gpui-native app with a form whose fields are the rows of a list: a hundred of them, each
//! under its label. The form stays above the keyboard while the keyboard is up.

use std::ops::Range;

use gpui::native::{KeyboardAvoidingElement, SafeAreaElement, TextInputState, text_input};
use gpui::prelude::*;
use gpui::{
	App, Application, Div, Entity, Result, Window, WindowHandle, WindowOptions, black, div, rgb,
	uniform_list, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// How many rows the form's list has, each with a field.
const ROWS: usize = 100;

const FIELD: u32 = 0xdd_e4ee;

/// The app's one screen.
pub struct Form {
	fields: Vec<Entity<TextInputState>>,
}

impl Form {
	fn render_rows(&self, rows: Range<usize>) -> Vec<Div> {
		rows.map(|row| {
			div()
				.p_2()
				.child(format!("Field {row}"))
				.child(text_input(&self.fields[row]).p_2().bg(rgb(FIELD)))
		})
		.collect()
	}
}

impl Render for Form {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let rows = cx.processor(|form: &mut Self, rows, _, _| form.render_rows(rows));
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.avoid_keyboard()
			.bg(white())
			.text_color(black())
			.child(uniform_list("fields", ROWS, rows).flex_grow())
	}
}

/// Opens the app's window, with every field empty.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Form>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Form {
			fields: (0..ROWS).map(|_| cx.new(TextInputState::new)).collect(),
		})
	})
}
