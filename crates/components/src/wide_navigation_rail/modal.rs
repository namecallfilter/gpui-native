// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/WideNavigationRail.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/WideNavigationRailState.kt`, `compose/material3/material3/src/androidMain/kotlin/androidx/compose/material3/WideNavigationRail.android.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/NavigationRailExpandedTokens.kt`.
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

//! Material's modal wide navigation rail.

use std::rc::Rc;
use std::{fmt, mem};

use gpui::native::{
	Accessibility, AccessibleElement, Animated, BackHandlingElement, Bound, Drag, DragEnded,
	DrivenElement, DrivenValue, MeasuredElement, Timing, TransitionElement, overlay,
};
use gpui::prelude::*;
use gpui::{
	App, Axis, Bounds, Div, ElementId, Entity, Hsla, Pixels, ReadGlobal, SharedString, Size,
	Stateful, StyleRefinement, Subscription, Window, div, relative,
};

use super::{Expansion, VerticalArrangement, WideNavigationRail, WideNavigationRailItem};
use crate::bottom_sheet::{BACK_SETTLE_DAMPING_RATIO, BACK_SETTLE_STIFFNESS, eased_stops};
use crate::dialog::{DismissHandler, SCRIM_OPACITY};
use crate::{DismissRequest, Theme};

/// How fast a finger flings a rail that hides on collapse on to where it is going, in dp a second:
/// `AnchoredDraggableMinFlingVelocity`.
const VELOCITY_THRESHOLD: f32 = 125.;

/// How much wider or narrower a rail is drawn at the end of a back gesture, in dp, or all of it
/// where it is no wider: `PredictiveBackMaxScaleXDistance`.
const PREDICTIVE_BACK_MAX_SCALE_X_DISTANCE: f32 = 24.;

/// How much shorter a rail is drawn at the end of a back gesture, in dp, or all of it where it is
/// no taller: `PredictiveBackMaxScaleYDistance`.
const PREDICTIVE_BACK_MAX_SCALE_Y_DISTANCE: f32 = 48.;

/// [Material Design modal wide navigation rail](https://m3.material.io/components/navigation-rail/overview).
///
/// Wide navigation rails provide access to primary destinations in apps when using tablet and
/// desktop screens.
///
/// The modal wide navigation rail should be used to display multiple
/// [`WideNavigationRailItem`]s, each representing a singular app destination, and, optionally, a
/// header containing a menu button, a floating action button, and/or a logo. Each destination is
/// typically represented by an icon and a text label.
///
/// The modal rail when collapsed behaves like a collapsed [`WideNavigationRail`], in the layout.
/// When the app expands it, it expands over the window's content from the collapsed rail, in a
/// layer of its own over a scrim that dims the content, and takes all input. It doesn't affect the
/// layout: the collapsed rail stays where it is, without its items. The expanded rail is on the
/// theme's surface container color, with the theme's large corners, and moves as a
/// [`WideNavigationRail`] does. When the app collapses it, it collapses back into the layout's
/// rail, and leaves its layer once it has.
///
/// A rail that [hides on collapse](Self::hide_on_collapse) has nothing in the layout, and slides
/// in from off the window's left edge, expanded, as the app expands it, and out again as the app
/// collapses it, with the theme's `default_spatial`. A finger drags it toward that edge, and it
/// settles hidden or shown as Compose's anchored drags settle, by the way the finger flings it
/// at 125 dp a second or faster, and else by which is nearer.
///
/// The rail does not collapse itself. It asks the app to collapse it, which the app does by
/// rendering it collapsed: on a tap on the scrim, on back, and when a drag leaves a rail that
/// hides on collapse hidden. Android's predictive back gesture scales the expanded rail toward its
/// edge as it moves, and a rail that the app keeps expanded after it asked goes back to where it
/// was.
///
/// Accessibility services see only the expanded rail and the scrim while the rail is expanded,
/// and are told the rail is a pane titled as the app gives it with
/// [`pane_title`](Self::pane_title). They read the scrim as the app labels it with
/// [`scrim_label`](Self::scrim_label), and can click it then.
#[derive(IntoElement)]
#[must_use]
pub struct ModalWideNavigationRail {
	rail: WideNavigationRail,
	on_collapse_request: DismissHandler,
	hide_on_collapse: bool,
	expanded_header_top_padding: Option<Pixels>,
	pane_title: Option<SharedString>,
	scrim_label: Option<SharedString>,
}

