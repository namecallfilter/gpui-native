// Adapted from gpui 0.2.2, `src/elements/animation.rs`.

use std::fmt::{self, Debug, Formatter};
use std::rc::Rc;
use std::time::Duration;

pub use easing::*;

use crate::element::{ElementKind, seal};
use crate::window::DrawnFrame;
use crate::{AnyElement, Element, ElementId, IntoElement};

/// An animation that can be applied to an element.
#[derive(Clone)]
pub struct Animation {
	/// The amount of time for which this animation should run.
	pub duration: Duration,
	/// Whether to repeat this animation when it finishes.
	pub oneshot: bool,
	/// A function that takes a delta between 0 and 1 and returns a new delta
	/// between 0 and 1 based on the given easing function.
	pub easing: Rc<dyn Fn(f32) -> f32>,
}

impl Animation {
	/// Create a new animation with the given duration.
	/// By default the animation will only run once and will use a linear easing function.
	#[must_use]
	pub fn new(duration: Duration) -> Self {
		Self {
			duration,
			oneshot: true,
			easing: Rc::new(linear),
		}
	}

	/// Set the animation to loop when it finishes.
	/// An animation of no duration has no run to loop, and stands at the end of its first.
	#[must_use]
	pub fn repeat(mut self) -> Self {
		self.oneshot = false;
		self
	}

	/// Set the easing function to use for this animation.
	/// The easing function will take a time delta between 0 and 1 and return a new delta
	/// between 0 and 1.
	#[must_use]
	pub fn with_easing(mut self, easing: impl Fn(f32) -> f32 + 'static) -> Self {
		self.easing = Rc::new(easing);
		self
	}
}

impl Debug for Animation {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("Animation")
			.field("duration", &self.duration)
			.field("oneshot", &self.oneshot)
			.finish_non_exhaustive()
	}
}

/// An extension trait for adding the animation wrapper to both Elements and Components.
pub trait AnimationExt {
	/// Render this component or element with an animation.
	///
	/// The view that renders it is rendered again for each frame the host draws until the
	/// animation ends, and the time that has passed is the time of that frame, so each frame
	/// waits for the app's thread. The animation starts at the first frame the host draws after
	/// the render that shows it.
	fn with_animation(
		self, id: impl Into<ElementId>, animation: Animation,
		animator: impl Fn(Self, f32) -> Self + 'static,
	) -> AnimationElement<Self>
	where
		Self: Sized,
	{
		AnimationElement {
			id: id.into(),
			element: self,
			animator: Box::new(move |this, _, value| animator(this, value)),
			animations: vec![animation],
		}
	}

	/// Render this component or element with a chain of animations.
	///
	/// Its frames are timed as those of [`with_animation`](Self::with_animation) are, and each
	/// animation of the chain starts at the frame that the one before ended at.
	///
	/// # Panics
	///
	/// Panics when it is rendered if `animations` is empty.
	fn with_animations(
		self, id: impl Into<ElementId>, animations: Vec<Animation>,
		animator: impl Fn(Self, usize, f32) -> Self + 'static,
	) -> AnimationElement<Self>
	where
		Self: Sized,
	{
		AnimationElement {
			id: id.into(),
			element: self,
			animator: Box::new(animator),
			animations,
		}
	}
}

impl<E: IntoElement + 'static> AnimationExt for E {}

/// A GPUI element that applies an animation to another element.
pub struct AnimationElement<E> {
	id: ElementId,
	element: E,
	animations: Vec<Animation>,
	animator: Box<dyn Fn(E, usize, f32) -> E + 'static>,
}

impl<E> AnimationElement<E> {
	/// Returns a new [`AnimationElement<E>`] after applying the given function
	/// to the element being animated.
	#[must_use]
	pub fn map_element(mut self, f: impl FnOnce(E) -> E) -> Self {
		self.element = f(self.element);
		self
	}
}

impl<E: Debug> Debug for AnimationElement<E> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("AnimationElement")
			.field("id", &self.id)
			.field("element", &self.element)
			.field("animations", &self.animations)
			.finish_non_exhaustive()
	}
}

impl<E: IntoElement + 'static> IntoElement for AnimationElement<E> {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}

impl<E: IntoElement + 'static> seal::Sealed for AnimationElement<E> {}

impl<E: IntoElement + 'static> Element for AnimationElement<E> {
	fn into_any(self) -> AnyElement {
		let Self {
			id,
			element,
			animations,
			animator,
		} = self;
		AnyElement(ElementKind::Animation(RenderAnimation {
			id,
			animations,
			render: Box::new(move |index, delta| {
				animator(element, index, delta).into_any_element()
			}),
		}))
	}
}

