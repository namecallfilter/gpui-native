//! A panel that slides in over a stage as one driven value goes from 0 to 1, turning from red to
//! blue, with a scrim over the stage that darkens as it comes. The panel is hidden while the value
//! is at 0, and back closes it while it is shown. Buttons set the value to 0, 0.5 and 1, and a line
//! says how many times the app has rendered, which the buttons leave as it is.
//!
//! The scrim and the panel each have a label, by which the example's tests find them, in a color
//! that cannot be seen.

use gpui::native::{BackHandlingElement, Bound, DrivenElement, DrivenValue};
use gpui::prelude::*;
use gpui::{
	App, Application, DefiniteLength, Div, Entity, Result, Window, WindowHandle, WindowOptions,
	black, div, px, relative, rgb, transparent_black, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const GRAY: u32 = 0xdd_dddd;
const RED: u32 = 0xc0_3030;
const BLUE: u32 = 0x3b_6ea5;

/// How wide and tall the stage is, in dp.
const STAGE: f32 = 300.;

/// How wide and tall the panel is, in dp.
const PANEL: f32 = 200.;

/// The app's one screen.
#[derive(Debug)]
pub struct Values {
	/// How far the panel is in, from 0 for out to 1 for in.
	shown: Entity<DrivenValue>,
	renders: u32,
}

impl Values {
	fn show(&mut self, number: f32, cx: &mut Context<Self>) {
		self.shown.update(cx, |shown, cx| shown.set(number, cx));
	}
}

impl Render for Values {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		self.renders += 1;
		let shown = &self.shown;
		let scrim = labelled("Scrim")
			.absolute()
			.top_0()
			.left_0()
			.size_full()
			.bg(black())
			.bind(shown, Bound::opacity([(0., 0.), (1., 0.5)]));
		let out: DefiniteLength = relative(1.);
		let panel = labelled("Panel")
			.absolute()
			.top_0()
			.left_0()
			.size(px(PANEL))
			.bind(shown, Bound::translate_x([(0., out), (1., px(0.).into())]))
			.bind(shown, Bound::background([(0., rgb(RED)), (1., rgb(BLUE))]))
			.bind(shown, Bound::hidden_at(0.))
			.on_back(cx.listener(|values: &mut Self, _, _, cx| values.show(0., cx)));
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.p(px(16.))
			.bg(white())
			.text_xs()
			.child(
				div()
					.relative()
					.size(px(STAGE))
					.bg(rgb(GRAY))
					.child(scrim)
					.child(panel),
			)
			.child(format!("Renders: {}", self.renders))
			.children(
				[
					("open", "Open", 1.),
					("half", "Half", 0.5),
					("close", "Close", 0.),
				]
				.map(|(id, label, number)| {
					div().id(id).child(label).on_click(cx.listener(
						move |values: &mut Self, _, _, cx| {
							values.show(number, cx);
						},
					))
				}),
			)
	}
}

/// An element with the text `label` in it, drawn in no color.
fn labelled(label: &'static str) -> Div {
	div().text_color(transparent_black()).child(label)
}

/// Opens the app's window, with the panel out.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Values>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Values {
			shown: cx.new(|cx| DrivenValue::free(0., cx)),
			renders: 0,
		})
	})
}
