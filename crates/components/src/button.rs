// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Button.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Surface.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ToggleButton.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ButtonSmallTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ElevatedButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ElevationTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/FilledTonalButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/OutlinedButtonTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/TextButtonTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/TonalButtonTokens.kt`.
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

//! Material's buttons.

use std::fmt;

use gpui::native::{
	AccessibleElement, Animated, RippleElement, Role, StyledExt, TouchTargetElement,
	TransitionElement, WindowExt,
};
use gpui::prelude::*;
use gpui::{
	App, ClickEvent, Div, ElementId, Hsla, Pixels, ReadGlobal, Rgba, SharedString, Stateful,
	StyleRefinement, Svg, Window, div, px, transparent_black,
};

use crate::interactive::{MINIMUM_INTERACTIVE_SIZE, interactive_box};
use crate::{ColorScheme, Theme, TypeStyle, TypeStyleExt, state};

/// The height of a button's container, in dp.
const CONTAINER_HEIGHT: f32 = 40.;

/// The least width of a button, in dp.
pub(crate) const MIN_WIDTH: f32 = 58.;

/// The space between a button's container and its content at the start, in dp.
pub(crate) const LEADING_SPACE: f32 = 16.;

/// The space between a button's container and its content at the end, in dp.
pub(crate) const TRAILING_SPACE: f32 = 16.;

/// The space between a button's container and its content at the top and the bottom, in dp.
const VERTICAL_PADDING: f32 = 10.;

/// The size of a button's icon, in dp.
const ICON_SIZE: f32 = 20.;

/// The space between a button's icon and its label, in dp.
pub(crate) const ICON_LABEL_SPACE: f32 = 8.;

/// The width of an outlined button's outline, in dp.
const OUTLINED_OUTLINE_WIDTH: f32 = 1.;

/// The opacity of a disabled button's content.
const DISABLED_CONTENT_OPACITY: f32 = 0.38;

/// How far an elevated button's container is above its parent, in dp, while it is enabled.
const ELEVATED_CONTAINER_ELEVATION: f32 = 1.;

/// The opacity of a disabled elevated button's container.
const ELEVATED_DISABLED_CONTAINER_OPACITY: f32 = 0.1;

/// The opacity of a disabled filled button's container.
const FILLED_DISABLED_CONTAINER_OPACITY: f32 = 0.1;

/// The opacity of a disabled filled tonal button's container.
const TONAL_DISABLED_CONTAINER_OPACITY: f32 = 0.12;

/// The opacity of a disabled outlined button's outline.
const OUTLINED_DISABLED_OUTLINE_OPACITY: f32 = 0.1;

/// The opacity of a disabled tonal toggle button's container.
const TONAL_TOGGLE_DISABLED_CONTAINER_OPACITY: f32 = 0.1;

/// The opacity of a disabled outlined toggle button's container.
const OUTLINED_TOGGLE_DISABLED_CONTAINER_OPACITY: f32 = 0.1;

/// [Material Design button](https://m3.material.io/components/buttons/overview).
///
/// Buttons help people initiate actions, from sending an email, to sharing a document, to liking
/// a post. A button's corners square while it is pressed.
///
/// Choose the best button for an action based on the amount of emphasis it needs. The more
/// important an action is, the higher emphasis its button should be.
/// - See [`Button::filled`] for a high-emphasis button without a shadow.
/// - See [`Button::elevated`] for a [`Button::tonal`] with a shadow.
/// - See [`Button::tonal`] for a middle ground between [`Button::outlined`] and
///   [`Button::filled`].
/// - See [`Button::outlined`] for a medium-emphasis button with a border.
/// - See [`Button::text`] for a low-emphasis button with no border.
///
/// A button takes up a box at least 58 dp wide and 48 dp tall. Its container, at least 40 dp
/// tall, is centered in the box and fills its width, and takes touches in the 48 dp of the box's
/// height around it. The style the app gives the button is the box's, as [the crate's docs](crate)
/// say. Its label wraps where the box is narrower than the button, and the container grows to hold
/// its lines.
///
/// An accessibility service is told the button is a button, and reads its label.
#[derive(IntoElement)]
#[must_use]
pub struct Button {
	id: ElementId,
	kind: Kind,
	label: SharedString,
	icon: Option<Svg>,
	on_click: Option<ClickHandler>,
	disabled: bool,
	style: StyleRefinement,
}

