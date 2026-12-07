// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/ModalBottomSheet.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/BottomSheet.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/SheetDefaults.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/internal/BackHandler.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/SheetBottomTokens.kt`.
//
// Copyright 2023 The Android Open Source Project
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

//! Material's modal bottom sheet.

use std::rc::Rc;
use std::{fmt, mem};

use futures_channel::oneshot;
use gpui::native::{
	AccessibleElement, Animated, BackHandlingElement, Bound, Drag, DragBound, DragEnded,
	DrivenElement, DrivenValue, KeyboardAvoidingElement, MeasuredElement, RippleElement,
	SafeAreaElement, Settled, Sides, Timing, TransitionElement, overlay,
};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Axis, Bounds, Div, Entity, EventEmitter, Hsla, Pixels, ReadGlobal,
	SharedString, Size, Stateful, Subscription, Task, Window, div, px, relative,
};

use crate::dialog::{DismissHandler, SCRIM_OPACITY};
use crate::{ColorScheme, DismissRequest, Theme, state};

/// The greatest width of a sheet, in dp: `BottomSheetDefaults.SheetMaxWidth`.
const MAX_WIDTH: f32 = 640.;

/// How far a finger moves a sheet past a value to settle it on the next when it lets go, in dp:
/// `BottomSheetDefaults.PositionalThreshold`.
const POSITIONAL_THRESHOLD: f32 = 56.;

/// How fast a finger flings a sheet on to the next value, in dp a second:
/// `BottomSheetDefaults.VelocityThreshold`.
const VELOCITY_THRESHOLD: f32 = 125.;

/// The width of the drag handle, in dp: `DockedDragHandleWidth`.
const DRAG_HANDLE_WIDTH: f32 = 32.;

/// The height of the drag handle, in dp: `DockedDragHandleHeight`.
const DRAG_HANDLE_HEIGHT: f32 = 4.;

/// The space above and below the drag handle, in dp.
const DRAG_HANDLE_VERTICAL_PADDING: f32 = 22.;

/// How much narrower a sheet is drawn at the end of a back gesture, in dp, or all of it where it
/// is no wider.
const PREDICTIVE_BACK_MAX_SCALE_X_DISTANCE: f32 = 48.;

/// How much shorter a sheet is drawn at the end of a back gesture, in dp, or all of it where it
/// is no taller.
const PREDICTIVE_BACK_MAX_SCALE_Y_DISTANCE: f32 = 24.;

/// The control points of the curve that eases a back gesture's progress, `PredictiveBackEasing`:
/// x1, y1, x2 and y2 of a cubic Bézier from (0, 0) to (1, 1).
const PREDICTIVE_BACK_EASING: [f32; 4] = [0.1, 0.1, 0., 1.];

/// How many steps along the easing curve the stops of a sheet's back gesture take at each side.
const PREDICTIVE_BACK_STEPS: u16 = 12;

/// The stiffness of the spring that moves a sheet's back value back to 0, and that settles it
/// where a gesture leaves it: that of Compose's default spring, which `Animatable.animateTo`
/// takes.
pub(crate) const BACK_SETTLE_STIFFNESS: f32 = 1500.;

/// The damping ratio of the spring that moves a sheet's back value.
pub(crate) const BACK_SETTLE_DAMPING_RATIO: f32 = 1.;

/// Possible values of [`SheetState`].
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum SheetValue {
	/// The sheet is not visible.
	Hidden,
	/// The sheet is visible at full height.
	Expanded,
	/// The sheet is partially visible.
	PartiallyExpanded,
}

