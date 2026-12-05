//! A gpui-native app that tells accessibility services what its elements are: a heading, a
//! checkbox, a slider that a service can set and step, a choice of units, a section that expands,
//! a button that does nothing for now, and a status line that services read out when it changes.

use gpui::native::{AccessibleElement, LiveRegion, RangeAction, Role, SafeAreaElement};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, Result, SharedString, Stateful, Window, WindowHandle,
	WindowOptions, div, relative, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// How far a step that a service asks for moves the volume.
const STEP: f32 = 5.;

/// The app's one screen.
#[derive(Debug)]
pub struct Settings {
	remember: bool,
	/// From 0 to 100.
	volume: f32,
	imperial: bool,
	advanced: bool,
	/// What was last changed.
	status: SharedString,
}

impl Render for Settings {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let toggle_remember = cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
			settings.remember = !settings.remember;
			let remember = if settings.remember { "on" } else { "off" };
			settings.status = format!("Remember me {remember}").into();
			cx.notify();
		});
		let adjust_volume = cx.listener(|settings: &mut Self, action: &RangeAction, _, cx| {
			settings.volume = match *action {
				RangeAction::Set(volume) => volume.round(),
				RangeAction::Increment => (settings.volume + STEP).min(100.),
				RangeAction::Decrement => (settings.volume - STEP).max(0.),
				_ => return,
			};
			settings.status = format!("Volume {}", settings.volume).into();
			cx.notify();
		});
		let toggle_advanced = cx.listener(|settings: &mut Self, _: &ClickEvent, _, cx| {
			settings.advanced = !settings.advanced;
			let shown = if settings.advanced { "shown" } else { "hidden" };
			settings.status = format!("Advanced {shown}").into();
			cx.notify();
		});

		let remember = button("remember", "Remember me")
			.when(self.remember, |checkbox| checkbox.bg(rgb(0x23_a55a)))
			.accessibility(|a| a.role(Role::Checkbox).checked(self.remember))
			.on_click(toggle_remember);
		let volume = self.volume;
		let slider = div()
			.p_4()
			.accessibility(|a| {
				a.role(Role::Slider)
					.label("Volume")
					.range(0.0..=100.0, volume)
			})
			.on_range_action(adjust_volume)
			.child(format!("Volume: {volume}"))
			.child(
				div()
					.mt_2()
					.h_2()
					.w(relative(volume / 100.))
					.bg(rgb(0x58_65f2)),
			);
		let advanced = button("advanced", "Advanced")
			.accessibility(|a| a.expanded(self.advanced))
			.on_click(toggle_advanced);
		let delete = div()
			.p_4()
			.text_color(rgb(0x80_8080))
			.accessibility(|a| a.role(Role::Button).disabled(true))
			.child("Delete account");
		div()
			.flex()
			.flex_col()
			.size_full()
			.safe_area_padding()
			.p_4()
			.bg(rgb(0x1e_1f22))
			.text_color(white())
			.child(
				div()
					.pb_4()
					.text_xl()
					.accessibility(|a| a.role(Role::Heading))
					.child("Settings"),
			)
			.child(remember)
			.child(slider)
			.child(
				div()
					.flex()
					.gap_2()
					.child(self.unit("metric", "Metric", false, cx))
					.child(self.unit("imperial", "Imperial", true, cx)),
			)
			.child(div().pt_2().child(advanced).when(self.advanced, |section| {
				section.child(div().p_4().child("Developer options"))
			}))
			.child(delete)
			.child(
				div()
					.pt_4()
					.accessibility(|a| a.live_region(LiveRegion::Polite))
					.child(format!("Status: {}", self.status)),
			)
	}
}

impl Settings {
	/// The button that chooses the units `label`, which are imperial if `imperial`.
	fn unit(
		&self, id: &'static str, label: &'static str, imperial: bool, cx: &mut Context<Self>,
	) -> Stateful<Div> {
		let choose = cx.listener(move |settings: &mut Self, _: &ClickEvent, _, cx| {
			settings.imperial = imperial;
			settings.status = format!("Units {label}").into();
			cx.notify();
		});
		let chosen = self.imperial == imperial;
		button(id, label)
			.when(chosen, |unit| unit.bg(rgb(0x58_65f2)))
			.accessibility(|a| a.selected(chosen))
			.on_click(choose)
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

/// Opens the app's window, with the volume at half and nothing changed yet.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Settings>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Settings {
			remember: false,
			volume: 50.,
			imperial: false,
			advanced: false,
			status: "nothing changed yet".into(),
		})
	})
}
