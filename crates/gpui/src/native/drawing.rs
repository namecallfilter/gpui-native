use crate::{Background, LinearColorStop, Pixels, Point, Size, point, px, size};

/// What this engine adds to [`Window`](crate::Window) for drawing in a
/// [`canvas`](crate::canvas): drawing in other coordinates, as a group.
pub trait TransformedDrawing {
	/// Invoke the given function with what it paints drawn in the coordinates `transform` makes
	/// of those around it: a point is scaled about their origin, then rotated about it, then
	/// translated. Transforms inside it apply first, and a content mask inside it is in its
	/// coordinates.
	///
	/// Every number of the transform is in the display list the canvas sends, so a list that
	/// differs from another only in these numbers has the same commands.
	///
	/// # Panics
	///
	/// Panics outside of a canvas's closures.
	fn with_transform<R>(&mut self, transform: Transform, f: impl FnOnce(&mut Self) -> R) -> R;
}

/// A change of the coordinates that what a canvas draws is in: a point is scaled about the
/// origin, then rotated about it, then moved by the translation. The default changes nothing.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Transform {
	/// How far the origin moves.
	pub translation: Point<Pixels>,
	/// In degrees, clockwise.
	pub rotation: f32,
	/// How many times larger along each axis.
	pub scale: Size<f32>,
}

impl Default for Transform {
	fn default() -> Self {
		Self {
			translation: point(px(0.), px(0.)),
			rotation: 0.,
			scale: size(1., 1.),
		}
	}
}

/// Creates a background that is a gradient out from `center`, in a circle: an element's, or what a
/// path is painted with.
///
/// `center` is in fractions of the width and the height of the box the gradient fills, which are
/// the path's bounds for a path, and `radius` is a fraction of the box's shorter side. A stop's
/// percentage is how far out from the center it is, where 1.0 is at the radius. So a gradient with
/// the center `point(0.5, 0.5)`, the radius 0.5 and stops at 0.0 and 1.0 goes from the middle of a
/// square to the middles of its sides, and has its last color in the corners. It is mixed in sRGB
/// whatever color space it is given.
#[must_use]
pub fn radial_gradient(
	center: Point<f32>, radius: f32, from: impl Into<LinearColorStop>,
	to: impl Into<LinearColorStop>,
) -> Background {
	Background::radial_gradient(center, radius, from.into(), to.into())
}

/// What this engine adds to [`PathBuilder`](crate::PathBuilder): a stroke that shows only part
/// of its path.
pub trait StrokeTrim {
	/// Show only the part of the stroke from `start` to `end`, as fractions of the path's length
	/// over all of its subpaths in turn: 0 is where it starts and 1 where it ends. Each is clamped
	/// to that range, and a start past the end shows nothing. Dashes start where the part shown
	/// does. A fill is not trimmed.
	#[must_use]
	fn trim(self, start: f32, end: f32) -> Self;
}