/// State of a [`ModalBottomSheet`].
///
/// Contains states relating to its swipe position as well as animations between state values.
///
/// The app keeps the state in an entity, which it gives to the sheet it renders, and moves the
/// sheet with [`show`](Self::show), [`hide`](Self::hide), [`expand`](Self::expand) and
/// [`partial_expand`](Self::partial_expand), whose tasks it need not wait for: the state hears
/// where each motion ends either way. The state starts [hidden](SheetValue::Hidden), and a sheet
/// that is rendered while the state is hidden shows itself once the host has laid it out.
///
/// A partially expanded sheet shows half the window's height of itself. A sheet no taller than
/// half the window has no partially expanded value, and is expanded where it would be partially
/// expanded, as is a sheet that the host has yet to lay out.
pub struct SheetState {
	skip_partially_expanded: bool,
	/// How far the sheet is shown.
	shown: Entity<DrivenValue>,
	/// How far a back gesture has moved the sheet.
	back: Entity<DrivenValue>,
	current: SheetValue,
	target: SheetValue,
	/// The size that the host last laid the sheet out at, if it has.
	size: Option<Size<Pixels>>,
	/// The height of the window when the host last laid the sheet out.
	window_height: Pixels,
	/// How far the sheet is shown when it is partially expanded, if it has that value.
	partial: Option<f32>,
	/// Whether the sheet is to show itself once the host lays it out.
	show_when_laid_out: bool,
	/// How many times the sheet has been sent to a value, which the last motion's arrival is told
	/// with.
	motions: u32,
	/// What asks for the sheet to be dismissed once the last motion hides it, if anything does.
	dismissing: Option<DismissRequest>,
	_drags: Subscription,
}

impl fmt::Debug for SheetState {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("SheetState")
			.field("current", &self.current)
			.field("target", &self.target)
			.field("partial", &self.partial)
			.finish_non_exhaustive()
	}
}

/// A request to dismiss a sheet, which its state emits to the sheet that is rendered.
struct Dismissal(DismissRequest);

impl EventEmitter<Dismissal> for SheetState {}

impl SheetState {
	/// A hidden sheet's state, whose sheet is partially expanded when it shows itself if it is
	/// taller than half the window.
	pub fn new(cx: &mut Context<Self>) -> Self {
		let shown = cx.new(|cx| DrivenValue::free(0., cx));
		let settle = Timing::spring(BACK_SETTLE_STIFFNESS, BACK_SETTLE_DAMPING_RATIO);
		let back = cx.new(|cx| DrivenValue::back(settle, cx));
		let drags = cx.subscribe(&shown, |state, _, ended: &DragEnded, cx| {
			state.dragged(*ended, cx);
		});
		Self {
			skip_partially_expanded: false,
			shown,
			back,
			current: SheetValue::Hidden,
			target: SheetValue::Hidden,
			size: None,
			window_height: Pixels::ZERO,
			partial: None,
			show_when_laid_out: false,
			motions: 0,
			dismissing: None,
			_drags: drags,
		}
	}

	/// Skips the partially expanded value, so that the sheet always expands, and moves to hidden
	/// when it hides, either programmatically or by user interaction.
	#[must_use]
	pub fn skip_partially_expanded(mut self) -> Self {
		self.skip_partially_expanded = true;
		self
	}

	/// The current value of the state.
	///
	/// If no swipe or animation is in progress, this corresponds to the value the bottom sheet is
	/// currently in. If a swipe or an animation is in progress, this corresponds to the value the
	/// sheet was in before the swipe or animation started.
	#[must_use]
	pub fn current_value(&self) -> SheetValue {
		self.current
	}

	/// The target value of the bottom sheet state.
	///
	/// If an animation is running, this is the target value of that animation. Otherwise, it is
	/// the same as the [current value](Self::current_value), during a swipe too.
	#[must_use]
	pub fn target_value(&self) -> SheetValue {
		self.target
	}

	/// Whether the modal bottom sheet is visible: whether its
	/// [current value](Self::current_value) is not [hidden](SheetValue::Hidden).
	#[must_use]
	pub fn is_visible(&self) -> bool {
		self.current != SheetValue::Hidden
	}

	/// Whether the modal bottom sheet has a partially expanded value: once the host has laid it
	/// out taller than half the window, unless the state skips that value.
	#[must_use]
	pub fn has_partially_expanded_state(&self) -> bool {
		self.partial.is_some()
	}

	/// Fully expands the bottom sheet with the theme's `default_spatial` motion. The returned task
	/// finishes once the sheet is fully expanded or the animation has been interrupted, and the
	/// state has the value it moved to then.
	pub fn expand(&mut self, cx: &mut Context<Self>) -> Task<()> {
		let motion = Theme::global(cx).motion.default_spatial;
		self.animate(SheetValue::Expanded, motion, None, cx)
	}