type ClickHandler = Box<dyn Fn(&ClickEvent, &mut Window, &mut App)>;

impl fmt::Debug for Button {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("Button")
			.field("id", &self.id)
			.field("kind", &self.kind)
			.field("label", &self.label)
			.field("disabled", &self.disabled)
			.finish_non_exhaustive()
	}
}

/// What kind of button a [`Button`] is: a plain button, or a toggle button, checked or not.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Kind {
	Button(Variant),
	Toggle(Toggle),
}

/// A toggle button's kind, and whether it is checked.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
struct Toggle {
	variant: ToggleVariant,
	checked: bool,
}

/// What kind of plain button a [`Button`] is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Variant {
	Elevated,
	Filled,
	Tonal,
	Outlined,
	Text,
}

/// What kind of toggle button a [`ToggleButton`](crate::ToggleButton) is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub(crate) enum ToggleVariant {
	Elevated,
	Filled,
	Tonal,
	Outlined,
}

impl Button {
	/// An elevated button, which shows `label`.
	///
	/// Elevated buttons are high-emphasis buttons that are essentially filled tonal buttons with a
	/// shadow. To prevent shadow creep, only use them when absolutely necessary, such as when the
	/// button requires visual separation from patterned container.
	pub fn elevated(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Kind::Button(Variant::Elevated), label)
	}

	/// A filled button, which shows `label`.
	///
	/// Filled buttons are high-emphasis buttons. Filled buttons have the most visual impact after
	/// the floating action button, and should be used for important, final actions that complete
	/// a flow, like "Save", "Join now", or "Confirm".
	pub fn filled(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Kind::Button(Variant::Filled), label)
	}

	/// A filled tonal button, which shows `label`.
	///
	/// Filled tonal buttons are medium-emphasis buttons that is an alternative middle ground
	/// between default filled buttons and outlined buttons. They can be used in contexts where
	/// lower-priority button requires slightly more emphasis than an outline would give, such as
	/// "Next" in an onboarding flow. Tonal buttons use the secondary color mapping.
	pub fn tonal(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Kind::Button(Variant::Tonal), label)
	}

	/// An outlined button, which shows `label`.
	///
	/// Outlined buttons are medium-emphasis buttons. They contain actions that are important, but
	/// are not the primary action in an app. Outlined buttons pair well with filled buttons to
	/// indicate an alternative, secondary action.
	pub fn outlined(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Kind::Button(Variant::Outlined), label)
	}

	/// A text button, which shows `label`.
	///
	/// Text buttons are typically used for less-pronounced actions, including those located in
	/// dialogs and cards. In cards, text buttons help maintain an emphasis on card content. Text
	/// buttons are used for the lowest priority actions, especially when presenting multiple
	/// options.
	pub fn text(id: impl Into<ElementId>, label: impl Into<SharedString>) -> Self {
		Self::new(id, Kind::Button(Variant::Text), label)
	}

	/// A toggle button of `variant`, which shows `label` and is `checked` or not.
	pub(crate) fn toggle(
		id: impl Into<ElementId>, variant: ToggleVariant, label: impl Into<SharedString>,
		checked: bool,
	) -> Self {
		Self::new(id, Kind::Toggle(Toggle { variant, checked }), label)
	}

	fn new(id: impl Into<ElementId>, kind: Kind, label: impl Into<SharedString>) -> Self {
		Self {
			id: id.into(),
			kind,
			label: label.into(),
			icon: None,
			on_click: None,
			disabled: false,
			style: StyleRefinement::default(),
		}
	}

	/// Shows `icon` before the label, at the button's icon size and in the color of its content.
	pub fn icon(mut self, icon: Svg) -> Self {
		self.icon = Some(icon);
		self
	}

	/// Called when this button is clicked.
	pub fn on_click(
		mut self, handler: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		self.on_click = Some(Box::new(handler));
		self
	}

	/// Whether this button does nothing for now. A disabled button does not respond to user
	/// input, and it appears visually disabled and disabled to accessibility services.
	pub fn disabled(mut self, disabled: bool) -> Self {
		self.disabled = disabled;
		self
	}

	/// A button of this one's kind with the id `id` and no label, disabled where this one is, for a
	/// split button's trailing button.
	pub(crate) fn alike(&self, id: impl Into<ElementId>) -> Self {
		Self::new(id, self.kind, "").disabled(self.disabled)
	}

	/// Whether this button is a toggle button that is checked.
	pub(crate) fn is_checked(&self) -> bool {
		matches!(self.kind, Kind::Toggle(Toggle { checked: true, .. }))
	}

	/// What this button draws.
	pub(crate) fn drawn(self, window: &mut Window, cx: &mut App) -> Drawn {
		let theme = Theme::global(cx);
		let colors = self
			.kind
			.colors(&theme.colors.scheme(window), self.disabled);
		let full_corner = full_corner(theme.typography.label_large, window.font_scale());
		let (corner, motion) = match self.kind {
			Kind::Button(_) => (full_corner, theme.motion.default_effects),
			Kind::Toggle(Toggle { checked, .. }) => {
				let corner = if checked {
					theme.shapes.medium
				} else {
					full_corner
				};
				(corner, theme.motion.fast_spatial)
			}
		};
		let toggle = matches!(self.kind, Kind::Toggle(_));
		let container = div()
			.id(self.id.clone())
			.flex()
			.flex_grow()
			.min_w(px(0.))
			.items_center()
			.justify_center()
			.gap_x(px(ICON_LABEL_SPACE))
			.min_h(px(CONTAINER_HEIGHT))
			.py(px(VERTICAL_PADDING))
			.rounded(corner)
			.bg(colors.container)
			.elevation(px(self.kind.elevation(self.disabled)))
			.when_some(colors.outline, |container, outline| {
				container
					.border(px(OUTLINED_OUTLINE_WIDTH))
					.border_color(outline)
			})
			.text_color(colors.content)
			.type_style(theme.typography.label_large)
			.touch_target(px(MINIMUM_INTERACTIVE_SIZE))
			.accessibility(|a| {
				match self.kind {
					Kind::Button(_) => a.role(Role::Button),
					Kind::Toggle(Toggle { checked, .. }) => a.role(Role::Checkbox).checked(checked),
				}
				.disabled(self.disabled)
			})
			.when(toggle || !self.disabled, |container| {
				container.transition(Animated::CornerRadii, motion)
			})
			.when(toggle && colors.outline.is_some(), |container| {
				container.transition(Animated::BorderColor, theme.motion.default_effects)
			})
			.when(!self.disabled, |container| {
				container
					.ripple(state::ripple(colors.content))
					.active(|style| style.rounded(theme.shapes.small))
					.when_some(self.on_click, |container, on_click| {
						container.on_click(on_click)
					})
			});
		let icon = self.icon.map(|icon| {
			icon.flex_none()
				.size(px(ICON_SIZE))
				.text_color(colors.content)
		});
		Drawn {
			id: self.id,
			container,
			icon,
			label: self.label,
			style: self.style,
			disabled: self.disabled,
			colors,
			full_corner,
			least_width: match self.kind {
				Kind::Button(_) => MIN_WIDTH,
				Kind::Toggle(_) => MINIMUM_INTERACTIVE_SIZE,
			},
		}
	}
}

