//! A gpui-native app that shows what its host tells it of its view and its screen: the view's
//! size, the density, the font scale, whether the system is in dark mode and how many times that
//! changed, how far the system bars and the display cutout cover the view at each edge, and how
//! far the keyboard does, which the text input at the bottom brings up. Sizes are in pixels, which
//! are Android's dp. The screen is dark while the system is.
//!
//! Its root is padded by the safe area, so in an activity that draws it under the system bars
//! the text keeps clear of them.

use gpui::native::{
	KeyboardAvoidingElement, SafeAreaElement, TextInputState, WindowExt, text_input,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Entity, Result, Subscription, Window, WindowAppearance, WindowHandle,
	WindowOptions, black, div, px, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
pub struct Status {
	appearance_changes: u32,
	input: Entity<TextInputState>,
	_appearance: Subscription,
}

impl Render for Status {
	fn render(&mut self, window: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
		let viewport = window.viewport_size();
		let safe_area = window.safe_area_insets();
		let appearance = window.appearance();
		let (background, color) = match appearance {
			WindowAppearance::Dark | WindowAppearance::VibrantDark => (rgb(0x1e_1f22), white()),
			WindowAppearance::Light | WindowAppearance::VibrantLight => (white().into(), black()),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.avoid_keyboard()
			.p(px(16.))
			.bg(background)
			.text_color(color)
			.child(format!(
				"Viewport: {:.2} by {:.2}",
				f32::from(viewport.width),
				f32::from(viewport.height)
			))
			.child(format!("Scale: {:.2}", window.scale_factor()))
			.child(format!("Font scale: {:.2}", window.font_scale()))
			.child(format!(
				"Appearance: {appearance:?}, changed {} times",
				self.appearance_changes
			))
			.child(format!(
				"Safe area: {:.2} {:.2} {:.2} {:.2}",
				f32::from(safe_area.top),
				f32::from(safe_area.right),
				f32::from(safe_area.bottom),
				f32::from(safe_area.left)
			))
			.child(format!(
				"Keyboard: {:.2}",
				f32::from(window.keyboard_inset())
			))
			.child(
				text_input(&self.input)
					.hint("Type here")
					.p(px(8.))
					.bg(rgb(0x88_8888)),
			)
	}
}

/// Opens the app's window.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Status>> {
	cx.open_window(WindowOptions::default(), |window, cx| {
		cx.new(|cx: &mut Context<Status>| {
			let appearance = cx.observe_window_appearance(window, |status, _, cx| {
				status.appearance_changes += 1;
				cx.notify();
			});
			Status {
				appearance_changes: 0,
				input: cx.new(TextInputState::new),
				_appearance: appearance,
			}
		})
	})
}
