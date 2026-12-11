//! Icon buttons of each style, and at each size and width.

use gpui::components::{
	ButtonSize, ConnectedButtonGroup, IconButton, IconButtonWidthOption, ToggleButton,
};
use gpui::material_symbols::{self as symbols, Symbol};
use gpui::prelude::*;
use gpui::{AnyView, App, Div, ElementId, SharedString, Svg, Window, div, px};

use crate::ui::Ui;

/// What makes an icon button of one style, from its id, its label and its icon.
type Style = fn(ElementId, SharedString, Svg) -> IconButton;

const STYLES: [(&str, Style); 4] = [
	("Standard", IconButton::standard),
	("Filled", IconButton::filled),
	("Tonal", IconButton::tonal),
	("Outlined", IconButton::outlined),
];

/// The actions of each row of styles.
const ACTIONS: [(&str, Symbol); 4] = [
	("Favorite", symbols::FAVORITE),
	("Share", symbols::SHARE),
	("Delete", symbols::DELETE),
	("Settings", symbols::SETTINGS),
];

const SIZES: [ButtonSize; 5] = [
	ButtonSize::ExtraSmall,
	ButtonSize::Small,
	ButtonSize::Medium,
	ButtonSize::Large,
	ButtonSize::ExtraLarge,
];

const WIDTHS: [(IconButtonWidthOption, &str); 3] = [
	(IconButtonWidthOption::Narrow, "Narrow"),
	(IconButtonWidthOption::Uniform, "Uniform"),
	(IconButtonWidthOption::Wide, "Wide"),
];

pub(crate) fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| IconButtons { width: 1, taps: 0 }).into()
}

struct IconButtons {
	/// The width the sizes sample shows, by its place in [`WIDTHS`].
	width: usize,
	taps: u32,
}

impl IconButtons {
	fn styles(&self, ui: &Ui, cx: &Context<Self>) -> Div {
		let rows = STYLES.map(|(name, style)| {
			let buttons = ACTIONS.map(|(action, icon)| {
				style(
					ElementId::Name(format!("{name} {action}").into()),
					action.into(),
					icon.svg(),
				)
				.on_click(cx.listener(|buttons, _, _, cx| {
					buttons.taps += 1;
					cx.notify();
				}))
			});
			div()
				.flex()
				.items_center()
				.gap_x(px(4.))
				.child(ui.label(name).w(px(80.)))
				.children(buttons)
		});
		div()
			.flex()
			.flex_col()
			.gap_y(px(4.))
			.children(rows)
			.child(ui.status(format!("{} taps", self.taps)))
	}

	fn sizes(&self, cx: &Context<Self>) -> Div {
		let chooser = ConnectedButtonGroup::new().buttons(WIDTHS.iter().enumerate().map(
			|(index, &(_, name))| {
				ToggleButton::tonal(name, name, self.width == index)
					.flex_1()
					.on_change(cx.listener(move |buttons, _, _, cx| {
						buttons.width = index;
						cx.notify();
					}))
			},
		));
		let (width, name) = WIDTHS[self.width];
		let sized = SIZES.iter().enumerate().map(|(index, &size)| {
			IconButton::filled(
				("sized", index),
				format!("{name} {index}"),
				symbols::ADD.svg(),
			)
			.button_size(size)
			.width_option(width)
		});
		div().flex().flex_col().gap_y(px(16.)).child(chooser).child(
			div()
				.flex()
				.flex_wrap()
				.items_center()
				.gap(px(8.))
				.children(sized),
		)
	}
}

impl Render for IconButtons {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let ui = Ui::of(window, cx);
		div()
			.flex()
			.flex_col()
			.gap_y(px(28.))
			.child(ui.sample(
				"Styles",
				"Standard icon buttons carry the least emphasis; filled ones the most.",
				self.styles(&ui, cx),
			))
			.child(ui.sample(
				"Sizes and widths",
				"Five sizes, each narrow, uniform or wide.",
				self.sizes(cx),
			))
	}
}
