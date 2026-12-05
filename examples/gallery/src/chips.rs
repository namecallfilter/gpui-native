//! A row of each kind of chip: an assist chip with an icon and an elevated one; three filter chips
//! and an elevated one, which a tap selects or not and which show an icon while they are selected;
//! an input chip with an avatar and a trailing icon, which a tap selects or not; and a suggestion
//! chip and an elevated one with an icon. A row of disabled chips follows, one of each kind, and a
//! line under them counts the clicks on the assist and suggestion chips and says which was clicked
//! last.

use gpui::prelude::*;
use gpui::{AnyView, App, ClickEvent, Div, ReadGlobal, Svg, Window, div, px, svg};
use gpui_native_components::{AssistChip, FilterChip, InputChip, SuggestionChip, Theme};

use crate::Section;

pub(crate) const SECTION: Section = Section {
	name: "Chips",
	view,
};

/// The flat filter chips' labels.
const FILTERS: [&str; 3] = ["Bus", "Train", "Walk"];

fn view(_: &mut Window, cx: &mut App) -> AnyView {
	cx.new(|_| Chips {
		clicks: 0,
		clicked: None,
		filters: [true, false, false],
		elevated_filter: false,
		input: false,
	})
	.into()
}

struct Chips {
	/// How many times the assist and suggestion chips were clicked.
	clicks: u32,
	/// The label of the chip that was clicked last.
	clicked: Option<&'static str>,
	/// Whether each flat filter chip is selected, by its place in [`FILTERS`].
	filters: [bool; 3],
	/// Whether the elevated filter chip is selected.
	elevated_filter: bool,
	/// Whether the input chip is selected.
	input: bool,
}

impl Render for Chips {
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let primary = Theme::global(cx).colors.scheme(window).primary;
		let avatar = || div().size(px(24.)).bg(primary);
		let filters = FILTERS.iter().enumerate().map(|(index, filter)| {
			let selected = self.filters[index];
			FilterChip::new(("filter", index), *filter, selected)
				.when(selected, |chip| chip.leading_icon(icon()))
				.on_click(cx.listener(move |chips, _, _, cx| {
					chips.filters[index] = !chips.filters[index];
					cx.notify();
				}))
		});
		div()
			.flex()
			.flex_col()
			.child(
				row()
					.child(
						AssistChip::new("assist", "Assist")
							.leading_icon(icon())
							.on_click(cx.listener(count("Assist"))),
					)
					.child(
						AssistChip::elevated("elevated-assist", "Elevated assist")
							.on_click(cx.listener(count("Elevated assist"))),
					),
			)
			.child(
				row().children(filters).child(
					FilterChip::elevated(
						"elevated-filter",
						"Elevated filter",
						self.elevated_filter,
					)
					.when(self.elevated_filter, |chip| chip.leading_icon(icon()))
					.on_click(cx.listener(|chips, _, _, cx| {
						chips.elevated_filter = !chips.elevated_filter;
						cx.notify();
					})),
				),
			)
			.child(
				row().child(
					InputChip::new("input", "Input", self.input)
						.avatar(avatar())
						.trailing_icon(icon())
						.on_click(cx.listener(|chips, _, _, cx| {
							chips.input = !chips.input;
							cx.notify();
						})),
				),
			)
			.child(
				row()
					.child(
						SuggestionChip::new("suggestion", "Suggestion")
							.on_click(cx.listener(count("Suggestion"))),
					)
					.child(
						SuggestionChip::elevated("elevated-suggestion", "Elevated suggestion")
							.icon(icon())
							.on_click(cx.listener(count("Elevated suggestion"))),
					),
			)
			.child(
				row()
					.child(
						AssistChip::new("assist-disabled", "Assist disabled")
							.disabled(true)
							.on_click(cx.listener(count("Assist disabled"))),
					)
					.child(
						FilterChip::new("filter-disabled", "Filter disabled", true)
							.leading_icon(icon())
							.disabled(true),
					)
					.child(
						InputChip::new("input-disabled", "Input disabled", false)
							.avatar(avatar())
							.disabled(true),
					)
					.child(
						SuggestionChip::new("suggestion-disabled", "Suggestion disabled")
							.disabled(true)
							.on_click(cx.listener(count("Suggestion disabled"))),
					),
			)
			.child(match self.clicked {
				Some(chip) => format!("Clicks: {}, the last on {chip}", self.clicks),
				None => "Clicks: 0".to_owned(),
			})
	}
}

/// A row of chips, which wraps where the screen is too narrow for it.
fn row() -> Div {
	div().flex().flex_wrap().gap_x(px(8.))
}

/// The gallery's icon.
fn icon() -> Svg {
	svg().path("icons/add.svg")
}

/// Counts a click on the chip labelled `chip`.
fn count(
	chip: &'static str,
) -> impl Fn(&mut Chips, &ClickEvent, &mut Window, &mut Context<Chips>) + 'static {
	move |chips, _, _, cx| {
		chips.clicks += 1;
		chips.clicked = Some(chip);
		cx.notify();
	}
}
