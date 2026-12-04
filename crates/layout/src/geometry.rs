/// A width and a height.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Default)]
pub struct Size<T> {
	pub width: T,
	pub height: T,
}

/// A length at each edge of a box.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Default)]
pub struct Edges<T> {
	pub top: T,
	pub right: T,
	pub bottom: T,
	pub left: T,
}

/// The room the content of a measured node has along one axis, in pixels. The node's padding is
/// already taken off.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Constraint {
	/// The content can be up to this long.
	AtMost(f32),
	/// The content is made as short as it can be, for text by breaking every line it can.
	MinContent,
	/// Nothing limits the content.
	MaxContent,
}

/// Where a node's view goes inside its parent's view, in whole pixels.
#[derive(Debug, Clone, Copy, PartialEq, Default)]
pub struct Frame {
	pub x: f32,
	pub y: f32,
	pub width: f32,
	pub height: f32,
}