impl fmt::Debug for ModalWideNavigationRail {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("ModalWideNavigationRail")
			.field("rail", &self.rail)
			.field("hide_on_collapse", &self.hide_on_collapse)
			.field(
				"expanded_header_top_padding",
				&self.expanded_header_top_padding,
			)
			.field("pane_title", &self.pane_title)
			.field("scrim_label", &self.scrim_label)
			.finish_non_exhaustive()
	}
}

impl ModalWideNavigationRail {
	/// A collapsed rail with no header and no items, which calls `on_collapse_request` when the
	/// user asks to collapse it: with a tap on the scrim, back, or a drag that leaves a rail that
	/// hides on collapse hidden.
	pub fn new(
		id: impl Into<ElementId>,
		on_collapse_request: impl Fn(&DismissRequest, &mut Window, &mut App) + 'static,
	) -> Self {
		Self {
			rail: WideNavigationRail::new(id),
			on_collapse_request: Rc::new(on_collapse_request),
			hide_on_collapse: false,
			expanded_header_top_padding: None,
			pane_title: None,
			scrim_label: None,
		}
	}

	/// Whether the rail is expanded.
	pub fn expanded(mut self, expanded: bool) -> Self {
		self.rail.expanded = expanded;
		self
	}

	/// Whether this wide navigation rail should slide offscreen when it collapses and be hidden,
	/// or stay on screen as a collapsed wide navigation rail (default).
	pub fn hide_on_collapse(mut self, hide_on_collapse: bool) -> Self {
		self.hide_on_collapse = hide_on_collapse;
		self
	}

	/// Shows `header` at the top of the rail, above its items, such as a menu button, a floating
	/// action button or a logo.
	pub fn header(mut self, header: impl IntoElement) -> Self {
		self.rail.header = Some(header.into_any_element());
		self
	}

	/// Moves the header of the expanded rail `padding` further down. It's usually needed in order
	/// to align the content of the rail between the collapsed and expanded animation.
	pub fn expanded_header_top_padding(mut self, padding: Pixels) -> Self {
		self.expanded_header_top_padding = Some(padding);
		self
	}

	/// Where the items are in the height they have.
	pub fn arrangement(mut self, arrangement: VerticalArrangement) -> Self {
		self.rail.arrangement = arrangement;
		self
	}

	/// Puts `item` at the end of the rail.
	pub fn item(mut self, item: WideNavigationRailItem) -> Self {
		self.rail.items.push(item);
		self
	}

	/// Puts `items` at the end of the rail, in order.
	pub fn items(mut self, items: impl IntoIterator<Item = WideNavigationRailItem>) -> Self {
		self.rail.items.extend(items);
		self
	}

	/// The title of the pane that accessibility services are told the expanded rail is. A rail
	/// without one is no pane. An empty pane title is none.
	pub fn pane_title(mut self, pane_title: impl Into<SharedString>) -> Self {
		self.pane_title = Some(pane_title.into());
		self
	}

	/// What accessibility services read the scrim as, which they can then click to ask for the
	/// rail to be collapsed. A scrim without a label is hidden from them.
	pub fn scrim_label(mut self, label: impl Into<SharedString>) -> Self {
		self.scrim_label = Some(label.into());
		self
	}
}

