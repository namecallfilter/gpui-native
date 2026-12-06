// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/TextField.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/TextFieldDefaults.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/TextFieldImpl.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledTextFieldTokens.kt`.
//
// Copyright 2021 The Android Open Source Project
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

//! Material's text fields.

use std::fmt;

use gpui::native::{
	Accessibility, AccessibleElement, Animated, ImeAction, InputType, StyledExt, TextInput,
	TextInputState, TransitionElement, WindowExt, text_input,
};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Div, Edges, ElementId, Entity, Hsla, Pixels, ReadGlobal, SharedString,
	StyleRefinement, Window, div, px, relative,
};

use crate::interactive::{MINIMUM_INTERACTIVE_SIZE, interactive_box};
use crate::{ColorScheme, MotionScheme, Theme, TypeStyleExt, Typography};

/// The least width of a text field, in dp.
const MIN_WIDTH: f32 = 280.;

/// The least height of a text field's container, in dp.
const MIN_HEIGHT: f32 = 56.;

/// The space between a text field's container and its content at the start and the end, and at
/// the top and the bottom of a field with no label, in dp.
const TEXT_FIELD_PADDING: f32 = 16.;

/// The space above a field's minimized label and below its input, in dp.
const WITH_LABEL_VERTICAL_PADDING: f32 = 8.;

/// The width of a leading or trailing icon as Material sizes one, in dp. The room on each side of
/// it in its box counts toward the padding beside the box.
const ICON_SIZE: f32 = 24.;

/// The space between a text field's container and its supporting text, in dp.
const SUPPORTING_TOP_PADDING: f32 = 4.;

/// The height of the indicator line of a text field that is not focused, in dp.
const UNFOCUSED_INDICATOR_THICKNESS: f32 = 1.;

/// The height of the indicator line of a focused text field, in dp.
const FOCUSED_INDICATOR_THICKNESS: f32 = 2.;

/// The opacity of a disabled text field's content and indicator.
const DISABLED_OPACITY: f32 = 0.38;

/// The opacity of the primary color that selected text is on, as upstream's theme selects text.
const TEXT_SELECTION_BACKGROUND_OPACITY: f32 = 0.4;

/// [Material Design filled text field](https://m3.material.io/components/text-fields/overview).
///
/// Text fields allow users to enter text into a UI. They typically appear in forms and dialogs.
/// Filled text fields have more visual emphasis than outlined text fields, making them stand out
/// when surrounded by other content and components.
///
/// The text is the [`TextInputState`]'s, which the user and the app both change, and which tells
/// the app of each edit and submit. The field's label shows in its container in
/// [`body_large`](crate::Typography::body_large) while the field is empty and not focused, and
/// otherwise is minimized above the input, in [`body_small`](crate::Typography::body_small). It
/// moves and changes color with the theme's motion as the field takes or loses focus or text.
///
/// A text field takes up a box at least 280 dp wide and 48 dp tall. Its container fills the box's
/// width, is at least 56 dp tall and grows with the text, and its supporting text is under it.
/// The style the app gives the text field is the box's, as [the crate's docs](crate) say.
///
/// An icon is any element, centered over the input in a box 48 dp wide. A text in an icon's place
/// is in Material's icon color, and an `svg` is in its own text color, as GPUI's are.
///
/// An accessibility service reads the field as one edit box: its text, and its label and its
/// supporting text as the input's label. The supporting text of a field in error is the input's
/// error instead.
#[derive(IntoElement)]
#[must_use]
#[expect(
	clippy::struct_excessive_bools,
	reason = "upstream's isError, enabled, readOnly and singleLine, which an app sets in any combination"
)]
pub struct TextField {
	id: ElementId,
	state: Entity<TextInputState>,
	label: Option<SharedString>,
	placeholder: Option<SharedString>,
	leading_icon: Option<AnyElement>,
	trailing_icon: Option<AnyElement>,
	supporting_text: Option<SharedString>,
	error: bool,
	disabled: bool,
	read_only: bool,
	single_line: bool,
	input_type: InputType,
	ime_action: ImeAction,
	style: StyleRefinement,
}