	/// Moves the bottom sheet to partially expanded with the theme's `fast_effects` motion, or
	/// expands it if it has no partially expanded value. The returned task finishes as
	/// [`expand`](Self::expand)'s does.
	///
	/// # Panics
	///
	/// Panics if the state [skips](Self::skip_partially_expanded) the partially expanded value.
	pub fn partial_expand(&mut self, cx: &mut Context<Self>) -> Task<()> {
		assert!(
			!self.skip_partially_expanded,
			"a sheet that skips its partially expanded value does not partially expand"
		);
		let motion = Theme::global(cx).motion.fast_effects;
		self.animate(self.partially_expanded(), motion, None, cx)
	}

	/// Shows the bottom sheet with the theme's `default_spatial` motion, partially expanded if it
	/// has that value, else expanded. The returned task finishes as [`expand`](Self::expand)'s
	/// does.
	pub fn show(&mut self, cx: &mut Context<Self>) -> Task<()> {
		self.back.update(cx, |back, cx| back.set(0., cx));
		let motion = Theme::global(cx).motion.default_spatial;
		self.animate(self.partially_expanded(), motion, None, cx)
	}

	/// Hides the bottom sheet with the theme's `fast_effects` motion. The returned task finishes
	/// as [`expand`](Self::expand)'s does.
	///
	/// A hidden sheet still takes all input while the app renders it, so the app stops rendering
	/// it once the task finishes with the sheet not [visible](Self::is_visible).
	pub fn hide(&mut self, cx: &mut Context<Self>) -> Task<()> {
		let motion = Theme::global(cx).motion.fast_effects;
		self.animate(SheetValue::Hidden, motion, None, cx)
	}

	/// Hides the sheet as [`hide`](Self::hide) does, and has the state emit `request` once the
	/// motion leaves the sheet hidden.
	fn dismiss(&mut self, request: DismissRequest, cx: &mut Context<Self>) {
		let motion = Theme::global(cx).motion.fast_effects;
		self.animate(SheetValue::Hidden, motion, Some(request), cx)
			.detach();
	}

	/// The drag that moves the sheet once it is shown, which settles it with `settle`.
	fn drag(&self, settle: Timing) -> Option<Drag> {
		(self.current != SheetValue::Hidden).then(|| {
			Drag::new(Axis::Vertical, &self.shown)
				.travel(relative(-1.))
				.snap_points(self.snap_points())
				.settle(settle)
				.velocity_threshold(VELOCITY_THRESHOLD)
				.positional_threshold(px(POSITIONAL_THRESHOLD))
				.scrolls_content_at(DragBound::End)
		})
	}

	/// The value that the sheet shows itself at: partially expanded if it has that value, else
	/// expanded.
	fn partially_expanded(&self) -> SheetValue {
		if self.partial.is_some() {
			SheetValue::PartiallyExpanded
		} else {
			SheetValue::Expanded
		}
	}

	/// Moves the sheet to `value` with `timing`, and returns a task that finishes once the motion
	/// ends, after the state has heard where it ended.
	fn animate(
		&mut self, value: SheetValue, timing: Timing, dismissing: Option<DismissRequest>,
		cx: &mut Context<Self>,
	) -> Task<()> {
		let motion = self.command(value, dismissing, cx);
		let number = self.number(value);
		let moved = self
			.shown
			.update(cx, |shown, cx| shown.animate_to(number, timing, cx));
		let (arrived, waiting) = oneshot::channel();
		// The state hears where the motion ended whether or not the app waits for it.
		cx.spawn(async move |state, cx| {
			let settled = moved.await;
			// A dropped state has no sheet to tell.
			let _ = state.update(cx, |state, cx| state.arrived(motion, value, settled, cx));
			let _ = arrived.send(());
		})
		.detach();
		cx.foreground_executor().spawn(async move {
			// The motion ends here too if the app quits before it does.
			let _ = waiting.await;
		})
	}

	/// Records a command that sends the sheet to `value`, and returns its motion's number.
	fn command(
		&mut self, value: SheetValue, dismissing: Option<DismissRequest>, cx: &mut Context<Self>,
	) -> u32 {
		self.target = value;
		self.dismissing = dismissing;
		self.motions = self
			.motions
			.checked_add(1)
			.expect("an app sends a sheet to fewer than 2^32 values");
		cx.notify();
		self.motions
	}

