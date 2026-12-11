//! A horizontal divider between two lines of a column, and a vertical one between two words of a
//! row.

use gpui::prelude::*;
use gpui::{AnyView, App, Window, div, px};
use gpui_native_components::Divider;

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Dividers",
	view,
};

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Dividers).into()
}

struct Dividers;

impl Render for Dividers {
	fn render(&mut self, _: &mut Window, _: &mut Context<Self>) -> impl IntoElement {
		div()
			.flex()
			.flex_col()
			.gap(px(16.))
			.child(
				div()
					.flex()
					.flex_col()
					.gap(px(8.))
					.child("Above")
					.child(Divider::horizontal())
					.child("Below"),
			)
			.child(
				div()
					.flex()
					.gap(px(8.))
					.child("Left")
					.child(Divider::vertical())
					.child("Right"),
			)
	}
}