impl fmt::Debug for TextField {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("TextField")
			.field("id", &self.id)
			.field("label", &self.label)
			.field("placeholder", &self.placeholder)
			.field("supporting_text", &self.supporting_text)
			.field("error", &self.error)
			.field("disabled", &self.disabled)
			.field("read_only", &self.read_only)
			.field("single_line", &self.single_line)
			.field("input_type", &self.input_type)
			.field("ime_action", &self.ime_action)
			.finish_non_exhaustive()
	}
}

impl TextField {
	/// A filled text field, which shows and edits the text of `state`.
	pub fn filled(id: impl Into<ElementId>, state: &Entity<TextInputState>) -> Self {
		Self {
			id: id.into(),
			state: state.clone(),
			label: None,
			placeholder: None,
			leading_icon: None,
			trailing_icon: None,
			supporting_text: None,
			error: false,
			disabled: false,
			read_only: false,
			single_line: false,
			input_type: InputType::Text,
			ime_action: ImeAction::Done,
			style: StyleRefinement::default(),
		}
	}

	/// The label to be displayed with this text field.
	pub fn label(mut self, label: impl Into<SharedString>) -> Self {
		self.label = Some(label.into());
		self
	}

	/// The placeholder to be displayed when the text field is in focus and the input text is
	/// empty, or whenever it is empty if the field has no label.
	pub fn placeholder(mut self, placeholder: impl Into<SharedString>) -> Self {
		self.placeholder = Some(placeholder.into());
		self
	}

	/// The leading icon to be displayed at the beginning of the text field container.
	pub fn leading_icon(mut self, icon: impl IntoElement) -> Self {
		self.leading_icon = Some(icon.into_any_element());
		self
	}

	/// The trailing icon to be displayed at the end of the text field container.
	pub fn trailing_icon(mut self, icon: impl IntoElement) -> Self {
		self.trailing_icon = Some(icon.into_any_element());
		self
	}

	/// The supporting text to be displayed below the text field.
	pub fn supporting_text(mut self, text: impl Into<SharedString>) -> Self {
		self.supporting_text = Some(text.into());
		self
	}

	/// Whether the text field's current value is in error. If so, the label, the indicator, the
	/// supporting text and a text in the trailing icon's place are displayed in the error color,
	/// and the supporting text is what accessibility services read as the error.
	pub fn error(mut self, error: bool) -> Self {
		self.error = error;
		self
	}

	/// Whether the text field is disabled: it does not respond to user input, and it appears
	/// visually disabled and disabled to accessibility services.
	pub fn disabled(mut self, disabled: bool) -> Self {
		self.disabled = disabled;
		self
	}

	/// Whether the text field is read-only: it cannot be modified, but a user can focus it and
	/// copy text from it. Read-only text fields are usually used to display pre-filled forms that
	/// a user cannot edit.
	pub fn read_only(mut self, read_only: bool) -> Self {
		self.read_only = read_only;
		self
	}

	/// Makes the text field a single horizontally scrolling line instead of wrapping onto
	/// multiple lines. The keyboard then shows [`ImeAction`] in place of the return key.
	pub fn single_line(mut self) -> Self {
		self.single_line = true;
		self
	}

	/// What is typed in the text field, which is [`InputType::Text`] unless this says otherwise.
	/// A change of it keeps the text, the cursor and the keyboard of a focused field.
	pub fn input_type(mut self, input_type: InputType) -> Self {
		self.input_type = input_type;
		self
	}

	/// The action key of the keyboard of a single-line text field, which is
	/// [`ImeAction::Done`] unless this says otherwise.
	pub fn ime_action(mut self, action: ImeAction) -> Self {
		self.ime_action = action;
		self
	}