	/// Records where the motion `motion` to `value` ended, unless a later command took over: at
	/// `value` if it got there, and else at the value before, as a finger that takes the sheet
	/// leaves it until the drag ends.
	fn arrived(
		&mut self, motion: u32, value: SheetValue, settled: Settled, cx: &mut Context<Self>,
	) {
		if motion != self.motions {
			return;
		}
		if let Settled::Completed(_) = settled {
			self.current = value;
		}
		self.target = self.current;
		if let Some(request) = self.dismissing.take()
			&& self.current == SheetValue::Hidden
		{
			cx.emit(Dismissal(request));
		}
		cx.notify();
	}

	/// Records the value that a drag of the sheet settled it on.
	fn dragged(&mut self, ended: DragEnded, cx: &mut Context<Self>) {
		let DragEnded::Settled { number, .. } = ended else {
			// A command took the sheet from the finger, and its motion's end tells where it is.
			return;
		};
		let value = if number <= 0. {
			SheetValue::Hidden
		} else if number >= 1. {
			SheetValue::Expanded
		} else {
			SheetValue::PartiallyExpanded
		};
		self.current = value;
		self.target = value;
		if value == SheetValue::Hidden {
			cx.emit(Dismissal(DismissRequest::Drag));
		}
		cx.notify();
	}

	/// Records the size the host laid the sheet out at in a window `window_height` tall, and
	/// shows the sheet if it is to show itself.
	fn laid_out(&mut self, size: Size<Pixels>, window_height: Pixels, cx: &mut Context<Self>) {
		let partial = Some(window_height / 2. / size.height)
			.filter(|partial| !self.skip_partially_expanded && *partial > 0. && *partial < 1.);
		let moved = partial != self.partial;
		self.size = Some(size);
		self.window_height = window_height;
		self.partial = partial;
		if mem::take(&mut self.show_when_laid_out) {
			self.show(cx).detach();
		} else if moved && self.target == SheetValue::PartiallyExpanded {
			// The sheet stays partially expanded, where that now is, as upstream's anchors do.
			let value = self.partially_expanded();
			if self.current == self.target {
				self.command(value, None, cx);
				self.current = value;
				let number = self.number(value);
				self.shown.update(cx, |shown, cx| shown.set(number, cx));
			} else {
				let motion = Theme::global(cx).motion.default_spatial;
				self.animate(value, motion, None, cx).detach();
			}
		}
		cx.notify();
	}

	/// How far the sheet is shown at `value`: all of it where it would be partially expanded if
	/// it has no partially expanded value.
	fn number(&self, value: SheetValue) -> f32 {
		match value {
			SheetValue::Hidden => 0.,
			SheetValue::Expanded => 1.,
			SheetValue::PartiallyExpanded => self.partial.unwrap_or(1.),
		}
	}

	/// The values a drag settles the sheet on, from hidden up.
	fn snap_points(&self) -> Vec<f32> {
		let mut points = vec![0.];
		points.extend(self.partial);
		points.push(1.);
		points
	}

	/// Handles back: a sheet that is expanded and has a partially expanded value moves there, and
	/// any other hides and then asks to be dismissed.
	fn back(&mut self, cx: &mut Context<Self>) {
		if self.current == SheetValue::Expanded && self.partial.is_some() {
			self.partial_expand(cx).detach();
			let settle = Timing::spring(BACK_SETTLE_STIFFNESS, BACK_SETTLE_DAMPING_RATIO);
			self.back
				.update(cx, |back, cx| back.animate_to(0., settle, cx))
				.detach();
		} else {
			self.dismiss(DismissRequest::Back, cx);
		}
	}

	/// Handles a click on the drag handle: an expanded sheet hides and then asks to be dismissed,
	/// a partially expanded one expands, and a hidden one shows.
	fn click_drag_handle(&mut self, cx: &mut Context<Self>) {
		match self.current {
			SheetValue::Expanded => self.dismiss(DismissRequest::DragHandle, cx),
			SheetValue::PartiallyExpanded => self.expand(cx).detach(),
			SheetValue::Hidden => self.show(cx).detach(),
		}
	}
}

