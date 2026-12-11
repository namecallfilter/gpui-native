//! White boxes raised above a gray area, each with its label in its middle, in rows 24 dp apart.
//! "Raised" is 8 dp up, with rounded corners, beside "Flat", which is not raised, and "Corner", 8 dp
//! up with only its top left corner rounded. "Covered" is 8 dp up, and "Over", its later sibling,
//! is blue and lies over its bottom right corner. "Pressed" is 2 dp up, rises to 8 dp while it is
//! pressed, and settles again once it is let go, as its transition moves it. "Bare" is 8 dp up with
//! nothing else, no background and no corners: only its label. "Lifted" is not raised. The area is
//! each box's parent, but for "Covered" and "Over", so it cuts none of their shadows.
//!
//! Under the area, "Moved" is 8 dp up in a gray area of its own. Above it, a button that reads "Lift"
//! raises "Lifted" 8 dp and moves "Moved" 80 dp right, and then reads "Lower" and puts them back.

use std::time::Duration;

use gpui::native::{Animated, CubicBezier, SafeAreaElement, StyledExt, Timing, TransitionElement};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, Result, Window, WindowHandle, WindowOptions, div, px, rgb,
	transparent_black, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The color of the area that the boxes are raised above.
const GRAY: u32 = 0xdd_dddd;
const BLUE: u32 = 0x3b_6ea5;

/// How far up the raised boxes are, in dp.
const ELEVATION: f32 = 8.;

/// How far up "Pressed" is while it is not pressed, in dp.
const RESTING: f32 = 2.;

/// How far right the button moves "Moved", in dp.
const MOVED: f32 = 80.;

/// The app's one screen.
#[derive(Debug)]
pub struct Elevation {
	lifted: bool,
}

impl Render for Elevation {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let lift = cx.listener(|screen: &mut Self, _: &ClickEvent, _, cx| {
			screen.lifted = !screen.lifted;
			cx.notify();
		});
		// Compose's elevation rises with Material's fast-out-slow-in easing.
		let rise = Timing::tween(
			Duration::from_millis(120),
			CubicBezier::new(0.4, 0., 0.2, 1.),
		);
		div()
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.flex()
			.flex_col()
			.gap(px(16.))
			.bg(white())
			.text_xs()
			.child(
				labelled(if self.lifted { "Lower" } else { "Lift" })
					.id("lift")
					.bg(rgb(GRAY))
					.on_click(lift),
			)
			.child(
				div()
					.flex()
					.flex_wrap()
					.gap(px(24.))
					.p(px(24.))
					.bg(rgb(GRAY))
					.child(labelled("Raised").rounded(px(12.)).elevation(px(ELEVATION)))
					.child(labelled("Flat").rounded(px(12.)))
					.child(
						labelled("Corner")
							.rounded_tl(px(20.))
							.elevation(px(ELEVATION)),
					)
					.child(
						div()
							.relative()
							.w(px(120.))
							.h(px(60.))
							.child(labelled("Covered").absolute().elevation(px(ELEVATION)))
							.child(
								labelled("Over")
									.absolute()
									.top(px(20.))
									.left(px(40.))
									.bg(rgb(BLUE)),
							),
					)
					.child(
						labelled("Pressed")
							.id("pressed")
							.rounded(px(12.))
							.elevation(px(RESTING))
							.active(|style| style.elevation(px(ELEVATION)))
							.transition(Animated::Elevation, rise),
					)
					.child(
						labelled("Bare")
							.bg(transparent_black())
							.elevation(px(ELEVATION)),
					)
					.child(
						labelled("Lifted")
							.when(self.lifted, |lifted| lifted.elevation(px(ELEVATION))),
					),
			)
			.child(
				div().p(px(24.)).bg(rgb(GRAY)).child(
					labelled("Moved")
						.elevation(px(ELEVATION))
						.when(self.lifted, |moved| moved.translate_x(px(MOVED))),
				),
			)
	}
}

/// A white box 80 by 40 dp with `label` in its middle.
fn labelled(label: &'static str) -> Div {
	div()
		.flex()
		.flex_none()
		.items_center()
		.justify_center()
		.w(px(80.))
		.h(px(40.))
		.bg(white())
		.child(label)
}

/// Opens the app's window, with "Lifted" and "Moved" where the button puts them back.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Elevation>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Elevation { lifted: false })
	})
}