impl Styled for Button {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for Button {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		self.drawn(window, cx).boxed(window)
	}
}

/// What a button draws, for a button group or a split button to lay out.
pub(crate) struct Drawn {
	/// The button's id, which is its container's.
	pub(crate) id: ElementId,
	/// The button's container, with no padding at its sides and nothing in it.
	pub(crate) container: Stateful<Div>,
	/// The button's icon, at its size and in the color of its content.
	pub(crate) icon: Option<Svg>,
	pub(crate) label: SharedString,
	/// The style that the app gives the button.
	pub(crate) style: StyleRefinement,
	pub(crate) disabled: bool,
	pub(crate) colors: Colors,
	/// The radius of full corners, as a button's ends have while its label is one line.
	pub(crate) full_corner: Pixels,
	/// The least width of the button's box, in dp: a plain button's least width, or a touch
	/// target's for a toggle button.
	pub(crate) least_width: f32,
}

impl Drawn {
	/// The button laid out as a button alone is: its icon and label in its container, which is in its
	/// box.
	pub(crate) fn boxed(self, window: &Window) -> Div {
		let container = self
			.container
			.pl(px(LEADING_SPACE))
			.pr(px(TRAILING_SPACE))
			.children(self.icon)
			.child(div().min_w(px(0.)).child(self.label));
		interactive_box(&self.style, self.least_width, window).child(container)
	}

