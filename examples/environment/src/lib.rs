//! A gpui-native app that shows what its host tells it of its view and its screen: the view's
//! size, the density, the font scale, whether the system is in dark mode and how many times that
//! changed, how far the system bars and the display cutout cover the view at each edge, how far
//! the keyboard does, which the text input at the bottom brings up, and how long UI that would hide
//! itself after 4 seconds stays as the user's accessibility settings ask, with text alone and with
//! controls, and whether a touch exploration service, such as a screen reader, is on. Sizes are in
//! pixels, which are Android's dp. The screen is dark while the system is.
//!
//! Its root is padded by the safe area, so in an activity that draws it under the system bars
//! the text keeps clear of them.

use std::time::Duration;

use gpui::native::{
	KeyboardAvoidingElement, SafeAreaElement, TextInputState, TimedContent, WindowExt, text_input,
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

/// The timeout that the screen shows how long the user's settings make it: that of Compose's short
/// snackbar.
const TIMEOUT: Duration = Duration::from_secs(4);
/// UI with text alone.
const TEXT: TimedContent = TimedContent {
	icons: false,
	text: true,
	controls: false,
};
/// UI with text and controls, as a snackbar with an action is, which Compose's says has icons too.
const TEXT_AND_CONTROLS: TimedContent = TimedContent {
	icons: true,
	text: true,
	controls: true,
};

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
			.child(format!(
				"Timeouts: {:.2} s to read, {:.2} s to act",
				window.recommended_timeout(TIMEOUT, TEXT).as_secs_f32(),
				window
					.recommended_timeout(TIMEOUT, TEXT_AND_CONTROLS)
					.as_secs_f32()
			))
			.child(format!(
				"Touch exploration: {}",
				if window.is_touch_exploration_enabled() {
					"on"
				} else {
					"off"
				}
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
