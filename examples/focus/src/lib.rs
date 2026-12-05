//! A gpui-native app that moves input focus: fields that track focus handles, buttons that focus
//! one and take focus from all, and what the app hears of focus and of the window's.

use gpui::native::SafeAreaElement;
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, FocusHandle, Result, Stateful, Subscription, Window,
	WindowHandle, WindowOptions, div, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
pub struct Form {
	/// Each field's name and the handle that its element tracks.
	fields: [(&'static str, FocusHandle); 3],
	/// How many times the window has lost input focus.
	deactivations: u32,
	/// The field that last gained focus and the one that last lost it, as the focus listeners
	/// heard.
	last_focused: &'static str,
	last_blurred: &'static str,
	_subscriptions: Vec<Subscription>,
}

impl Render for Form {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let focused = self
			.fields
			.iter()
			.find(|(_, handle)| handle.is_focused(window));
		let focused = focused.map_or("none", |(name, _)| name);
		let active = if window.is_window_active() {
			"active"
		} else {
			"inactive"
		};
		let focus_email = cx.listener(|form: &mut Self, _: &ClickEvent, window, _| {
			form.fields[1].1.focus(window);
		});
		let clear_focus = cx.listener(|_: &mut Self, _: &ClickEvent, window, _| window.blur());
		let fields = self.fields.iter().map(|(name, handle)| {
			let field = div()
				.id(*name)
				.p_4()
				.bg(if handle.is_focused(window) {
					rgb(0x58_65f2)
				} else {
					rgb(0x2b_2d31)
				})
				.track_focus(handle)
				.child(*name);
			div().pt_2().child(field)
		});
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.p_4()
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			.child(format!("Focused: {focused}"))
			.child(format!(
				"Window: {active}, lost focus {} times",
				self.deactivations
			))
			.child(format!(
				"Last focused: {}, last blurred: {}",
				self.last_focused, self.last_blurred
			))
			.children(fields)
			.child(
				div()
					.pt_4()
					.child(button("focus-email", "Focus email").on_click(focus_email)),
			)
			.child(
				div()
					.pt_2()
					.child(button("clear-focus", "Clear focus").on_click(clear_focus)),
			)
	}
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p_4()
		.bg(rgb(0x3b_3d44))
		.active(|style| style.bg(rgb(0x47_52c4)))
		.child(label)
}

/// Opens the app's window, with no field focused.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Form>> {
	cx.open_window(WindowOptions::default(), |window, cx| {
		cx.new(|cx: &mut Context<Form>| {
			let fields = ["Name", "Email", "Notes"].map(|name| (name, cx.focus_handle()));
			let mut subscriptions =
				vec![cx.observe_window_activation(window, |form, window, cx| {
					if !window.is_window_active() {
						form.deactivations += 1;
						cx.notify();
					}
				})];
			for (name, handle) in &fields {
				let name = *name;
				subscriptions.push(cx.on_focus(handle, window, move |form, _, cx| {
					form.last_focused = name;
					cx.notify();
				}));
				subscriptions.push(cx.on_blur(handle, window, move |form, _, cx| {
					form.last_blurred = name;
					cx.notify();
				}));
			}
			Form {
				fields,
				deactivations: 0,
				last_focused: "none",
				last_blurred: "none",
				_subscriptions: subscriptions,
			}
		})
	})
}