	/// The space at each side between the button's outline and its content where its label is
	/// `label` dp wide: its leading space, or more where the button would be narrower than its
	/// least width.
	pub(crate) fn side_space(&self, label: f32) -> f32 {
		LEADING_SPACE.max((MIN_WIDTH - self.content_width(label)) / 2. - self.outline())
	}

	/// How wide the button is where its label is `label` dp wide.
	pub(crate) fn width(&self, label: f32) -> f32 {
		self.content_width(label) + 2. * (self.side_space(label) + self.outline())
	}

	/// The width of the button's outline, or 0 where it has none, in dp.
	fn outline(&self) -> f32 {
		self.colors.outline.map_or(0., |_| OUTLINED_OUTLINE_WIDTH)
	}

	/// How wide the button's icon and label are where its label is `label` dp wide.
	fn content_width(&self, label: f32) -> f32 {
		let icon = if self.icon.is_some() {
			ICON_SIZE + ICON_LABEL_SPACE
		} else {
			0.
		};
		icon + label
	}
}

/// The radius of the full corners of a container whose label is one line of `label`: half the
/// container's height, which is more than [`CONTAINER_HEIGHT`] where the font scale makes the line
/// taller than the container leaves room for.
fn full_corner(label: TypeStyle, font_scale: f32) -> Pixels {
	let line = f32::from(label.line_height) * font_scale;
	px((2. * VERTICAL_PADDING + line).max(CONTAINER_HEIGHT) / 2.)
}

/// The colors of a button.
pub(crate) struct Colors {
	pub(crate) container: Hsla,
	pub(crate) content: Hsla,
	pub(crate) outline: Option<Hsla>,
}

impl Kind {
	/// The colors of a button of this kind in `scheme`, disabled or not.
	fn colors(self, scheme: &ColorScheme, disabled: bool) -> Colors {
		match self {
			Self::Button(variant) => variant.colors(scheme, disabled),
			Self::Toggle(toggle) => toggle.colors(scheme, disabled),
		}
	}

	/// How far the container of a button of this kind is above its parent, in dp, disabled or not.
	fn elevation(self, disabled: bool) -> f32 {
		let elevated = matches!(
			self,
			Self::Button(Variant::Elevated)
				| Self::Toggle(Toggle {
					variant: ToggleVariant::Elevated,
					..
				})
		);
		if elevated && !disabled {
			ELEVATED_CONTAINER_ELEVATION
		} else {
			0.
		}
	}
}

