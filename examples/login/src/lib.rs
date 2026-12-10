//! A gpui-native app with a sign-in form whose inputs tell Android's autofill services what they
//! hold, so that a password manager offers the user's username and password for them.

use gpui::native::{
	AutofillHint, ImeAction, InputType, SafeAreaElement, TextInputState, text_input,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Entity, Result, Window, WindowHandle, WindowOptions, black, div, px, rgb,
	white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
pub struct SignIn {
	username: Entity<TextInputState>,
	password: Entity<TextInputState>,
}

impl Render for SignIn {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.text_color(black())
			.child("Sign in")
			.child(
				text_input(&self.username)
					.hint("Email address")
					.input_type(InputType::Email)
					.ime_action(ImeAction::Next)
					.autofill_hints([AutofillHint::Username, AutofillHint::EmailAddress])
					.p(px(12.))
					.bg(rgb(0xee_eeee)),
			)
			.child(
				text_input(&self.password)
					.hint("Password")
					.input_type(InputType::Password)
					.autofill_hints([AutofillHint::Password])
					.p(px(12.))
					.bg(rgb(0xee_eeee)),
			)
	}
}

/// Opens the app's window, which shows the sign-in form.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<SignIn>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| SignIn {
			username: cx.new(TextInputState::new),
			password: cx.new(TextInputState::new),
		})
	})
}
