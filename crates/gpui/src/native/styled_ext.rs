use crate::{DefiniteLength, Styled};

/// What this engine adds to [`Styled`]: transforms, which move, scale and turn where an element is
/// drawn without changing its layout.
///
/// An element is scaled and turned about its center, and then moved by its translation. A scale
/// that is not a finite number draws nothing. A touch goes to where the element is drawn. Android gives a view no touch outside its parent, so an
/// element that moves far is put in a parent that covers where it goes.
pub trait StyledExt: Styled {
	/// Draw the element `x` right of where it is laid out: a length, or a fraction of the
	/// element's own width, which the host reads on each layout.
	#[must_use]
	fn translate_x(mut self, x: impl Into<DefiniteLength>) -> Self {
		self.style().translate.x = Some(x.into());
		self
	}

	/// Draw the element `y` down from where it is laid out: a length, or a fraction of the
	/// element's own height, which the host reads on each layout.
	#[must_use]
	fn translate_y(mut self, y: impl Into<DefiniteLength>) -> Self {
		self.style().translate.y = Some(y.into());
		self
	}

	/// Draw the element `scale` times its size.
	#[must_use]
	fn scale(self, scale: f32) -> Self {
		self.scale_x(scale).scale_y(scale)
	}

	/// Draw the element `scale` times its width.
	#[must_use]
	fn scale_x(mut self, scale: f32) -> Self {
		self.style().scale.width = Some(scale);
		self
	}

	/// Draw the element `scale` times its height.
	#[must_use]
	fn scale_y(mut self, scale: f32) -> Self {
		self.style().scale.height = Some(scale);
		self
	}

	/// Draw the element turned `degrees` clockwise.
	#[must_use]
	fn rotate(mut self, degrees: f32) -> Self {
		self.style().rotate = Some(degrees);
		self
	}
}

impl<E: Styled> StyledExt for E {}
