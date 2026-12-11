//! Dropdown menus anchored to the buttons that open them: an overflow menu of actions with icons,
//! and a menu that picks how a list is sorted.

use gpui::components::{Button, DismissRequest, DropdownMenu, DropdownMenuItem, IconButton};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, SharedString, Window, div, px};

use crate::ui::Ui;

/// The overflow menu's actions: a label, an icon and whether it is enabled.
const ACTIONS: [(&str, Symbol, bool); 5] = [
	("Edit", symbols::EDIT, true),
	("Share", symbols::SHARE, true),
	("Duplicate", symbols::CONTENT_COPY, true),
	("Move to folder", symbols::FOLDER, false),
	("Delete", symbols::DELETE, true),
];

/// The orders that the sort menu picks from.
const ORDERS: [&str; 4] = ["Newest", "Oldest", "Name", "Size"];

#[derive(Clone, Copy, PartialEq, Eq)]
enum Menu {
	Overflow,
	Sort,
}

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Menus {
		open: None,
		picked: None,
		order: 0,
	})
	.into()
}

struct Menus {
	open: Option<Menu>,
	/// The overflow menu's action picked last.
	picked: Option<SharedString>,
	/// The picked order, by its place in [`ORDERS`].
	order: usize,
}

impl Menus {
	fn toggle(&mut self, menu: Menu, cx: &mut Context<Self>) {
		self.open = if self.open == Some(menu) {
			None
		} else {
			Some(menu)
		};
		cx.notify();
	}

	fn menu(&self, menu: Menu, cx: &Context<Self>) -> Option<DropdownMenu> {
		(self.open == Some(menu)).then(|| {
			DropdownMenu::new(
				if menu == Menu::Overflow {
					"overflow menu"
				} else {
					"sort menu"
				},
				cx.listener(|menus, _: &DismissRequest, _, cx| {
					menus.open = None;
					cx.notify();
				}),
			)
		})
	}
}

impl Render for Menus {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let actions = ACTIONS.map(|(label, icon, enabled)| {
			DropdownMenuItem::new(label, label)
				.leading_icon(icon.svg())
				.disabled(!enabled)
				.on_click(cx.listener(move |menus, _, _, cx| {
					menus.picked = Some(label.into());
					menus.open = None;
					cx.notify();
				}))
		});
		let orders = ORDERS.iter().enumerate().map(|(index, &order)| {
			DropdownMenuItem::new(order, order)
				.when(self.order == index, |item| {
					item.trailing_icon(symbols::CHECK.svg())
				})
				.on_click(cx.listener(move |menus, _, _, cx| {
					menus.order = index;
					menus.open = None;
					cx.notify();
				}))
		});
		let overflow = div()
			.child(
				IconButton::standard("more", "More options", symbols::MORE_VERT.svg())
					.on_click(cx.listener(|menus, _, _, cx| menus.toggle(Menu::Overflow, cx))),
			)
			.children(
				self.menu(Menu::Overflow, cx)
					.map(|menu| menu.children(actions)),
			);
		let sort = div()
			.child(
				Button::tonal("sort", format!("Sort by {}", ORDERS[self.order]))
					.icon(symbols::SORT.svg())
					.on_click(cx.listener(|menus, _, _, cx| menus.toggle(Menu::Sort, cx))),
			)
			.children(self.menu(Menu::Sort, cx).map(|menu| menu.children(orders)));
		let picked = self.picked.as_ref().map_or_else(
			|| "Open the menu".to_owned(),
			|action| format!("Picked {action}"),
		);
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(
				ui.sample(
					"Overflow menu",
					"Actions that do not fit on screen, with icons; one is disabled.",
					div()
						.flex()
						.items_center()
						.justify_between()
						.child(ui.status(picked))
						.child(overflow),
				),
			)
			.child(ui.sample(
				"Choosing menu",
				"A menu marks the option that is chosen, and closes as another is picked.",
				div().flex().child(sort),
			))
	}
}
