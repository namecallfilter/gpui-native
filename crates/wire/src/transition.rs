use crate::prop::PropId;
use crate::records::{Records, RecordsBuf, records};
use crate::value::{wire_enum, wire_struct};

wire_enum! {
	/// How a transition moves its prop.
	pub enum TimingKind {
		/// Over a duration, along an easing curve.
		Tween = 0,
		/// As a spring pulls it.
		Spring = 1,
	}
}

wire_struct! {
	/// How a node's prop moves to each new value that it is given, instead of taking it at once.
	/// The fields of the kind of timing that the transition does not have are 0.
	Transition {
		prop: PropId,
		kind: TimingKind,
		/// How long a tween takes, in milliseconds.
		duration: f32,
		/// The first control point of a tween's easing, as CSS's `cubic-bezier()` takes it: a
		/// cubic Bézier curve from (0, 0) to (1, 1) of the part of the change made by each part of
		/// the duration. Each x is from 0 to 1.
		x1: f32,
		y1: f32,
		/// The second control point of a tween's easing.
		x2: f32,
		y2: f32,
		/// How stiff a spring is, above 0, for a prop that weighs 1.
		stiffness: f32,
		/// A spring's damping as a part of the damping that stops it soonest without overshooting,
		/// above 0. A spring with less than 1 overshoots its target.
		damping_ratio: f32,
	}
}

/// The transitions of a node's props, at most one for each prop.
pub type Transitions<'text> = Records<'text, Transition>;

/// The transitions of a node's props as an engine keeps them, which is as it sends them.
pub type TransitionsBuf = RecordsBuf<Transition>;

records!(Transition);