/// [Material Design modal bottom sheet](https://m3.material.io/components/bottom-sheets/overview).
///
/// Modal bottom sheets are used as an alternative to inline menus or simple dialogs on mobile,
/// especially when offering a long list of action items, or when items require longer
/// descriptions and icons. Like dialogs, modal bottom sheets appear in front of app content,
/// disabling all other app functionality when they appear, and remaining on screen until
/// confirmed, dismissed, or a required action has been taken.
///
/// The sheet is shown while it is rendered, over the window's content and a scrim that dims it,
/// and takes all input while it is, as a dialog does. Rendered while its state is hidden, it
/// shows itself once the host has laid it out, rising from the bottom of the window. A touch on
/// the scrim hides it and then asks the app to dismiss it, and so does a drag that leaves it
/// hidden. Back moves an expanded sheet that has a partially expanded value there, and hides any
/// other and then asks to dismiss it, and Android's predictive back gesture shrinks the sheet as
/// it moves. The app dismisses it by no longer rendering it.
///
/// A finger drags the sheet up and down, whether or not the app thread is free, and the sheet
/// settles on the nearest of its values when the finger lifts at rest, on the next the way it
/// moves when the finger flings it at 125 dp a second or faster or has moved it 56 dp past the
/// one behind, and else back on the one behind. Content in it that scrolls up and down, such as
/// a list, scrolls once the sheet is expanded: dragged up, it expands the sheet first, and
/// dragged down at its top, it moves the sheet down.
///
/// Its children are laid out in a column, under the drag handle if it has one, as wide as the
/// sheet, which is as wide as the window up to 640 dp, in the middle, and as tall as its children,
/// up to the window's height under the status bar. They are padded by the bottom of the safe area
/// and by the keyboard, which the sheet reaches behind.
///
/// Accessibility services see only the sheet while it is shown, as for a dialog, and are told it
/// is a pane titled as the app gives it with [`pane_title`](Self::pane_title).
#[derive(IntoElement)]
#[must_use]
pub struct ModalBottomSheet {
	state: Entity<SheetState>,
	on_dismiss_request: DismissHandler,
	pane_title: Option<SharedString>,
	drag_handle_label: Option<SharedString>,
	children: Vec<AnyElement>,
}

impl fmt::Debug for ModalBottomSheet {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("ModalBottomSheet")
			.field("state", &self.state)
			.field("pane_title", &self.pane_title)
			.field("drag_handle_label", &self.drag_handle_label)
			.finish_non_exhaustive()
	}
}

impl ModalBottomSheet {
	/// A sheet whose state is `state`, which calls `on_dismiss_request` once the user has hidden
	/// it by clicking outside, pressing back, dragging it down or clicking its drag handle, after
	/// the sheet has animated to hidden. It is not called when the app hides the sheet itself.
	pub fn new(
		state: &Entity<SheetState>,
		on_dismiss_request: impl Fn(&DismissRequest, &mut Window, &mut App) + 'static,
	) -> Self {
		Self {
			state: state.clone(),
			on_dismiss_request: Rc::new(on_dismiss_request),
			pane_title: None,
			drag_handle_label: None,
			children: Vec::new(),
		}
	}

	/// The title of the pane that accessibility services are told the sheet is. A sheet without
	/// one is no pane. An empty pane title is none.
	pub fn pane_title(mut self, pane_title: impl Into<SharedString>) -> Self {
		self.pane_title = Some(pane_title.into());
		self
	}

	/// Shows the visual marker on top of the sheet, which accessibility services read as `label`.
	///
	/// A click on it expands a partially expanded sheet, hides an expanded one and then asks the
	/// app to dismiss it, and shows a hidden one. Services are offered to expand a partially
	/// expanded sheet, and to dismiss the sheet, which hides it and then asks the app to dismiss
	/// it.
	pub fn drag_handle(mut self, label: impl Into<SharedString>) -> Self {
		self.drag_handle_label = Some(label.into());
		self
	}
}

impl ParentElement for ModalBottomSheet {
	fn extend(&mut self, elements: impl IntoIterator<Item = AnyElement>) {
		self.children.extend(elements);
	}
}

