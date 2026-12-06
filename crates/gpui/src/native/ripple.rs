use crate::{Hsla, InteractiveElement};

/// What this engine adds to [`InteractiveElement`]: Android's ripple.
pub trait RippleElement: InteractiveElement {
	/// Have Android draw its ripple in the given color over the element while it is pressed,
	/// within the element's corners.
	///
	/// The element is pressed as [`active`](crate::StatefulInteractiveElement::active) says, and
	/// like an element with an active style, one with a ripple is pressed without click listeners.
	/// A touch does not press an element that scrolls.
	#[must_use]
	fn ripple(mut self, color: impl Into<Hsla>) -> Self {
		self.interactivity().press.ripple = Some(color.into());
		self
	}
}

impl<E: InteractiveElement> RippleElement for E {}
