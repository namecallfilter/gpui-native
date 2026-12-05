// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Switch.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/SwitchTokens.kt`.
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

//! Material's switch.

use std::fmt;
use std::time::Duration;

use gpui::native::{
	AccessibleElement, Animated, Bound, CubicBezier, DrivenElement, DrivenValue, Role, StyledExt,
	Timing, TouchTargetElement, TransitionElement,
};
use gpui::prelude::*;
use gpui::{
	App, Div, ElementId, Entity, Hsla, ReadGlobal, Rgba, SharedString, StyleRefinement, Window,
	div, px, transparent_black,
};

use crate::interactive::{MINIMUM_INTERACTIVE_SIZE, interactive_box};
use crate::{ColorScheme, Theme, state};

/// The width of a switch's track, in dp.
const TRACK_WIDTH: f32 = 52.;

/// The height of a switch's track, in dp.
const TRACK_HEIGHT: f32 = 32.;

/// The width of the outline of a switch's track, in dp.
const TRACK_OUTLINE_WIDTH: f32 = 2.;

/// The size of a checked switch's thumb, in dp.
const SELECTED_HANDLE_WIDTH: f32 = 24.;

/// The size of an unchecked switch's thumb, in dp.
const UNSELECTED_HANDLE_WIDTH: f32 = 16.;

/// The size of a pressed switch's thumb, in dp.
const PRESSED_HANDLE_WIDTH: f32 = 28.;

/// The size of the circle around a switch's thumb that shows it is pressed, in dp.
const STATE_LAYER_SIZE: f32 = 40.;

/// The opacity of a disabled switch's track and of an unchecked one's outline.
const DISABLED_TRACK_OPACITY: f32 = 0.12;

/// The opacity of a disabled unchecked switch's thumb.
const DISABLED_UNSELECTED_HANDLE_OPACITY: f32 = 0.38;

/// [Material Design switch](https://m3.material.io/components/switch).
///
/// Switches toggle the state of a single item on or off.
///
/// A switch with [`Switch::on_change`] takes up a box at least 48 dp tall, with its track, 52 by
/// 32 dp, in the middle, and takes touches in the 48 dp around the track's middle. The style the
/// app gives the switch is the box's, as [the crate's docs](crate) say. While it is pressed, its
/// thumb grows to 28 dp across in a circle 40 dp across of the pressed color. A switch without it
/// is only drawn, and the style the app gives it is its own, with the track in its middle.
///
/// An accessibility service is told a switch with [`Switch::on_change`] is a switch, whether it is
/// checked and disabled, and its label.
#[derive(IntoElement)]
#[must_use]
pub struct Switch {
	id: ElementId,
	label: SharedString,
	checked: bool,
	on_change: Option<ChangeHandler>,
	disabled: bool,
	style: StyleRefinement,
}

type ChangeHandler = Box<dyn Fn(&bool, &mut Window, &mut App)>;

impl fmt::Debug for Switch {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("Switch")
			.field("id", &self.id)
			.field("label", &self.label)
			.field("checked", &self.checked)
			.field("disabled", &self.disabled)
			.finish_non_exhaustive()
	}
}

impl Switch {
	/// A switch checked if `checked` is, which accessibility services read as `label` once it is
	/// given [`Switch::on_change`]. It keeps how far it is pressed with
	/// [`Window::use_keyed_state`] by its `id`.
	pub fn new(id: impl Into<ElementId>, label: impl Into<SharedString>, checked: bool) -> Self {
		Self {
			id: id.into(),
			label: label.into(),
			checked,
			on_change: None,
			disabled: false,
			style: StyleRefinement::default(),
		}
	}

	/// Called with the state that the switch is to have when it is clicked. Without it, the switch
	/// is only drawn: it takes no touches and tells accessibility services nothing, as where
	/// something else around it, such as a toggleable list item, takes its input and tells it its
	/// state.
	pub fn on_change(mut self, handler: impl Fn(&bool, &mut Window, &mut App) + 'static) -> Self {
		self.on_change = Some(Box::new(handler));
		self
	}

	/// Whether the switch is disabled: it takes no touches, looks so and is told so to
	/// accessibility services.
	pub fn disabled(mut self, disabled: bool) -> Self {
		self.disabled = disabled;
		self
	}

