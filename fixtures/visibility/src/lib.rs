//! A box that a button hides and shows again, between two boxes that stay. Hidden, it keeps its
//! place, and neither it nor the box in it, which tracks a focus handle and hears of clicks and of
//! fingers going down, is drawn or takes a touch or focus. Each click on the first box lays the
//! middle box out in another display, which leaves it as hidden or shown as it was. Below are how
//! often each box was clicked and a finger went down on the middle box, and whether the handle has
//! focus, and last a box in no display, which the button hides and shows with the middle box and
//! which stays out of the display either way.
//!
//! Each box shows its label, by which the example's tests find it.

use gpui::native::SafeAreaElement;
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, FocusHandle, MouseButton, Result, Stateful, Window,
	WindowHandle, WindowOptions, black, div, px, rgb, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const BLUE: u32 = 0x3b_6ea5;
const RED: u32 = 0xc0_3030;
const GREEN: u32 = 0x30_a050;

/// The app's one screen.
#[derive(Debug)]
pub struct Boxes {
	hidden: bool,
	/// The handle that the box in the box that hides tracks.
	middle: FocusHandle,
	first_clicks: u32,
	middle_clicks: u32,
	/// How many times a finger went down on the box in the box that hides.
	middle_downs: u32,
	/// How many times the app has focused the handle.
	focusings: u32,
}

impl Render for Boxes {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let click_first = cx.listener(|boxes: &mut Self, _: &ClickEvent, _, cx| {
			boxes.first_clicks += 1;
			cx.notify();
		});
		let click_middle = cx.listener(|boxes: &mut Self, _: &ClickEvent, _, cx| {
			boxes.middle_clicks += 1;
			cx.notify();
		});
		let down_middle = cx.listener(|boxes: &mut Self, _, _, cx| {
			boxes.middle_downs += 1;
			cx.notify();
		});
		let toggle = cx.listener(|boxes: &mut Self, _: &ClickEvent, _, cx| {
			boxes.hidden = !boxes.hidden;
			cx.notify();
		});
		let focus = cx.listener(|boxes: &mut Self, _: &ClickEvent, window, cx| {
			boxes.focusings += 1;
			boxes.middle.focus(window);
			cx.notify();
		});
		let shown = if self.hidden { "hidden" } else { "shown" };
		let focused = if self.middle.is_focused(window) {
			"yes"
		} else {
			"no"
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.text_color(black())
			.child(
				div()
					.flex()
					.gap_x(px(16.))
					.child(button("first", "First", GREEN).on_click(click_first))
					.child(
						div()
							.size(px(80.))
							.bg(rgb(RED))
							.when(self.first_clicks % 2 == 1, Styled::flex)
							.when(self.hidden, Styled::invisible)
							.child(
								div()
									.id("middle")
									.size_full()
									.track_focus(&self.middle)
									.on_click(click_middle)
									.on_mouse_down(MouseButton::Left, down_middle)
									.child("Middle"),
							),
					)
					.child(button("last", "Last", BLUE)),
			)
			.child(button("toggle", "Toggle", GREEN).on_click(toggle))
			.child(button("focus", "Focus middle", GREEN).on_click(focus))
			.child(format!(
				"Middle {shown}, clicked {} times, down on {} times, First clicked {} times",
				self.middle_clicks, self.middle_downs, self.first_clicks
			))
			.child(format!(
				"Middle focused: {focused}, focused {} times",
				self.focusings
			))
			.child(
				div()
					.hidden()
					.when(self.hidden, Styled::invisible)
					.child("Gone"),
			)
	}
}

/// An 80 dp square in `color` with the text `label` in it.
fn button(id: &'static str, label: &'static str, color: u32) -> Stateful<Div> {
	div().id(id).size(px(80.)).bg(rgb(color)).child(label)
}

/// Opens the app's window, with the box that hides shown.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Boxes>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Boxes {
			hidden: false,
			middle: cx.focus_handle(),
			first_clicks: 0,
			middle_clicks: 0,
			middle_downs: 0,
			focusings: 0,
		})
	})
}