impl RenderOnce for ModalBottomSheet {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let Self {
			state,
			on_dismiss_request,
			pane_title,
			drag_handle_label,
			children,
		} = self;
		let key = ("modal-bottom-sheet", state.entity_id().as_u64());
		let presence = window.use_keyed_state(key, cx, |window, cx| {
			Presence::new(&state, Rc::clone(&on_dismiss_request), window, cx)
		});
		presence.update(cx, |presence, _| {
			presence.on_dismiss_request = on_dismiss_request;
		});
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let motion = theme.motion;
		let corner = theme.shapes.extra_large;
		let sheet = state.read(cx);
		let shown = sheet.shown.clone();
		let back = sheet.back.clone();
		let scrim = Hsla::from(scheme.scrim).alpha(if sheet.target == SheetValue::Hidden {
			0.
		} else {
			SCRIM_OPACITY
		});
		let drag = sheet.drag(motion.default_spatial);
		let scaled = sheet.size.map(|size| BackScale::new(sheet, size));
		let current = sheet.current;
		let drag_handle =
			drag_handle_label.map(|label| drag_handle(&state, label, current, &scheme, corner));
		let content = div()
			.flex()
			.flex_col()
			.min_h(px(0.))
			.safe_area_padding_at(Sides::BOTTOM)
			.avoid_keyboard()
			.when_some(scaled, |content, scaled| {
				content
					.bind(&back, Bound::scale_y(scaled.content_scale_y()))
					.bind(&back, Bound::translate_y(scaled.content_translate_y()))
			})
			.children(drag_handle)
			.children(children);
		let container = div()
			.flex()
			.flex_col()
			.min_h(px(0.))
			.rounded_t(corner)
			.bg(scheme.surface_container_low)
			.text_color(scheme.on_surface)
			.when_some(scaled, |container, scaled| {
				container
					.bind(&back, Bound::scale_x(scaled.scale_x()))
					.bind(&back, Bound::scale_y(scaled.scale_y()))
					.bind(&back, Bound::translate_y(scaled.translate_y()))
			})
			.child(content);
		let laid_out = state.clone();
		let backed = state.clone();
		let on_click_outside = state;
		let pane_title = pane_title.unwrap_or_default();
		overlay()
			.modal()
			.safe_area_padding_at(Sides::TOP)
			.flex()
			.flex_col()
			.justify_end()
			.items_center()
			.bg(scrim)
			.transition(Animated::Background, motion.default_effects)
			.on_click_outside(move |_, _, cx| {
				on_click_outside.update(cx, |state, cx| {
					state.dismiss(DismissRequest::ClickOutside, cx);
				});
			})
			.child(
				div()
					.id(key)
					.flex()
					.flex_col()
					.w_full()
					.max_w(px(MAX_WIDTH))
					.max_h_full()
					.accessibility(|a| a.pane_title(pane_title))
					.on_layout(move |bounds: &Bounds<Pixels>, window, cx| {
						let window_height = window.viewport_size().height;
						laid_out.update(cx, |state, cx| {
							state.laid_out(bounds.size, window_height, cx);
						});
					})
					.on_back(move |_, _, cx| backed.update(cx, SheetState::back))
					.back_value(&back)
					.bind(
						&shown,
						Bound::translate_y([(0., relative(1.)), (1., relative(0.))]),
					)
					.when_some(drag, DrivenElement::drag)
					.child(container),
			)
	}
}

/// The visual marker on top of a sheet whose state is `state` and whose value is `current`,
/// which accessibility services read as `label`.
fn drag_handle(
	state: &Entity<SheetState>, label: SharedString, current: SheetValue, scheme: &ColorScheme,
	corner: Pixels,
) -> Stateful<Div> {
	let click = state.clone();
	let dismiss = state.clone();
	div()
		.id("drag-handle")
		.flex()
		.justify_center()
		.py(px(DRAG_HANDLE_VERTICAL_PADDING))
		.accessibility(|a| {
			let a = a.label(label);
			if current == SheetValue::PartiallyExpanded {
				a.expanded(false)
			} else {
				a
			}
		})
		.ripple(state::ripple(scheme.on_surface.into()))
		.on_click(move |_, _, cx| click.update(cx, SheetState::click_drag_handle))
		.on_dismiss_action(move |_, _, cx| {
			dismiss.update(cx, |state, cx| {
				state.dismiss(DismissRequest::DragHandle, cx);
			});
		})
		.child(
			div()
				.w(px(DRAG_HANDLE_WIDTH))
				.h(px(DRAG_HANDLE_HEIGHT))
				.rounded(corner)
				.bg(scheme.on_surface_variant),
		)
}

/// What a rendered sheet keeps between renders: the app's listener of the requests to dismiss
/// it, which its state emits.
struct Presence {
	on_dismiss_request: DismissHandler,
	_dismissals: Subscription,
}

