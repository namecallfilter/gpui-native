//! Buttons of each emphasis, with and without icons, at each of the five sizes.

use gpui::components::{Button, ButtonSize, ConnectedButtonGroup, ToggleButton};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, Div, ElementId, SharedString, Window, div, px};

use crate::ui::Ui;

/// What makes a button of one kind, from its id and its label.
type Kind = fn(ElementId, SharedString) -> Button;

/// The kinds of button, from the most emphasis to the least, by name, with the icon each shows in
/// the row of buttons with icons, and its label there.
const KINDS: [(&str, Kind, Symbol, &str); 5] = [
	("Filled", Button::filled, symbols::SEND, "Send"),
	("Tonal", Button::tonal, symbols::SHARE, "Share"),
	("Elevated", Button::elevated, symbols::EDIT, "Edit"),
	("Outlined", Button::outlined, symbols::DOWNLOAD, "Save"),
	("Text", Button::text, symbols::OPEN_IN_NEW, "Open"),
];

const SIZES: [(ButtonSize, &str); 5] = [
	(ButtonSize::ExtraSmall, "XS"),
	(ButtonSize::Small, "S"),
	(ButtonSize::Medium, "M"),
	(ButtonSize::Large, "L"),
	(ButtonSize::ExtraLarge, "XL"),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Buttons {
		size: 1,
		tapped: None,
	})
	.into()
}

struct Buttons {
	/// The size the sizes sample shows, by its place in [`SIZES`].
	size: usize,
	tapped: Option<SharedString>,
}

impl Buttons {
	fn tap(
		label: impl Into<SharedString>, cx: &Context<Self>,
	) -> impl Fn(&ClickEvent, &mut Window, &mut App) + 'static {
		let label = label.into();
		cx.listener(move |buttons, _, _, cx| {
			buttons.tapped = Some(label.clone());
			cx.notify();
		})
	}

	fn sizes(&self, cx: &Context<Self>) -> Div {
		let chooser = ConnectedButtonGroup::new().buttons(SIZES.iter().enumerate().map(
			|(index, &(_, name))| {
				ToggleButton::tonal(name, name, self.size == index)
					.flex_1()
					.on_change(cx.listener(move |buttons, _, _, cx| {
						buttons.size = index;
						cx.notify();
					}))
			},
		));
		let (size, name) = SIZES[self.size];
		let label = format!("Size {name}");
		div().flex().flex_col().gap_y(px(20.)).child(chooser).child(
			div()
				.flex()
				.flex_wrap()
				.items_center()
				.gap(px(8.))
				.child(
					Button::filled("sized-filled", label.clone())
						.icon(symbols::ADD.svg())
						.button_size(size)
						.on_click(Self::tap(label, cx)),
				)
				.child(
					Button::tonal("sized-tonal", "Tonal")
						.button_size(size)
						.on_click(Self::tap("Tonal", cx)),
				),
		)
	}
}

impl Render for Buttons {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		let plain = KINDS
			.map(|(name, kind, ..)| kind(name.into(), name.into()).on_click(Self::tap(name, cx)));
		let with_icons = KINDS.map(|(_, kind, icon, label)| {
			kind(
				ElementId::Name(format!("{label} with icon").into()),
				label.into(),
			)
			.icon(icon.svg())
			.on_click(Self::tap(label, cx))
		});
		let disabled = KINDS.map(|(name, kind, ..)| {
			kind(
				ElementId::Name(format!("{name} disabled").into()),
				name.into(),
			)
			.disabled(true)
		});
		let row = || div().flex().flex_wrap().gap(px(8.));
		let tapped = match &self.tapped {
			Some(label) => format!("Tapped {label}"),
			None => "Tap a button".to_owned(),
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Common buttons",
				"Five kinds, from the most emphasis to the least. Filled buttons are for the final or unblocking action of a flow.",
				div().flex().flex_col().gap_y(px(16.)).child(row().children(plain)).child(ui.status(tapped)),
			))
			.child(ui.sample("With icons", "An icon before the label makes the action quicker to read.", row().children(with_icons)))
			.child(ui.sample(
				"Sizes",
				"Expressive buttons come in five sizes, from extra small to extra large.",
				self.sizes(cx),
			))
			.child(ui.sample("Disabled", "A disabled button shows that the action is unavailable.", row().children(disabled)))
	}
}
