use crate::{DefiniteLength, Pixels, Styled};

/// What this engine adds to [`Styled`]: transforms, which move, scale and turn where an element is
/// drawn without changing its layout, and elevation, which casts a shadow under it.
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

	/// Raise the element `elevation` above its parent, which casts a shadow under it, past its
	/// bounds, from its corners, as a light above the window lights it. The element is drawn in
	/// its place among its siblings all the same, so one after it is drawn over it and its shadow,
	/// and its parent cuts the shadow where the parent ends, as it cuts anything in it.
	///
	/// Android draws the shadow from Android 10 on, and only on a canvas that the GPU draws, as a
	/// window's is, and not on one that draws into a bitmap.
	#[must_use]
	fn elevation(mut self, elevation: Pixels) -> Self {
		self.style().elevation = Some(elevation);
		self
	}

	/// Sets the space added between the letters of this element's text: a length, or a fraction
	/// of the text's size. A length in pixels or rems grows with the text as the system's font scale
	/// does, as a letter spacing in sp does.
	///
	/// This value cascades to its child elements.
	#[must_use]
	fn letter_spacing(mut self, spacing: impl Into<DefiniteLength>) -> Self {
		self.text_style()
			.get_or_insert_with(Default::default)
			.letter_spacing = Some(spacing.into());
		self
	}
}

impl<E: Styled> StyledExt for E {}