impl Variant {
	/// The colors of a button of this kind in `scheme`, disabled or not.
	fn colors(self, scheme: &ColorScheme, disabled: bool) -> Colors {
		let disabled_content = |color: Rgba| Hsla::from(color).alpha(DISABLED_CONTENT_OPACITY);
		match (self, disabled) {
			(Self::Elevated, false) => Colors {
				container: scheme.surface_container_low.into(),
				content: scheme.primary.into(),
				outline: None,
			},
			(Self::Elevated, true) => Colors {
				container: Hsla::from(scheme.on_surface).alpha(ELEVATED_DISABLED_CONTAINER_OPACITY),
				content: disabled_content(scheme.on_surface_variant),
				outline: None,
			},
			(Self::Filled, false) => Colors {
				container: scheme.primary.into(),
				content: scheme.on_primary.into(),
				outline: None,
			},
			(Self::Filled, true) => Colors {
				container: Hsla::from(scheme.on_surface).alpha(FILLED_DISABLED_CONTAINER_OPACITY),
				content: disabled_content(scheme.on_surface_variant),
				outline: None,
			},
			(Self::Tonal, false) => Colors {
				container: scheme.secondary_container.into(),
				content: scheme.on_secondary_container.into(),
				outline: None,
			},
			(Self::Tonal, true) => Colors {
				container: Hsla::from(scheme.on_surface).alpha(TONAL_DISABLED_CONTAINER_OPACITY),
				content: disabled_content(scheme.on_surface),
				outline: None,
			},
			(Self::Outlined, false) => Colors {
				container: transparent_black(),
				content: scheme.on_surface_variant.into(),
				outline: Some(scheme.outline_variant.into()),
			},
			(Self::Outlined, true) => Colors {
				container: transparent_black(),
				content: disabled_content(scheme.on_surface_variant),
				outline: Some(
					Hsla::from(scheme.outline_variant).alpha(OUTLINED_DISABLED_OUTLINE_OPACITY),
				),
			},
			(Self::Text, false) => Colors {
				container: transparent_black(),
				content: scheme.primary.into(),
				outline: None,
			},
			(Self::Text, true) => Colors {
				container: transparent_black(),
				content: disabled_content(scheme.on_surface_variant),
				outline: None,
			},
		}
	}
}

impl Toggle {
	/// The colors of this toggle button in `scheme`, disabled or not.
	///
	/// A checked outlined toggle button keeps its outline, transparent, so that it keeps its size.
	fn colors(self, scheme: &ColorScheme, disabled: bool) -> Colors {
		let Self { variant, checked } = self;
		let color = Hsla::from;
		let colors = |container: Hsla, content: Hsla| Colors {
			container,
			content,
			outline: None,
		};
		if disabled {
			let content = color(scheme.on_surface_variant).alpha(DISABLED_CONTENT_OPACITY);
			let on_surface = |opacity: f32| color(scheme.on_surface).alpha(opacity);
			return match variant {
				ToggleVariant::Elevated => {
					colors(on_surface(ELEVATED_DISABLED_CONTAINER_OPACITY), content)
				}
				ToggleVariant::Filled => {
					colors(on_surface(FILLED_DISABLED_CONTAINER_OPACITY), content)
				}
				ToggleVariant::Tonal => {
					colors(on_surface(TONAL_TOGGLE_DISABLED_CONTAINER_OPACITY), content)
				}
				ToggleVariant::Outlined => {
					let outline_variant =
						|opacity: f32| color(scheme.outline_variant).alpha(opacity);
					Colors {
						outline: Some(if checked {
							transparent_black()
						} else {
							outline_variant(OUTLINED_DISABLED_OUTLINE_OPACITY)
						}),
						..colors(
							outline_variant(OUTLINED_TOGGLE_DISABLED_CONTAINER_OPACITY),
							content,
						)
					}
				}
			};
		}
		match (variant, checked) {
			(ToggleVariant::Elevated | ToggleVariant::Filled, true) => {
				colors(color(scheme.primary), color(scheme.on_primary))
			}
			(ToggleVariant::Elevated, false) => {
				colors(color(scheme.surface_container_low), color(scheme.primary))
			}
			(ToggleVariant::Filled, false) => colors(
				color(scheme.surface_container),
				color(scheme.on_surface_variant),
			),
			(ToggleVariant::Tonal, true) => {
				colors(color(scheme.secondary), color(scheme.on_secondary))
			}
			(ToggleVariant::Tonal, false) => colors(
				color(scheme.secondary_container),
				color(scheme.on_secondary_container),
			),
			(ToggleVariant::Outlined, true) => Colors {
				outline: Some(transparent_black()),
				..colors(
					color(scheme.inverse_surface),
					color(scheme.inverse_on_surface),
				)
			},
			(ToggleVariant::Outlined, false) => Colors {
				outline: Some(color(scheme.outline_variant)),
				..colors(transparent_black(), color(scheme.on_surface_variant))
			},
		}
	}
}
