// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ButtonGroup.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/ButtonGroupSmallTokens.kt`.
//
// Copyright 2024 The Android Open Source Project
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

//! Material's button groups.

use std::fmt;

use gpui::native::{Bound, DrivenElement, DrivenValue, Edge, MeasuredElement};
use gpui::prelude::*;
use gpui::{App, Entity, ReadGlobal, StyleRefinement, Window, div, px};

use crate::Theme;
use crate::button::{Button, ICON_LABEL_SPACE, LEADING_SPACE, MIN_WIDTH, TRAILING_SPACE};
use crate::interactive::{interactive_box, pressed_value};

/// The space between the buttons of a group, in dp.
const BETWEEN_SPACE: f32 = 12.;

/// The fraction of its width by which a pressed button widens.
const EXPANDED_RATIO: f32 = 0.15;

/// [Material Design button group](https://m3.material.io/components/button-groups/overview).
///
/// A button group puts buttons in a row, 12 dp apart. While one of its buttons is pressed, the
/// button widens by 15% of its width and its neighbors narrow by as much, so that the group keeps
/// its width: a button at either end of the row widens into its one neighbor, and one between
/// them by half as much into each. A button widens into a neighbor by no more than the neighbor's
/// trailing space, 16 dp. It widens and narrows back with the theme's `fast_spatial`.
///
/// The group lays its buttons out itself, so it takes them with [`button`](Self::button) and
/// [`buttons`](Self::buttons) rather than as children. Each button keeps its label on one line,
/// and the group is as wide as its buttons need: one wider than its parent is not cut short.
///
/// The style that the app gives the group is its row's, and the style that it gives a button is
/// the button's box's, as [the crate's docs](crate) say. A button's box in a group is no wider than
/// the button needs.
#[derive(IntoElement, Default)]
#[must_use]
pub struct ButtonGroup {
	buttons: Vec<Button>,
	style: StyleRefinement,
}

impl fmt::Debug for ButtonGroup {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("ButtonGroup")
			.field("buttons", &self.buttons)
			.finish_non_exhaustive()
	}
}

impl ButtonGroup {
	/// A group with no buttons yet.
	pub fn new() -> Self {
		Self::default()
	}

	/// Puts `button` at the end of the group.
	pub fn button(mut self, button: Button) -> Self {
		self.buttons.push(button);
		self
	}

	/// Puts `buttons` at the end of the group, in order.
	pub fn buttons(mut self, buttons: impl IntoIterator<Item = Button>) -> Self {
		self.buttons.extend(buttons);
		self
	}
}

impl Styled for ButtonGroup {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for ButtonGroup {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let motion = Theme::global(cx).motion.fast_spatial;
		let mut presses = Vec::with_capacity(self.buttons.len());
		let mut buttons = Vec::with_capacity(self.buttons.len());
		for button in self.buttons {
			let drawn = button.drawn(window, cx);
			presses.push(pressed_value(drawn.id.clone(), motion, motion, window, cx));
			let label = window.use_keyed_state(drawn.id.clone(), cx, |_, _| LabelWidth(None));
			buttons.push((drawn, label));
		}
		let contents: Vec<Option<f32>> = buttons
			.iter()
			.map(|(drawn, label)| label.read(cx).0.map(|label| drawn.content_width(label)))
			.collect();
		let growths = growths(&contents);
		let mut row = div().flex().items_start().gap_x(px(BETWEEN_SPACE));
		row.style().refine(&self.style);
		let grouped = buttons
			.into_iter()
			.enumerate()
			.map(|(index, (drawn, label))| {
				let press = &presses[index];
				let own = growths[index];
				// The space at each side of the button's content, half of it in each of the two
				// elements that its neighbors narrow. A neighbor narrows the button by as much as it
				// widens into it, half of that at each side.
				let half = contents[index].map_or(LEADING_SPACE, side_space) / 2.;
				let before = index
					.checked_sub(1)
					.map(|before| (&presses[before], half - growths[before].after / 2.));
				let after = presses
					.get(index + 1)
					.map(|after| (after, half - growths[index + 1].before / 2.));
				let label = div()
					.id("label")
					.whitespace_nowrap()
					.on_layout(move |bounds, _, cx| {
						let width = f32::from(bounds.size.width);
						label.update(cx, |label, cx| {
							if label.0 != Some(width) {
								label.0 = Some(width);
								cx.notify();
							}
						});
					})
					.child(drawn.label);
				let content = div()
					.flex()
					.items_center()
					.gap_x(px(ICON_LABEL_SPACE))
					.when(presses.len() > 1, |content| {
						sides(content, 0., Some((press, own.before.midpoint(own.after))))
					})
					.children(drawn.icon)
					.child(label);
				let container = drawn
					.container
					.when(!drawn.disabled, |container| container.presses(press))
					.when(contents[index].is_none(), |container| {
						container.min_w(px(MIN_WIDTH))
					});
				let container = sides(container, half, before);
				let inner = sides(div().flex().items_center(), half, after);
				interactive_box(&drawn.style, 0., window)
					.child(container.child(inner.child(content)))
			});
		row.children(grouped)
	}
}

/// How wide a button's label is laid out, once the host has laid it out.
struct LabelWidth(Option<f32>);

/// How far a pressed button widens into the button before it and into the one after it, in dp.
#[derive(Debug, Clone, Copy, Default)]
struct Growth {
	before: f32,
	after: f32,
}

/// How far each button widens while it is pressed, where `contents` is how wide each button's
/// content is, or `None` where it is not known yet. A button whose content is not known yet does
/// not widen.
fn growths(contents: &[Option<f32>]) -> Vec<Growth> {
	let last = contents.len().saturating_sub(1);
	contents
		.iter()
		.enumerate()
		.map(|(index, content)| {
			let Some(content) = content else {
				return Growth::default();
			};
			let width = 2. * side_space(*content) + content;
			let growth = (EXPANDED_RATIO * width).min(TRAILING_SPACE);
			match (index == 0, index == last) {
				(true, true) => Growth::default(),
				(true, false) => Growth {
					before: 0.,
					after: growth,
				},
				(false, true) => Growth {
					before: growth,
					after: 0.,
				},
				(false, false) => {
					let growth = (EXPANDED_RATIO * width / 2.).min(TRAILING_SPACE);
					Growth {
						before: growth,
						after: growth,
					}
				}
			}
		})
		.collect()
}

/// The space at each side of a button's content `content` dp wide: its leading space, or more
/// where the button would be narrower than its least width.
fn side_space(content: f32) -> f32 {
	LEADING_SPACE.max((MIN_WIDTH - content) / 2.)
}

/// `element` with `space` dp of padding at its left and right, or, with `pressed`, a value and
/// the padding at its sides once the value is at 1, the padding that the value goes through from
/// `space` at 0.
fn sides<E: DrivenElement + Styled>(
	element: E, space: f32, pressed: Option<(&Entity<DrivenValue>, f32)>,
) -> E {
	let Some((press, pressed)) = pressed else {
		return element.px(px(space));
	};
	let stops = [(0., px(space)), (1., px(pressed))];
	element
		.bind(press, Bound::padding(Edge::Left, stops))
		.bind(press, Bound::padding(Edge::Right, stops))
}
