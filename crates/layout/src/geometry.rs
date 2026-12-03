/// A width and a height.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Default)]
pub struct Size<T> {
	pub width: T,
	pub height: T,
}

/// What layout already knows about one axis of a node that the host is asked to measure, in
/// pixels.
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Constraint {
	/// The node is this long.
	Exactly(f32),
	/// The node can be up to this long.
	AtMost(f32),
	/// The node is as short as its content can be made, for text by breaking every line it can.
	MinContent,
	/// The node is as long as its content is with nothing limiting it.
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
