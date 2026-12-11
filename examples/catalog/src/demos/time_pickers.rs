//! A time picker's dial and its field, on a 12-hour or a 24-hour clock.

use gpui::components::{ListItem, Switch, TimeInput, TimePicker, TimePickerState};
use gpui::prelude::*;
use gpui::{AnyView, App, Entity, Window, div, px};

use crate::ui::Ui;

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx| TimePickers {
		dial: cx.new(|_| TimePickerState::new(7, 30, false)),
		input: cx.new(|_| TimePickerState::new(18, 45, false)),
	})
	.into()
}

struct TimePickers {
	dial: Entity<TimePickerState>,
	input: Entity<TimePickerState>,
}

impl TimePickers {
	/// Puts both pickers on a 24-hour clock if `is_24_hour`, or a 12-hour one, at their times.
	fn set_24_hour(&mut self, is_24_hour: bool, cx: &mut Context<Self>) {
		for state in [&mut self.dial, &mut self.input] {
			let (hour, minute) = {
				let state = state.read(cx);
				(state.hour(), state.minute())
			};
			*state = cx.new(|_| TimePickerState::new(hour, minute, is_24_hour));
		}
		cx.notify();
	}
}

/// `state`'s time, as its clock shows it.
fn time(state: &TimePickerState) -> String {
	if state.is_24_hour() {
		format!("{:02}:{:02}", state.hour(), state.minute())
	} else {
		let hour = match state.hour() % 12 {
			0 => 12,
			hour => hour,
		};
		format!(
			"{hour}:{:02} {}",
			state.minute(),
			if state.is_pm() { "PM" } else { "AM" }
		)
	}
}

impl Render for TimePickers {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let is_24_hour = self.dial.read(cx).is_24_hour();
		let clock = ListItem::toggleable("24 hour", "24-hour clock", is_24_hour)
			.trailing(Switch::new("24 hour switch", "24-hour clock", is_24_hour))
			.on_change(
				cx.listener(|pickers, checked: &bool, _, cx| pickers.set_24_hour(*checked, cx)),
			);
		let input = self.input.read(cx);
		let input_status = if input.is_input_valid() {
			format!("Alarm at {}", time(input))
		} else {
			"Not a time".to_owned()
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(div().mx(px(-16.)).child(clock))
			.child(
				ui.sample(
					"Dial",
					"Drag the hand to the hour, then to the minute; switch between them at the top.",
					div()
						.flex()
						.flex_col()
						.items_center()
						.gap_y(px(12.))
						.child(TimePicker::new("dial", &self.dial))
						.child(ui.status(format!("Wake up at {}", time(self.dial.read(cx))))),
				),
			)
			.child(
				ui.sample(
					"Input",
					"Type the hour and the minute, for when the exact time is known.",
					div()
						.flex()
						.flex_col()
						.items_center()
						.gap_y(px(12.))
						.child(TimeInput::new("input", &self.input))
						.child(ui.status(input_status)),
				),
			)
	}
}