impl Presence {
	/// The presence of a sheet whose state is `state`, which has the sheet show itself once it is
	/// laid out if the state is hidden, as upstream's sheet does as it enters the composition.
	fn new(
		state: &Entity<SheetState>, on_dismiss_request: DismissHandler, window: &mut Window,
		cx: &mut Context<Self>,
	) -> Self {
		state.update(cx, |state, _| {
			state.show_when_laid_out = state.target == SheetValue::Hidden;
		});
		let dismissals = cx.subscribe_in(
			state,
			window,
			|presence, _, Dismissal(request), window, cx| {
				(presence.on_dismiss_request)(request, window, cx);
			},
		);
		Self {
			on_dismiss_request,
			_dismissals: dismissals,
		}
	}
}

/// How a back gesture shrinks a sheet that the host laid out at a size, as upstream's
/// `sheetPredictiveBackScaling` and `contentPredictiveBackScaling` do.
#[derive(Clone, Copy)]
struct BackScale {
	/// How much of its width and height the sheet loses at the end of the gesture.
	width_loss: f32,
	height_loss: f32,
	/// How far below the middle of the sheet, as it is drawn at rest, upstream's sheet is scaled
	/// about, in pixels.
	origin_below: f32,
	/// The sheet's height, in pixels.
	height: f32,
}

impl BackScale {
	fn new(sheet: &SheetState, size: Size<Pixels>) -> Self {
		let width = f32::from(size.width);
		let height = f32::from(size.height);
		// Upstream scales the sheet about a point that is as far below its bottom as its top is
		// below the window's, as its `TransformOrigin` is in the sheet's own coordinates: that
		// far and half the sheet below its middle.
		let top = f32::from(sheet.window_height) - sheet.number(sheet.current) * height;
		Self {
			width_loss: PREDICTIVE_BACK_MAX_SCALE_X_DISTANCE.min(width) / width,
			height_loss: PREDICTIVE_BACK_MAX_SCALE_Y_DISTANCE.min(height) / height,
			origin_below: top + height / 2.,
			height,
		}
	}

	fn scale_x(self) -> impl Iterator<Item = (f32, f32)> {
		eased_stops(move |eased| 1. - self.width_loss * eased)
	}

	fn scale_y(self) -> impl Iterator<Item = (f32, f32)> {
		eased_stops(move |eased| 1. - self.height_loss * eased)
	}

	/// How far down the sheet is drawn, so that it scales about upstream's point and not its own
	/// middle.
	fn translate_y(self) -> impl Iterator<Item = (f32, Pixels)> {
		eased_stops(move |eased| px(self.origin_below * self.height_loss * eased))
	}

	/// How tall the content is drawn, so that it keeps its proportions in the shrunk sheet.
	fn content_scale_y(self) -> impl Iterator<Item = (f32, f32)> {
		eased_stops(move |eased| self.content_scale(eased))
	}

	/// How far down the content is drawn, so that it shrinks toward its top and not its middle.
	fn content_translate_y(self) -> impl Iterator<Item = (f32, Pixels)> {
		eased_stops(move |eased| px(-(1. - self.content_scale(eased)) * self.height / 2.))
	}

	fn content_scale(self, eased: f32) -> f32 {
		(1. - self.width_loss * eased) / (1. - self.height_loss * eased)
	}
}

/// Stops of a back value at which a prop is `prop` of the gesture's progress, eased as upstream's
/// `PredictiveBack.transform` eases it, at either side: points along the easing curve, between
/// which the host moves the prop linearly.
pub(crate) fn eased_stops<T>(prop: impl Fn(f32) -> T) -> impl Iterator<Item = (f32, T)> {
	let [x1, y1, x2, y2] = PREDICTIVE_BACK_EASING;
	let points = (0..=PREDICTIVE_BACK_STEPS).map(move |step| {
		let t = f32::from(step) / f32::from(PREDICTIVE_BACK_STEPS);
		(bezier(x1, x2, t), bezier(y1, y2, t))
	});
	let left = points
		.clone()
		.rev()
		.map(|(progress, eased)| (-progress, eased));
	left.chain(points.skip(1))
		.map(move |(progress, eased)| (progress, prop(eased)))
}

/// A coordinate of a cubic Bézier from 0 to 1 through the control coordinates `p1` and `p2`, at
/// `t` of the way along it.
fn bezier(p1: f32, p2: f32, t: f32) -> f32 {
	let u = 1. - t;
	3. * u * u * t * p1 + 3. * u * t * t * p2 + t * t * t
}
