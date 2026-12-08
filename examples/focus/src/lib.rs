//! A gpui-native app that moves input focus: fields that track focus handles, buttons that focus
//! one and take focus from all, one that locks the notes, which then track no handle and take no
//! focus, and what the app hears of focus and of the window's. A button turns blue while pressed
//! and lightens while a keyboard focuses it, and each field and button has a mark that lights
//! then. "Plain" has neither look until a click on it gives it both. "Lighten its focus in a
//! while", last, lightens the look it has while a keyboard focuses it a second after a click, and
//! "Darken its focus in a while" darkens it again.

use std::time::Duration;

use gpui::native::{GroupFocusElement, SafeAreaElement};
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

/// Where the notes are in [`Form::fields`].
const NOTES: usize = 2;

/// What a button draws while a keyboard focuses it.
const FOCUSED: u32 = 0x6d_6f78;

/// What "Darken its focus in a while" draws while a keyboard focuses it.
const LIGHTER_FOCUSED: u32 = 0x8d_8f98;

/// How long after a click "Lighten its focus in a while" changes its focused look.
const REFOCUS_DELAY: Duration = Duration::from_secs(1);

/// The app's one screen.
pub struct Form {
	/// Each field's name and the handle that its element tracks, which the notes' does not while
	/// they are locked.
	fields: [(&'static str, FocusHandle); 3],
	notes_locked: bool,
	/// Whether "Plain" has the looks of the other buttons.
	plain_styled: bool,
	/// Whether the last button has its lighter focused look.
	focus_lightened: bool,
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
		let lock_notes = cx.listener(|form: &mut Self, _: &ClickEvent, _, cx| {
			form.notes_locked = !form.notes_locked;
			cx.notify();
		});
		let style_plain = cx.listener(|form: &mut Self, _: &ClickEvent, _, cx| {
			form.plain_styled = true;
			cx.notify();
		});
		let lock_label = if self.notes_locked {
			"Unlock notes"
		} else {
			"Lock notes"
		};
		let locked = self.notes_locked.then_some(&self.fields[NOTES].1);
		let fields = self.fields.iter().map(|(name, handle)| {
			let field = div()
				.id(*name)
				.group(*name)
				.flex()
				.items_center()
				.justify_between()
				.p_4()
				.bg(if handle.is_focused(window) {
					rgb(0x58_65f2)
				} else {
					rgb(0x2b_2d31)
				})
				.when(locked != Some(handle), |field| field.track_focus(handle))
				.child(*name)
				.child(mark(name, true));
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
				div().pt_4().child(
					button("focus-email", "Focus email", Some(FOCUSED)).on_click(focus_email),
				),
			)
			.child(
				div().pt_2().child(
					button("clear-focus", "Clear focus", Some(FOCUSED)).on_click(clear_focus),
				),
			)
			.child(
				div()
					.pt_2()
					.child(button("lock-notes", lock_label, Some(FOCUSED)).on_click(lock_notes)),
			)
			.child(
				div().pt_2().child(
					button("plain", "Plain", self.plain_styled.then_some(FOCUSED))
						.on_click(style_plain),
				),
			)
			.child(self.refocus(cx))
	}
}

impl Form {
	/// The last button, which changes its focused look a while after a click.
	fn refocus(&self, cx: &mut Context<Self>) -> Div {
		let refocus_later = cx.listener(|_: &mut Self, _: &ClickEvent, _, cx| {
			let timers = cx.background_executor().clone();
			cx.spawn(async move |form, cx| {
				timers.timer(REFOCUS_DELAY).await;
				// Nothing is changed once the window is gone.
				form.update(cx, |form, cx| {
					form.focus_lightened = !form.focus_lightened;
					cx.notify();
				})
				.ok();
			})
			.detach();
		});
		let (refocus_label, refocused) = if self.focus_lightened {
			("Darken its focus in a while", LIGHTER_FOCUSED)
		} else {
			("Lighten its focus in a while", FOCUSED)
		};
		div()
			.pt_2()
			.child(button("refocus", refocus_label, Some(refocused)).on_click(refocus_later))
	}
}

/// A button that, if it has a `focused` color, turns blue while pressed and draws that color while a
/// keyboard focuses it, with a mark that lights then.
fn button(id: &'static str, label: &'static str, focused: Option<u32>) -> Stateful<Div> {
	div()
		.id(id)
		.group(id)
		.flex()
		.items_center()
		.justify_between()
		.p_4()
		.bg(rgb(0x3b_3d44))
		.when_some(focused, |button, focused| {
			button
				.active(|style| style.bg(rgb(0x47_52c4)))
				.focus_visible(move |style| style.bg(rgb(focused)))
		})
		.child(label)
		.child(mark(id, focused.is_some()))
}

/// A dot in a ring, which lights while a keyboard focuses `group`, the field or the button that it
/// is in, if it `lights`.
fn mark(group: &'static str, lights: bool) -> Div {
	let dot = div().size_2().rounded_full().when(lights, |dot| {
		dot.group_focus(group, |style| style.bg(white()))
	});
	div().p_1().rounded_full().bg(rgb(0x1e_1f22)).child(dot)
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
				notes_locked: false,
				plain_styled: false,
				focus_lightened: false,
				deactivations: 0,
				last_focused: "none",
				last_blurred: "none",
				_subscriptions: subscriptions,
			}
		})
	})
}