	/// The field's input, `padding` inside the container, with `colors`, which shows its
	/// placeholder while `focused` if the field has a label, and tells accessibility services the
	/// field's label and supporting text, or its error.
	fn input(
		&self, padding: Edges<Pixels>, colors: &Colors, focused: bool, typography: &Typography,
	) -> TextInput {
		let hint = match &self.placeholder {
			Some(placeholder) if self.label.is_none() || focused => placeholder.clone(),
			_ => SharedString::default(),
		};
		let supporting = self.supporting_text.iter().filter(|_| !self.error);
		let read: Vec<&str> = self
			.label
			.iter()
			.chain(supporting)
			.map(SharedString::as_ref)
			.collect();
		let error = self
			.error
			.then(|| self.supporting_text.clone().unwrap_or_default());
		text_input(&self.state)
			.hint(hint)
			.hint_color(colors.placeholder)
			.input_type(self.input_type)
			.ime_action(self.ime_action)
			.read_only(self.read_only)
			.disabled(self.disabled)
			.cursor_color(colors.cursor)
			.selection_color(colors.selection)
			.when(!self.single_line, TextInput::multi_line)
			.flex_1()
			.min_w(px(0.))
			.pt(padding.top)
			.pr(padding.right)
			.pb(padding.bottom)
			.pl(padding.left)
			.text_color(colors.input)
			.type_style(typography.body_large)
			.accessibility(|a| {
				let a = a.label(read.join(", "));
				match error {
					Some(error) => a.error(error),
					None => a,
				}
			})
	}
}

impl Styled for TextField {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for TextField {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let typography = &theme.typography;
		let scheme = theme.colors.scheme(window);
		let state = self.state.read(cx);
		let focused = state.focus_handle().is_focused(window);
		let minimized = focused || !state.text().is_empty();
		let look = match (self.disabled, self.error, focused) {
			(true, ..) => Look::Disabled,
			(false, true, _) => Look::Error,
			(false, false, true) => Look::Focused,
			(false, false, false) => Look::Unfocused,
		};
		let colors = Colors::of(&scheme, look);
		let line = f32::from(typography.body_large.line_height) * window.font_scale();
		let minimized_line = f32::from(typography.body_small.line_height) * window.font_scale();
		let icon_padding = (MINIMUM_INTERACTIVE_SIZE - ICON_SIZE) / 2.;
		let beside = |icon: &Option<AnyElement>| match icon {
			Some(_) => MINIMUM_INTERACTIVE_SIZE + TEXT_FIELD_PADDING - icon_padding,
			None => TEXT_FIELD_PADDING,
		};
		let (top, bottom) = match self.label {
			Some(_) => (
				WITH_LABEL_VERTICAL_PADDING + minimized_line,
				WITH_LABEL_VERTICAL_PADDING,
			),
			None => (TEXT_FIELD_PADDING, TEXT_FIELD_PADDING),
		};
		let padding = Edges {
			top: px(top),
			right: px(beside(&self.trailing_icon)),
			bottom: px(bottom),
			left: px(beside(&self.leading_icon)),
		};
		let input = self.input(padding, &colors, focused, typography);
		let floated_middle = WITH_LABEL_VERTICAL_PADDING + minimized_line / 2.;
		let rest = if self.single_line {
			(MIN_HEIGHT.max(top + line + bottom) - line) / 2.
		} else {
			floated_middle
		};
		let rise = rest + line / 2. - floated_middle;
		let label = self.label.map(|label| {
			div()
				.absolute()
				.top(px(rest))
				.left(padding.left)
				.right(padding.right)
				.truncate()
				.text_color(colors.accent)
				.type_style(typography.body_large)
				.map(|label| shrink(label, minimized, rise, typography))
				.transition(Animated::Translate, theme.motion.fast_spatial)
				.transition(Animated::Scale, theme.motion.fast_spatial)
				.transition(Animated::TextColor, theme.motion.fast_effects)
				.accessibility(Accessibility::hidden)
				.child(label)
		});
		let container = div()
			.id(self.id)
			.relative()
			.flex()
			.min_h(px(MIN_HEIGHT))
			.rounded_t(theme.shapes.extra_small)
			.bg(scheme.surface_container_highest)
			.child(input)
			.children(
				self.leading_icon
					.map(|leading| icon_box(leading, colors.leading).left_0()),
			)
			.children(
				self.trailing_icon
					.map(|trailing| icon_box(trailing, colors.trailing).right_0()),
			)
			.children(label)
			.child(indicator(focused, look, colors.accent, &theme.motion));
		let supporting = self.supporting_text.map(|text| {
			div()
				.pt(px(SUPPORTING_TOP_PADDING))
				.px(px(TEXT_FIELD_PADDING))
				.text_color(colors.supporting)
				.type_style(typography.body_small)
				.accessibility(Accessibility::hidden)
				.child(text)
		});
		interactive_box(&self.style, MIN_WIDTH, window).child(
			div()
				.flex()
				.flex_col()
				.flex_grow()
				.min_w(px(0.))
				.child(container)
				.children(supporting),
		)
	}
}

