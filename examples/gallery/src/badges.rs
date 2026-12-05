//! Icons with a badge with no content, and with badges with "8" and "999+", each before a text that
//! names it, "Inbox", "Mail" and "Chats", and an icon button labelled "Alerts" with a badge with
//! "3". A line under them counts the button's clicks.

use gpui::prelude::*;
use gpui::{AnyView, App, ReadGlobal, Window, div, px, svg};
use gpui_native_components::{Badge, BadgedBox, IconButton, Theme};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Badges",
	view,
};

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Badges { clicks: 0 }).into()
}

struct Badges {
	/// How many times the icon button was clicked.
	clicks: u32,
}

impl Render for Badges {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let icon = Theme::global(cx).colors.scheme(window).on_surface_variant;
		let badged = |badge: Badge, name: &'static str| {
			div()
				.flex()
				.items_center()
				.gap(px(32.))
				.child(BadgedBox::new(
					badge,
					svg().path("icons/add.svg").size(px(24.)).text_color(icon),
				))
				.child(div().child(name))
		};
		let alerts = IconButton::standard("alerts", "Alerts", svg().path("icons/add.svg"))
			.on_click(cx.listener(|badges, _, _, cx| {
				badges.clicks += 1;
				cx.notify();
			}));
		div()
			.flex()
			.flex_col()
			.items_start()
			.gap(px(24.))
			.child(badged(Badge::new(), "Inbox"))
			.child(badged(Badge::new().child("8"), "Mail"))
			.child(badged(Badge::new().child("999+"), "Chats"))
			.child(BadgedBox::new(Badge::new().child("3"), alerts))
			.child(format!("Alerts clicks: {}", self.clicks))
	}
}
