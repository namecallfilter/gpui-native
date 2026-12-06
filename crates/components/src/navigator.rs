// Adapted from AndroidX Navigation 3 1.2.2, `navigation3/navigation3-ui/src/androidMain/kotlin/androidx/navigation3/ui/NavDisplay.android.kt`.
//
// Copyright 2025 The Android Open Source Project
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

//! A stack of screens that the app pushes and pops.

use std::mem;
use std::time::Duration;

use gpui::native::{
	BackEvent, BackHandlingElement, Bound, CubicBezier, DrivenElement, DrivenValue, Settled, Timing,
};
use gpui::prelude::*;
use gpui::{AnyView, Entity, EntityId, Task, Window, div};

/// How long a push or a pop takes: Navigation 3's `DEFAULT_TRANSITION_DURATION_MILLISECOND`.
const MOTION_DURATION: Duration = Duration::from_millis(700);

/// The easing of a push and a pop: that of Compose's `tween`, `FastOutSlowInEasing`.
const FAST_OUT_SLOW_IN: CubicBezier = CubicBezier::new(0.4, 0., 0.2, 1.);

/// The scale of a screen that is dismissed all the way: the target scale of Navigation 3's
/// predictive pop.
const DISMISSED_SCALE: f32 = 0.7;

/// The stiffness of the spring that settles a screen where a back gesture leaves it: that of
/// Navigation 3's predictive pop, which is Material's default effects spring.
const SETTLE_STIFFNESS: f32 = 1600.;

/// The damping ratio of the spring that settles a screen where a back gesture leaves it.
const SETTLE_DAMPING_RATIO: f32 = 1.;

/// A stack of screens, each a view, that the app pushes, pops, replaces and pops to the first.
///
/// The navigator shows the screen on top. The screens under it stay mounted, hidden, so that a pop
/// shows the screen under the top as it was, with its state and how far it was scrolled. A hidden
/// screen holds no focus, so a text field on a screen that another covers loses its focus and the
/// keyboard once the other is in, and nothing has focus once a pop shows the screen again.
///
/// Each screen has a value that says how far it is dismissed, from 0, where it is shown, to 1, or
/// -1 for a back gesture from the right edge. The screen is scaled down to 0.7 and faded out as the
/// value goes to either end, and the screen under it is hidden only while the value is at 0. A
/// push puts the screen on top dismissed and moves it in over 700 ms; a pop moves the top screen
/// out over 700 ms and then unmounts it. While the stack has more than one screen, the top screen
/// takes the system's back, which pops it, and Android's predictive back gesture moves its value
/// with the finger. A completed gesture that has moved the screen out has it only unmounted; a
/// gesture that starts while the screen moves in leaves its value alone, and pops it as the back
/// key does. A back that the host took before a change to the stack reached it pops the screen on
/// top now, unless it is a completed gesture, which unmounts the screen it moved out. With one
/// screen on the stack, back is left to the system.
///
/// A screen that moves out, of a pop or of a replace, still takes touches until it is unmounted. A
/// change to the stack while it moves out unmounts it at once.
///
/// A screen that pushes or pops holds the navigator with a [`WeakEntity`](gpui::WeakEntity), as
/// the navigator holds the screen, so that neither keeps the other alive.
///
/// # Examples
///
/// ```
/// use gpui::prelude::*;
/// use gpui::{App, Entity, WeakEntity, Window, div};
/// use gpui_native_components::Navigator;
///
/// struct Home {
/// 	navigator: WeakEntity<Navigator>,
/// }
///
/// impl Render for Home {
/// 	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
/// 		let navigator = self.navigator.clone();
/// 		div().id("open").child("Open").on_click(move |_, _, cx| {
/// 			// Nothing is pushed once the navigator is gone.
/// 			let _ = navigator.update(cx, |navigator, cx| {
/// 				navigator.push(cx.new(|_| Details), cx);
/// 			});
/// 		})
/// 	}
/// }
///
/// struct Details;
///
/// impl Render for Details {
/// 	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
/// 		div().size_full().child("Details")
/// 	}
/// }
///
/// fn navigator(cx: &mut App) -> Entity<Navigator> {
/// 	cx.new(|cx| {
/// 		let navigator = cx.weak_entity();
/// 		let home = cx.new(|_| Home { navigator });
/// 		Navigator::new(home, cx)
/// 	})
/// }
/// ```
#[derive(Debug)]
pub struct Navigator {
	/// The screens under the top, from the first up.
	below: Vec<Screen>,
	top: Screen,
	/// A screen that has left the stack, drawn until its motion ends.
	going: Option<Going>,
}

#[derive(Debug)]
struct Screen {
	view: AnyView,
	/// How far the screen is dismissed.
	dismissed: Entity<DrivenValue>,
}

#[derive(Debug)]
enum Going {
	/// A screen that a pop moves out, drawn above the stack.
	Popped(Screen),
	/// A screen that a replace covered, drawn under the top while the top moves in.
	Replaced(Screen),
}

impl Going {
	fn screen(&self) -> &Screen {
		match self {
			Self::Popped(screen) | Self::Replaced(screen) => screen,
		}
	}
}

impl Navigator {
	/// A navigator that shows `first`, the screen at the bottom of its stack.
	pub fn new(first: impl Into<AnyView>, cx: &mut Context<Self>) -> Self {
		Self {
			below: Vec::new(),
			top: Screen {
				view: first.into(),
				dismissed: cx.new(|cx| DrivenValue::back(settle(), cx)),
			},
			going: None,
		}
	}

