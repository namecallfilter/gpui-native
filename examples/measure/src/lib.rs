//! A box that says the frame the host lays it out in, beside a sidebar that the buttons below it
//! make narrow or wide.
//!
//! The box learns its frame from `on_layout`, so it says nothing of it until the host has laid it
//! out, and says the new one a frame after the sidebar changes.

use gpui::native::MeasuredElement;
use gpui::prelude::*;
use gpui::{
	App, Application, Bounds, Div, Pixels, Result, Stateful, Window, WindowHandle, WindowOptions,
	div, px, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Measure {
	wide: bool,
	frame: Option<Bounds<Pixels>>,
}

impl Render for Measure {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let measured = cx.listener(|measure: &mut Self, frame: &Bounds<Pixels>, _, cx| {
			measure.frame = Some(*frame);
			cx.notify();
		});
		let said = self.frame.map_or_else(
			|| "Not laid out yet".to_owned(),
			|Bounds { origin, size }| {
				format!(
					"{:.1} by {:.1} dp at {:.1}, {:.1}",
					f32::from(size.width),
					f32::from(size.height),
					f32::from(origin.x),
					f32::from(origin.y)
				)
			},
		);
		let sidebar = if self.wide { 200. } else { 100. };
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.p(px(8.))
			.bg(white())
			.child(
				div()
					.flex()
					.gap_x(px(8.))
					.h(px(80.))
					.child(div().w(px(sidebar)).bg(rgb(0xdd_dddd)))
					.child(
						div()
							.flex_1()
							.min_w(px(0.))
							.bg(rgb(0x3b_6ea5))
							.text_color(white())
							.on_layout(measured)
							.child(said),
					),
			)
			.child(button("narrow", "Narrow sidebar").on_click(cx.listener(
				|measure: &mut Self, _, _, cx| {
					measure.wide = false;
					cx.notify();
				},
			)))
			.child(button("wide", "Wide sidebar").on_click(cx.listener(
				|measure: &mut Self, _, _, cx| {
					measure.wide = true;
					cx.notify();
				},
			)))
	}
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.text_color(white())
		.child(label)
}

/// Opens the app's window, with a narrow sidebar and the box not laid out yet.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Measure>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Measure {
			wide: false,
			frame: None,
		})
	})
}