impl RenderOnce for ModalWideNavigationRail {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let Self {
			rail,
			on_collapse_request,
			hide_on_collapse,
			expanded_header_top_padding,
			pane_title,
			scrim_label,
		} = self;
		let WideNavigationRail {
			id,
			expanded,
			mut header,
			arrangement,
			mut items,
			..
		} = rail;
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let motion = theme.motion;
		let corner = theme.shapes.large;
		let modal = window.use_keyed_state(id.clone(), cx, Modal::new);
		let shown = modal.update(cx, |modal, cx| modal.ready(expanded, cx));
		let (expansion, back, size) = {
			let modal = modal.read(cx);
			(modal.expansion.clone(), modal.back.clone(), modal.size)
		};
		if hide_on_collapse {
			expansion.update(cx, |expansion, cx| {
				expansion.go_to(expanded, motion.default_spatial, cx);
			});
		}
		let rail = |expanded, header, items| WideNavigationRail {
			id: id.clone(),
			expanded,
			header,
			arrangement,
			items,
			style: StyleRefinement::default(),
		};
		// The rail's content is in the layer while the rail is there, and in the layout otherwise,
		// whose collapsed rail never changes width.
		let in_layout = (!hide_on_collapse).then(|| {
			let (header, items) = if shown {
				(None, Vec::new())
			} else {
				(header.take(), mem::take(&mut items))
			};
			rail(false, header, items)
				.laid_out(None, None, window, cx)
				.bg(scheme.surface)
		});
		let in_layer = shown.then(|| {
			let content = rail(expanded || hide_on_collapse, header, items);
			let moved = (!hide_on_collapse).then_some(&expansion);
			content.laid_out(moved, expanded_header_top_padding, window, cx)
		});
		let layer = in_layer.map(|content| {
			let scale = size.and_then(BackScale::new);
			let content = content.when_some(scale, |content, scale| {
				content
					.bind(&back, scale.content_scale_x())
					.bind(&back, scale.content_translate_x())
			});
			let container = div()
				.id(id.clone())
				.flex()
				.h_full()
				.bg(scheme.surface_container)
				.rounded(corner)
				.accessibility(|a| a.pane_title(pane_title.unwrap_or_default()))
				.child(content);
			let container = backed(
				container,
				&modal,
				&back,
				scale,
				Rc::clone(&on_collapse_request),
			);
			let value = &expansion.read(cx).value;
			let slid = div().flex().h_full().when(hide_on_collapse, |slid| {
				slides(slid, value, motion.default_spatial)
			});
			let scrim = scrim(
				Hsla::from(scheme.scrim),
				expanded,
				motion.default_effects,
				scrim_label,
				Rc::clone(&on_collapse_request),
			);
			overlay()
				.modal()
				.flex()
				.child(scrim)
				.child(slid.child(container))
		});
		modal.update(cx, |modal, _| {
			modal.on_collapse_request = on_collapse_request;
		});
		in_layout.unwrap_or_else(div).children(layer)
	}
}

/// Has `value`, from 0 to 1, slide `rail` in from off its left edge, and a finger drag it
/// toward that edge and back, settling it hidden or shown with `settle`.
fn slides(rail: Div, value: &Entity<DrivenValue>, settle: Timing) -> Div {
	rail.bind(
		value,
		Bound::translate_x([(0., relative(-1.)), (1., relative(0.))]),
	)
	.drag(
		Drag::new(Axis::Horizontal, value)
			.travel(relative(1.))
			.snap_points([0., 1.])
			.settle(settle)
			.velocity_threshold(VELOCITY_THRESHOLD),
	)
}

/// The scrim of `color` over the window's content while the rail is in its layer, shown while
/// the rail is `expanded` and fading in and out with `fades`, a tap on which asks for the rail to
/// be collapsed with `on_collapse_request`. Accessibility services read it as `label`, and do not
/// see it without one.
fn scrim(
	color: Hsla, expanded: bool, fades: Timing, label: Option<SharedString>,
	on_collapse_request: DismissHandler,
) -> Stateful<Div> {
	div()
		.id("scrim")
		.absolute()
		.inset_0()
		.bg(color.alpha(SCRIM_OPACITY))
		.opacity(if expanded { 1. } else { 0. })
		.transition(Animated::Opacity, fades)
		.entrance(|style| style.opacity(0.))
		.map(|scrim| match label {
			Some(label) => scrim.accessibility(|a| a.label(label)),
			None => scrim.accessibility(Accessibility::hidden),
		})
		.on_click(move |_, window, cx| {
			on_collapse_request(&DismissRequest::ClickOutside, window, cx);
		})
}

