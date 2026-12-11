//! A time picker on the 12-hour clock at 2:30 PM, with a button that swaps it for a time input of
//! the same time and back, as Material's time picker dialog does, and a time picker on the 24-hour
//! clock at 9:05. Above each, a line says the time it picked, from 00:00 to 23:59, and whether
//! what was typed into the input is a time.

use gpui::prelude::*;
use gpui::{AnyView, App, Entity, Window, div};
use gpui_native_components::{Button, TimeInput, TimePicker, TimePickerState};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Time pickers",
	view,
};

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx| {
		let twelve_hour = cx.new(|_| TimePickerState::new(14, 30, false));
		let twenty_four_hour = cx.new(|_| TimePickerState::new(9, 5, true));
		cx.observe(&twelve_hour, |_, _, cx| cx.notify()).detach();
		cx.observe(&twenty_four_hour, |_, _, cx| cx.notify())
			.detach();
		TimePickers {
			twelve_hour,
			twenty_four_hour,
			typing: false,
		}
	})
	.into()
}

struct TimePickers {
	twelve_hour: Entity<TimePickerState>,
	twenty_four_hour: Entity<TimePickerState>,
	/// Whether the time on the 12-hour clock is typed into a time input rather than picked on a
	/// dial.
	typing: bool,
}

/// A line that says the time that `state` picked, after `name`.
fn line(name: &str, state: &TimePickerState) -> String {
	let typed = if state.is_input_valid() {
		""
	} else {
		", typed time not valid"
	};
	format!("{name}: {:02}:{:02}{typed}", state.hour(), state.minute())
}

impl Render for TimePickers {
	fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let twelve_hour = if self.typing {
			TimeInput::new("12-hour input", &self.twelve_hour).into_any_element()
		} else {
			TimePicker::new("12-hour picker", &self.twelve_hour).into_any_element()
		};
		let swap = Button::text(
			"swap",
			if self.typing {
				"Use the dial"
			} else {
				"Type the time"
			},
		)
		.on_click(cx.listener(|pickers, _, _, cx| {
			pickers.typing = !pickers.typing;
			cx.notify();
		}));
		div()
			.flex()
			.flex_col()
			.items_start()
			.child(line("12-hour", self.twelve_hour.read(cx)))
			.child(twelve_hour)
			.child(div().flex().child(swap))
			.child(line("24-hour", self.twenty_four_hour.read(cx)))
			.child(TimePicker::new("24-hour picker", &self.twenty_four_hour))
	}
}