/// An [`AnimationElement`] that the tree renders as it reaches it, with the state it keeps for
/// the element's place.
pub(crate) struct RenderAnimation {
	pub(crate) id: ElementId,
	animations: Vec<Animation>,
	render: Box<dyn FnOnce(usize, f32) -> AnyElement>,
}

/// Which of an element's animations runs, and the time of the frame it started at, once the host
/// has drawn one since.
#[derive(Debug, Clone, Copy, Default)]
pub(crate) struct AnimationState {
	start: Option<Duration>,
	animation_ix: usize,
}

impl RenderAnimation {
	/// Renders the element as `state` and `frame` have it, and moves `state` on. Returns the
	/// element, and whether the animation stands still from now on: it ended, with the last of its
	/// animations at its end, or it repeats an animation of no duration, which stands at the end of
	/// its first run.
	///
	/// An animation that has not started starts at `frame` if `frame` is new, and is rendered at
	/// its start until then.
	///
	/// # Panics
	///
	/// Panics if the element has no animations.
	pub(crate) fn render(
		self, state: &mut AnimationState, frame: Option<DrawnFrame>,
	) -> (AnyElement, bool) {
		assert!(
			!self.animations.is_empty(),
			"`with_animations` is given at least one animation"
		);
		let animation_ix = state.animation_ix;
		let animation = &self.animations[animation_ix];
		if state.start.is_none() {
			state.start = frame.filter(|frame| frame.new).map(|frame| frame.time);
		}
		let mut delta = 0.;
		let mut done = false;
		if let (Some(start), Some(frame)) = (state.start, frame) {
			// A host's frame times never go back.
			let elapsed = frame.time.saturating_sub(start);
			// Upstream's time since the start is never zero, so there an animation of no duration
			// is past its end when it is first rendered.
			delta = if animation.duration.is_zero() {
				f32::INFINITY
			} else {
				elapsed.as_secs_f32() / animation.duration.as_secs_f32()
			};
			if delta > 1.0 {
				if animation.oneshot {
					if animation_ix >= self.animations.len() - 1 {
						done = true;
					} else {
						state.start = Some(frame.time);
						state.animation_ix += 1;
					}
					delta = 1.0;
				} else if animation.duration.is_zero() {
					done = true;
					delta = 1.0;
				} else {
					delta %= 1.0;
				}
			}
		}
		let delta = (animation.easing)(delta);

		debug_assert!(
			(0.0..=1.0).contains(&delta),
			"delta should always be between 0 and 1"
		);

		((self.render)(animation_ix, delta), done)
	}
}

impl Debug for RenderAnimation {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("RenderAnimation")
			.field("id", &self.id)
			.field("animations", &self.animations)
			.finish_non_exhaustive()
	}
}

mod easing {
	use std::f32::consts::PI;

	/// The linear easing function, or delta itself.
	#[must_use]
	pub fn linear(delta: f32) -> f32 {
		delta
	}

	/// The quadratic easing function, delta * delta.
	#[must_use]
	pub fn quadratic(delta: f32) -> f32 {
		delta * delta
	}

	/// The quadratic ease-in-out function, which starts and ends slowly but speeds up in the middle.
	#[must_use]
	pub fn ease_in_out(delta: f32) -> f32 {
		if delta < 0.5 {
			2.0 * delta * delta
		} else {
			let x = -2.0 * delta + 2.0;
			1.0 - x * x / 2.0
		}
	}

	/// The Quint ease-out function, which starts quickly and decelerates to a stop.
	pub fn ease_out_quint() -> impl Fn(f32) -> f32 {
		move |delta| 1.0 - (1.0 - delta).powi(5)
	}

	/// Apply the given easing function, first in the forward direction and then in the reverse direction.
	pub fn bounce(easing: impl Fn(f32) -> f32) -> impl Fn(f32) -> f32 {
		move |delta| {
			if delta < 0.5 {
				easing(delta * 2.0)
			} else {
				easing((1.0 - delta) * 2.0)
			}
		}
	}

	/// A custom easing function for pulsating alpha that slows down as it approaches 0.1.
	pub fn pulsating_between(min: f32, max: f32) -> impl Fn(f32) -> f32 {
		let range = max - min;

		move |delta| {
			// Use a combination of sine and cubic functions for a more natural breathing rhythm
			let t = (delta * 2.0 * PI).sin();
			let breath = f32::midpoint(t * t * t, t);

			// Map the breath to our desired alpha range
			let normalized_alpha = f32::midpoint(breath, 1.0);

			min + (normalized_alpha * range)
		}
	}
}