/// Has back ask for the rail in `container` to be collapsed with `on_collapse_request`, and
/// `back`, the back value of `modal`, scale the container as `scale` says while a gesture moves
/// it.
fn backed(
	container: Stateful<Div>, modal: &Entity<Modal>, back: &Entity<DrivenValue>,
	scale: Option<BackScale>, on_collapse_request: DismissHandler,
) -> Stateful<Div> {
	let laid_out = modal.clone();
	let backed = modal.clone();
	container
		.on_layout(move |bounds: &Bounds<Pixels>, _, cx| {
			laid_out.update(cx, |modal, cx| modal.laid_out(bounds.size, cx));
		})
		.on_back(move |event, window, cx| {
			if event.settled {
				backed.update(cx, |modal, cx| {
					modal.backed = true;
					cx.notify();
				});
			}
			on_collapse_request(&DismissRequest::Back, window, cx);
		})
		.back_value(back)
		.when_some(scale, |container, scale| {
			container
				.bind(back, scale.scale_x())
				.bind(back, scale.translate_x())
				.bind(back, scale.scale_y())
		})
}

/// What a modal rail keeps between renders.
struct Modal {
	/// How far the rail has moved: in its layer from collapsed to expanded, or into the window
	/// from off its left edge for a rail that hides on collapse.
	expansion: Entity<Expansion>,
	/// How far a back gesture has moved the rail.
	back: Entity<DrivenValue>,
	/// The size that the host last laid out the rail in its layer at, if it has.
	size: Option<Size<Pixels>>,
	/// Whether the app last rendered the rail expanded.
	expanded: bool,
	/// Whether a back gesture that asked the app to collapse the rail has done since the last
	/// render.
	backed: bool,
	/// The app's listener of the requests to collapse the rail, as it last rendered it.
	on_collapse_request: DismissHandler,
	_moves: Subscription,
	_drags: Subscription,
}

impl Modal {
	fn new(window: &mut Window, cx: &mut Context<Self>) -> Self {
		let expansion = cx.new(|cx| Expansion::new(false, cx));
		let settle = Timing::spring(BACK_SETTLE_STIFFNESS, BACK_SETTLE_DAMPING_RATIO);
		let back = cx.new(|cx| DrivenValue::back(settle, cx));
		let moves = cx.observe(&expansion, |_, _, cx| cx.notify());
		let value = expansion.read(cx).value.clone();
		let drags = cx.subscribe_in(&value, window, |modal, _, ended: &DragEnded, window, cx| {
			modal.dragged(*ended, window, cx);
		});
		Self {
			expansion,
			back,
			size: None,
			expanded: false,
			backed: false,
			on_collapse_request: Rc::new(|_, _, _| {}),
			_moves: moves,
			_drags: drags,
		}
	}

	/// Readies the rail for a render that has it `expanded` or not, and returns whether it is in
	/// its layer: from when the app expands it until it has collapsed or slid away.
	fn ready(&mut self, expanded: bool, cx: &mut Context<Self>) -> bool {
		let was_shown = {
			let expansion = self.expansion.read(cx);
			expansion.expanded || expansion.moving
		};
		let expanding = expanded && !mem::replace(&mut self.expanded, expanded);
		let backed = mem::take(&mut self.backed);
		// A completed back gesture leaves the value at 1 or -1, which the rail undoes when the app
		// keeps it expanded or expands it again.
		if (expanding || expanded && backed) && self.back.read(cx).number() != 0. {
			if was_shown {
				let settle = Timing::spring(BACK_SETTLE_STIFFNESS, BACK_SETTLE_DAMPING_RATIO);
				self.back
					.update(cx, |back, cx| back.animate_to(0., settle, cx))
					.detach();
			} else {
				self.back.update(cx, |back, cx| back.set(0., cx));
			}
		}
		expanded || was_shown
	}