	/// Puts `screen` on top of the stack and moves it in.
	pub fn push(&mut self, screen: impl Into<AnyView>, cx: &mut Context<Self>) {
		self.going = None;
		let (screen, entered) = Self::enter(screen.into(), cx);
		entered.detach();
		let covered = mem::replace(&mut self.top, screen);
		self.below.push(covered);
		cx.notify();
	}

	/// Moves the top screen out and then unmounts it, unless it is the only one, which stays.
	pub fn pop(&mut self, cx: &mut Context<Self>) {
		let Some(next) = self.below.pop() else {
			return;
		};
		let top = mem::replace(&mut self.top, next);
		self.leave(top, cx);
	}

	/// Puts `screen` on top of the stack in place of the top screen, which it covers as it moves
	/// in, and which is unmounted once it is in.
	pub fn replace(&mut self, screen: impl Into<AnyView>, cx: &mut Context<Self>) {
		let (screen, entered) = Self::enter(screen.into(), cx);
		let covered = mem::replace(&mut self.top, screen);
		Self::unmount_when_settled(entered, covered.dismissed.entity_id(), cx);
		self.going = Some(Going::Replaced(covered));
		cx.notify();
	}

	/// Unmounts the screens between the first and the top at once, without showing them, and
	/// moves the top screen out, which shows the first.
	pub fn pop_to_root(&mut self, cx: &mut Context<Self>) {
		self.below.truncate(1);
		self.pop(cx);
	}

	/// A screen of `view`, dismissed, and the motion that moves it in.
	fn enter(view: AnyView, cx: &mut Context<Self>) -> (Screen, Task<Settled>) {
		let dismissed = cx.new(|cx| DrivenValue::back(settle(), cx));
		let entered = dismissed.update(cx, |dismissed, cx| {
			dismissed.set(1., cx);
			dismissed.animate_to(0., motion(), cx)
		});
		(Screen { view, dismissed }, entered)
	}

	/// Moves `screen`, which has left the stack, out, and unmounts it once it is out.
	fn leave(&mut self, screen: Screen, cx: &mut Context<Self>) {
		let left = screen
			.dismissed
			.update(cx, |dismissed, cx| dismissed.animate_to(1., motion(), cx));
		Self::unmount_when_settled(left, screen.dismissed.entity_id(), cx);
		self.going = Some(Going::Popped(screen));
		cx.notify();
	}

	/// Unmounts the going screen that the value `dismissed` dismisses once `motion` ends, unless
	/// something has unmounted it first.
	fn unmount_when_settled(motion: Task<Settled>, dismissed: EntityId, cx: &mut Context<Self>) {
		cx.spawn(async move |navigator, cx| {
			motion.await;
			// Nothing is left to unmount once the navigator is gone.
			let _ = navigator.update(cx, |navigator, cx| {
				if navigator
					.going
					.as_ref()
					.is_some_and(|going| going.screen().dismissed.entity_id() == dismissed)
				{
					navigator.going = None;
					cx.notify();
				}
			});
		})
		.detach();
	}

	/// Pops the top screen for a back that settled no value. A back gesture that has moved the
	/// screen whose value is `dismissed` out, and that the host has settled there, only unmounts
	/// that screen, which a push may have covered since the host took the back.
	fn back(&mut self, dismissed: EntityId, event: BackEvent, cx: &mut Context<Self>) {
		if !event.settled {
			self.pop(cx);
		} else if self.top.dismissed.entity_id() == dismissed {
			if let Some(next) = self.below.pop() {
				self.top = next;
				self.going = None;
				cx.notify();
			}
		} else {
			self.below
				.retain(|below| below.dismissed.entity_id() != dismissed);
			cx.notify();
		}
	}
}

impl Render for Navigator {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let top = &self.top;
		let mut drawn: Vec<&Screen> = self.below.iter().collect();
		match &self.going {
			Some(Going::Popped(popped)) => drawn.extend([top, popped]),
			Some(Going::Replaced(covered)) => drawn.extend([covered, top]),
			None => drawn.push(top),
		}
		let takes_back = !self.below.is_empty();
		let scale = [(-1., DISMISSED_SCALE), (0., 1.), (1., DISMISSED_SCALE)];
		let screens = drawn.iter().enumerate().map(|(index, screen)| {
			let id = screen.dismissed.entity_id();
			let shown = div()
				.id(("screen", id.as_u64()))
				.absolute()
				.inset_0()
				.child(screen.view.clone())
				.bind(&screen.dismissed, Bound::scale_x(scale))
				.bind(&screen.dismissed, Bound::scale_y(scale))
				.bind(
					&screen.dismissed,
					Bound::opacity([(-1., 0.), (0., 1.), (1., 0.)]),
				)
				.when_some(drawn.get(index + 1), |shown, over| {
					shown.bind(&over.dismissed, Bound::hidden_at(0.))
				});
			if takes_back && id == top.dismissed.entity_id() {
				shown
					.on_back(
						cx.listener(move |navigator: &mut Self, event: &BackEvent, _, cx| {
							navigator.back(id, *event, cx);
						}),
					)
					.back_value(&top.dismissed)
			} else {
				shown
			}
		});
		div().relative().size_full().children(screens)
	}
}

/// How a push and a pop move a screen.
fn motion() -> Timing {
	Timing::tween(MOTION_DURATION, FAST_OUT_SLOW_IN)
}

/// How the host settles a screen where a back gesture leaves it.
fn settle() -> Timing {
	Timing::spring(SETTLE_STIFFNESS, SETTLE_DAMPING_RATIO)
}