/// The box that `icon` is centered in, as wide as the least interactive size and as tall as the
/// container, over the input's padding, so that a tap on it that the icon does not take focuses
/// the input. A text in it is in `color`.
fn icon_box(icon: AnyElement, color: Hsla) -> Div {
	div()
		.absolute()
		.top_0()
		.bottom_0()
		.flex()
		.items_center()
		.justify_center()
		.w(px(MINIMUM_INTERACTIVE_SIZE))
		.text_color(color)
		.child(icon)
}

/// The indicator line along the bottom of the container of a field that looks as `look` says,
/// thicker while it is `focused` unless it is disabled, in `color`, which moves with `motion`
/// unless the field is disabled.
fn indicator(focused: bool, look: Look, color: Hsla, motion: &MotionScheme) -> Div {
	let thickness = if focused && look != Look::Disabled {
		FOCUSED_INDICATOR_THICKNESS
	} else {
		UNFOCUSED_INDICATOR_THICKNESS
	};
	div()
		.absolute()
		.left_0()
		.right_0()
		.bottom_0()
		.h(px(thickness))
		.bg(color)
		.when(look != Look::Disabled, |indicator| {
			indicator
				.transition(Animated::Size, motion.fast_spatial)
				.transition(Animated::Background, motion.fast_effects)
		})
}

/// Draws `label`, laid out where the label of an empty field that is not focused is, smaller and
/// higher if it is `minimized`: scaled about its middle from `body_large` to `body_small`, moved
/// back by half of what its width loses, and up by `rise` dp, which puts its middle in the middle
/// of the minimized label's line.
fn shrink(label: Div, minimized: bool, rise: f32, typography: &Typography) -> Div {
	let shrunk = f32::from(typography.body_small.size) / f32::from(typography.body_large.size);
	let (scale, x, y) = if minimized {
		(shrunk, -(1. - shrunk) / 2., -rise)
	} else {
		(1., 0., 0.)
	};
	label
		.scale(scale)
		.translate_x(relative(x))
		.translate_y(px(y))
}

/// What a text field's colors follow, as upstream's colors take it: whether the field is
/// disabled, else whether it is in error, else whether it is focused.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Look {
	Disabled,
	Error,
	Focused,
	Unfocused,
}

/// The colors of a text field.
struct Colors {
	/// The color of the input text.
	input: Hsla,
	placeholder: Hsla,
	cursor: Hsla,
	/// The color behind selected text.
	selection: Hsla,
	/// The color of the label and the indicator.
	accent: Hsla,
	leading: Hsla,
	trailing: Hsla,
	supporting: Hsla,
}

impl Colors {
	/// The colors of a text field in `scheme` that looks as `look` says.
	fn of(scheme: &ColorScheme, look: Look) -> Self {
		let variant = Hsla::from(scheme.on_surface_variant);
		let primary = Hsla::from(scheme.primary);
		let error = Hsla::from(scheme.error);
		let selection = primary.alpha(TEXT_SELECTION_BACKGROUND_OPACITY);
		match look {
			Look::Disabled => {
				let content = Hsla::from(scheme.on_surface).alpha(DISABLED_OPACITY);
				Self {
					input: content,
					placeholder: content,
					cursor: primary,
					selection,
					accent: content,
					leading: content,
					trailing: content,
					supporting: content,
				}
			}
			Look::Error => Self {
				input: scheme.on_surface.into(),
				placeholder: variant,
				cursor: error,
				selection,
				accent: error,
				leading: variant,
				trailing: error,
				supporting: error,
			},
			Look::Focused | Look::Unfocused => Self {
				input: scheme.on_surface.into(),
				placeholder: variant,
				cursor: primary,
				selection,
				accent: if look == Look::Focused {
					primary
				} else {
					variant
				},
				leading: variant,
				trailing: variant,
				supporting: variant,
			},
		}
	}
}
