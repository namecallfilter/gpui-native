use crate::batch::ValueId;
use crate::records::{Records, RecordsBuf, records};
use crate::timing::Timing;
use crate::value::{wire_enum, wire_struct};
use crate::value_source::Axis;

wire_enum! {
	/// What the travel of a [`Drag`] is measured in.
	pub enum TravelUnit {
		/// Density-independent pixels.
		Dp = 0,
		/// The size along the drag's axis of the node that declares it, where 1 is all of it.
		OwnSize = 1,
	}
}

/// The numbers that a [`Drag`] settles its value at, in ascending order.
pub type SnapPoints<'text> = Records<'text, f32>;

/// [`SnapPoints`] as an engine keeps them, which is as it sends them.
pub type SnapPointsBuf = RecordsBuf<f32>;

records!(f32);

wire_struct! {
	/// A drag that a node declares. Once a touch that comes down on the node moves past touch slop
	/// along `axis`, the host takes the touch and moves `value` as far as the finger moves, from
	/// `min` to `max`. When the finger lifts, the host settles the value with `settle` on the snap
	/// point that where it is and the fling choose, or leaves it where it is if there are none,
	/// and tells the app where it came to rest.
	Drag<'text> {
		axis: Axis,
		/// A free value.
		value: ValueId,
		/// The least number the finger moves the value to. It is finite and no more than `max`.
		min: f32,
		max: f32,
		travel_unit: TravelUnit,
		/// How far the finger moves along `axis` to take the value from `min` to `max`, in
		/// `travel_unit`s, which is finite and not 0. Moving right or down raises the value if it
		/// is positive, and moving left or up does if it is negative.
		travel: f32,
		/// From `min` to `max`, each above the one before. With none, the value stays where the
		/// finger left it.
		snap_points: SnapPoints<'text>,
		/// How the value moves to a snap point. A spring starts at the speed the finger left it at.
		settle: Timing,
	}
}