	fn colors(&self, scheme: &ColorScheme) -> Colors {
		let over_surface = |color: Rgba, opacity: f32| {
			Hsla::from(scheme.surface.blend(Rgba {
				a: opacity,
				..color
			}))
		};
		match (self.checked, self.disabled) {
			(true, false) => Colors {
				track: scheme.primary.into(),
				outline: transparent_black(),
				thumb: scheme.on_primary.into(),
			},
			(false, false) => Colors {
				track: scheme.surface_container_highest.into(),
				outline: scheme.outline.into(),
				thumb: scheme.outline.into(),
			},
			(true, true) => Colors {
				track: over_surface(scheme.on_surface, DISABLED_TRACK_OPACITY),
				outline: transparent_black(),
				thumb: scheme.surface.into(),
			},
			(false, true) => Colors {
				track: over_surface(scheme.surface_container_highest, DISABLED_TRACK_OPACITY),
				outline: over_surface(scheme.on_surface, DISABLED_TRACK_OPACITY),
				thumb: over_surface(scheme.on_surface, DISABLED_UNSELECTED_HANDLE_OPACITY),
			},
		}
	}
}

impl Styled for Switch {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for Switch {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let colors = self.colors(&scheme);
		let motion = theme.motion.fast_spatial;
		let handle = if self.checked {
			SELECTED_HANDLE_WIDTH
		} else {
			UNSELECTED_HANDLE_WIDTH
		};
		// The thumb's middle is as far from the track's start as from its top.
		let around = (TRACK_HEIGHT - STATE_LAYER_SIZE) / 2.;
		let thumb = div()
			.absolute()
			.left(px(around))
			.top(px(around))
			.size(px(STATE_LAYER_SIZE))
			.flex()
			.items_center()
			.justify_center()
			.translate_x(px(if self.checked {
				TRACK_WIDTH - TRACK_HEIGHT
			} else {
				0.
			}))
			.transition(Animated::Translate, motion)
			.child(
				div()
					.flex_none()
					.size(px(handle))
					.rounded_full()
					.bg(colors.thumb)
					.transition(Animated::Size, motion),
			);
		// The host cuts what a rounded node shows to its corners, so the circle around the thumb,
		// which reaches past the track, is beside the track rather than in it.
		let track = div()
			.size_full()
			.rounded_full()
			.bg(colors.track)
			.border(px(TRACK_OUTLINE_WIDTH))
			.border_color(colors.outline);
		let container = div()
			.flex_none()
			.w(px(TRACK_WIDTH))
			.h(px(TRACK_HEIGHT))
			.child(track);
		let Some(on_change) = self.on_change else {
			let mut drawn = div().flex().items_center().justify_center();
			drawn.style().refine(&self.style);
			return drawn.child(container.child(thumb)).into_any_element();
		};
		let container = container
			.id(self.id.clone())
			.touch_target(px(MINIMUM_INTERACTIVE_SIZE))
			.accessibility(|a| {
				a.role(Role::Switch)
					.label(self.label)
					.checked(self.checked)
					.disabled(self.disabled)
			});
		let container = if self.disabled {
			container.child(thumb)
		} else {
			// Upstream's thumb takes its pressed size at once and leaves it with its motion.
			let press = window
				.use_keyed_state(self.id, cx, |_, cx| {
					Press(cx.new(|cx| {
						DrivenValue::pressed(
							Timing::tween(Duration::ZERO, CubicBezier::LINEAR),
							motion,
							cx,
						)
					}))
				})
				.read(cx)
				.0
				.clone();
			let toggled = !self.checked;
			container
				.presses(&press)
				.on_click(move |_, window, cx| on_change(&toggled, window, cx))
				.child(pressed(
					thumb,
					&press,
					colors.thumb,
					state::ripple(scheme.on_surface.into()),
				))
		};
		interactive_box(&self.style, TRACK_WIDTH, window)
			.justify_center()
			.child(container)
			.into_any_element()
	}
}

/// The colors of a switch's track, of its outline and of its thumb.
struct Colors {
	track: Hsla,
	outline: Hsla,
	thumb: Hsla,
}

/// How far a switch is pressed, from 0 to 1.
///
/// It is kept in a state of its own, which never notifies: a state is observed, and while the app
/// observes a value the host tells it of each frame of the value.
struct Press(Entity<DrivenValue>);

/// `thumb`, the circle around a switch's thumb, with a thumb of the pressed size in `color` that
/// `press` grows from nothing over it, and a layer over both in `layer` that `press` fades in.
fn pressed(thumb: Div, press: &Entity<DrivenValue>, color: Hsla, layer: Hsla) -> Div {
	let inset = (STATE_LAYER_SIZE - PRESSED_HANDLE_WIDTH) / 2.;
	thumb
		.child(
			div()
				.absolute()
				.left(px(inset))
				.top(px(inset))
				.size(px(PRESSED_HANDLE_WIDTH))
				.rounded_full()
				.bg(color)
				.bind(press, Bound::scale_x([(0., 0.), (1., 1.)]))
				.bind(press, Bound::scale_y([(0., 0.), (1., 1.)])),
		)
		.child(
			div()
				.absolute()
				.left_0()
				.top_0()
				.size(px(STATE_LAYER_SIZE))
				.rounded_full()
				.bind(
					press,
					Bound::background([(0., transparent_black()), (1., layer)]),
				),
		)
}