	/// Records the size that the host laid the rail out at in its layer, and draws the rail by it
	/// once the rail stops moving, so that a move does not render it on every frame.
	fn laid_out(&mut self, size: Size<Pixels>, cx: &mut Context<Self>) {
		if self.size != Some(size) {
			self.size = Some(size);
			if !self.expansion.read(cx).moving {
				cx.notify();
			}
		}
	}

	/// Records where a drag of a rail that hides on collapse settled it, and asks the app to
	/// collapse it if the drag left it hidden.
	fn dragged(&mut self, ended: DragEnded, window: &mut Window, cx: &mut Context<Self>) {
		let DragEnded::Settled { number, .. } = ended else {
			// A command took the rail from the finger, and its motion's end tells where it is.
			return;
		};
		let hidden = number <= 0.;
		self.expansion.update(cx, |expansion, cx| {
			expansion.expanded = !hidden;
			expansion.moving = false;
			expansion.settles = None;
			cx.notify();
		});
		if hidden {
			(self.on_collapse_request)(&DismissRequest::Drag, window, cx);
		}
	}
}

/// How a back gesture scales a rail laid out at a size, as upstream's
/// `calculatePredictiveBackScaleX` and `calculatePredictiveBackScaleY` scale it about the middle of
/// its left edge, and how the rail's layout in it keeps its proportions, scaled about the middle of
/// its right edge, as upstream's does.
#[derive(Clone, Copy)]
struct BackScale {
	/// How much of its width the rail gains at the end of a gesture from the left edge, and loses
	/// at the end of one from the right.
	width_change: f32,
	/// How much of its height the rail loses at the end of the gesture.
	height_loss: f32,
}

impl BackScale {
	/// How a gesture scales a rail laid out at `size`, which has none while it has no width or no
	/// height, as upstream's has none.
	fn new(size: Size<Pixels>) -> Option<Self> {
		let width = f32::from(size.width);
		let height = f32::from(size.height);
		(width > 0. && height > 0.).then(|| Self {
			width_change: PREDICTIVE_BACK_MAX_SCALE_X_DISTANCE.min(width) / width,
			height_loss: PREDICTIVE_BACK_MAX_SCALE_Y_DISTANCE.min(height) / height,
		})
	}

	fn scale_x(self) -> Bound {
		Bound::scale_x(sided_stops(move |eased| self.x(eased)))
	}

	/// How far right the rail is drawn, so that it scales about its left edge and not its middle.
	fn translate_x(self) -> Bound {
		Bound::translate_x(sided_stops(move |eased| {
			relative((self.x(eased) - 1.) / 2.)
		}))
	}

	fn scale_y(self) -> Bound {
		Bound::scale_y(sided_stops(move |eased| self.y(eased)))
	}

	/// How wide the layout in the rail is drawn, so that it keeps its proportions in the scaled
	/// rail.
	fn content_scale_x(self) -> Bound {
		Bound::scale_x(sided_stops(move |eased| self.content_x(eased)))
	}

	/// How far right the layout is drawn, so that it scales about its right edge.
	fn content_translate_x(self) -> Bound {
		Bound::translate_x(sided_stops(move |eased| {
			relative((1. - self.content_x(eased)) / 2.)
		}))
	}

	/// The rail's width scale at the gesture's eased progress, which is below 0 for a gesture from
	/// the right edge.
	fn x(self, eased: f32) -> f32 {
		1. + self.width_change * eased
	}

	fn y(self, eased: f32) -> f32 {
		1. - self.height_loss * eased.abs()
	}

	fn content_x(self, eased: f32) -> f32 {
		self.y(eased) / self.x(eased)
	}
}

/// Stops of a back value at which a prop is `prop` of the gesture's progress, eased as upstream's
/// `PredictiveBack.transform` eases it, and below 0 for a gesture from the right edge.
fn sided_stops<T>(prop: impl Fn(f32) -> T) -> impl Iterator<Item = (f32, T)> {
	eased_stops(|eased| eased).map(move |(at, eased)| (at, prop(eased.copysign(at))))
}
