//! Exposed dropdown menus, in a column: a flavor, whose field is read-only and whose menu picks
//! one, a fruit, whose field is typed in and whose menu shows the fruits with what is typed in
//! their names and opens as it is typed in, and a disabled size. Each has an arrow that turns over
//! while its menu is open. Lines under them say whether each menu is open.

use gpui::native::{TextInputEvent, TextInputState};
use gpui::prelude::*;
use gpui::{AnyView, App, Entity, Subscription, Window, div, px, svg};
use gpui_native_components::{DropdownMenuItem, ExposedDropdownMenu, TextField};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Exposed dropdown menus",
	view,
};

/// The flavors that the flavor's menu picks from.
const FLAVORS: [&str; 4] = ["Vanilla", "Chocolate", "Strawberry", "Mint"];

/// The fruits that the fruit's menu picks from.
const FRUITS: [&str; 6] = ["Apple", "Banana", "Cherry", "Mango", "Orange", "Pear"];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|cx: &mut Context<ExposedDropdownMenus>| {
		let fruit = cx.new(TextInputState::new);
		let typing = cx.subscribe(&fruit, |menus, _, event, cx| {
			if matches!(event, TextInputEvent::Changed) {
				menus.fruit_expanded = true;
				cx.notify();
			}
		});
		ExposedDropdownMenus {
			flavor: with_text("Vanilla", cx),
			flavor_expanded: false,
			fruit,
			fruit_expanded: false,
			size: with_text("Medium", cx),
			_typing: typing,
		}
	})
	.into()
}

/// A state with `text` in it.
fn with_text(text: &'static str, cx: &mut App) -> Entity<TextInputState> {
	cx.new(|cx| {
		let mut state = TextInputState::new(cx);
		state.set_text(text, cx);
		state
	})
}

struct ExposedDropdownMenus {
	flavor: Entity<TextInputState>,
	flavor_expanded: bool,
	fruit: Entity<TextInputState>,
	fruit_expanded: bool,
	size: Entity<TextInputState>,
	/// What expands the fruit's menu as the user types in its field.
	_typing: Subscription,
}

impl Render for ExposedDropdownMenus {
	fn render(&mut self, _: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let flavors = FLAVORS.map(|flavor| {
			DropdownMenuItem::new(flavor, flavor).on_click(cx.listener(move |menus, _, _, cx| {
				menus
					.flavor
					.update(cx, |state, cx| state.set_text(flavor, cx));
				menus.flavor_expanded = false;
				cx.notify();
			}))
		});
		let typed = self.fruit.read(cx).text().to_lowercase();
		let fruits: Vec<_> = FRUITS
			.into_iter()
			.filter(|fruit| fruit.to_lowercase().contains(&typed))
			.map(|fruit| {
				DropdownMenuItem::new(fruit, fruit).on_click(cx.listener(move |menus, _, _, cx| {
					menus
						.fruit
						.update(cx, |state, cx| state.replace_text(fruit, cx));
					menus.fruit_expanded = false;
					cx.notify();
				}))
			})
			.collect();
		let arrow = || svg().path("icons/arrow_down.svg");
		let flavor = ExposedDropdownMenu::new(
			"flavor",
			TextField::filled("flavor field", &self.flavor).label("Flavor"),
			self.flavor_expanded,
			cx.listener(|menus, expanded: &bool, _, cx| {
				menus.flavor_expanded = *expanded;
				cx.notify();
			}),
		)
		.trailing_icon(arrow())
		.items(flavors);
		let fruit = ExposedDropdownMenu::new(
			"fruit",
			TextField::outlined("fruit field", &self.fruit)
				.label("Fruit")
				.single_line(),
			self.fruit_expanded,
			cx.listener(|menus, expanded: &bool, _, cx| {
				menus.fruit_expanded = *expanded;
				cx.notify();
			}),
		)
		.editable(true)
		.trailing_icon(arrow())
		.items(fruits);
		let size = ExposedDropdownMenu::new(
			"size",
			TextField::filled("size field", &self.size).label("Size"),
			false,
			|_, _, _| {},
		)
		.disabled(true)
		.trailing_icon(arrow());
		let open = |expanded: bool| if expanded { "open" } else { "closed" };
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.child(flavor)
			.child(fruit)
			.child(size)
			.child(format!("Flavor menu: {}", open(self.flavor_expanded)))
			.child(format!("Fruit menu: {}", open(self.fruit_expanded)))
	}
}
