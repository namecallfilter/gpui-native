//! A gpui-native app with state: a count and the buttons that change it.

use gpui::prelude::*;
use gpui::{
	App, Application, Div, Result, Stateful, Window, WindowHandle, WindowOptions, div, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Counter {
	count: u32,
}

impl Render for Counter {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let add_one = cx.listener(|counter: &mut Self, _, _, cx| {
			counter.count += 1;
			cx.notify();
		});
		let reset = cx.listener(|counter: &mut Self, _, _, cx| {
			counter.count = 0;
			cx.notify();
		});
		div()
			.flex()
			.flex_col()
			.size_full()
			.p_4()
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			.child(
				div()
					.pb_4()
					.text_xl()
					.child(format!("Count: {}", self.count)),
			)
			.child(button("add-one", "Add one").on_click(add_one))
			.child(div().pt_2().child(button("reset", "Reset").on_click(reset)))
	}
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p_4()
		.bg(rgb(0x58_65f2))
		.active(|style| style.bg(rgb(0x47_52c4)))
		.child(label)
}

/// Opens the app's window, with the count at zero.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Counter>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Counter { count: 0 })
	})
}
