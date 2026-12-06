//! Canvases whose drawing follows a driven value, which GPUI has no need of on a desktop, where
//! the app thread draws every frame.

use std::iter;

use gpui_native_wire::{DisplayListBuf, DrawingsBuf, Interval};

use super::{CubicBezier, DrivenValue, ElementBinding};
use crate::element::PaintCanvas;
use crate::{App, Bounds, Canvas, Entity, Pixels, Size, Window};

/// The stops of a [`driven_canvas`]: numbers of its value, each with what the canvas draws there,
/// and the easing of each interval between neighboring stops.
#[derive(Debug, Clone, PartialEq)]
pub struct DrawingStops<S> {
	stops: Vec<(f32, S)>,
	/// The easing of each interval, from the first.
	easings: Vec<CubicBezier>,
}

impl<S> DrawingStops<S> {
	/// Two stops, `from` and `to`, each a number of the value and what the canvas draws there, and
	/// the easing of the interval between them.
	///
	/// # Panics
	///
	/// Panics if a number is not finite, or if `to`'s is not above `from`'s.
	#[must_use]
	pub fn new(from: (f32, S), to: (f32, S), easing: CubicBezier) -> Self {
		let mut stops = Self {
			stops: Vec::new(),
			easings: vec![easing],
		};
		stops.push(from);
		stops.push(to);
		stops
	}

	/// These stops and then `to`, with `easing` for the interval between the last of these and
	/// `to`.
	///
	/// # Panics
	///
	/// Panics if `to`'s number is not a finite number above the last stop's.
	#[must_use]
	pub fn then(mut self, to: (f32, S), easing: CubicBezier) -> Self {
		self.push(to);
		self.easings.push(easing);
		self
	}

	/// The drawings of these stops, with each end of each interval drawn by `draw`, which is given
	/// the stop at that end and the one at the interval's other end.
	fn drawings(&self, mut draw: impl FnMut(&S, &S) -> DisplayListBuf) -> DrawingsBuf {
		let Self { stops, easings } = self;
		let ends = iter::zip(stops, &stops[1..]);
		let mut drawings: Option<DrawingsBuf> = None;
		for (((_, from), (end, to)), easing) in iter::zip(ends, easings) {
			let first = draw(from, to);
			let second = draw(to, from);
			let interval = Interval {
				easing: easing.to_easing(),
				from: first.as_list(),
				to: second.as_list(),
				end: *end,
			};
			match &mut drawings {
				Some(drawings) => drawings.push(interval),
				None => drawings = Some(DrawingsBuf::new(stops[0].0, interval)),
			}
		}
		drawings.expect("drawing stops have at least two stops")
	}

	fn push(&mut self, stop: (f32, S)) {
		let above = self.stops.last().is_none_or(|&(last, _)| stop.0 > last);
		assert!(
			stop.0.is_finite() && above,
			"each stop's number is finite and above the one before"
		);
		self.stops.push(stop);
	}
}

/// One end of an interval between two neighboring stops of a [`driven_canvas`], which its
/// closures draw.
#[derive(Debug)]
pub struct IntervalEnd<'a, S> {
	/// What the canvas draws at this end.
	pub stop: &'a S,
	/// What it draws at the interval's other end. The canvas moves between the two ends only when
	/// their drawings match, so a stop between two intervals can be drawn to match each neighbor.
	pub neighbor: &'a S,
}

impl<S> Clone for IntervalEnd<'_, S> {
	fn clone(&self) -> Self {
		*self
	}
}

impl<S> Copy for IntervalEnd<'_, S> {}

/// A canvas whose drawing follows `value` on the frame the value changes, whether or not the app
/// thread is free, as a prop bound to it does.
///
/// `stops` builds, from the canvas's size, numbers of the value, each with what the canvas draws
/// there, so that a stop can be where a shape that is a length from an edge comes or goes. The size
/// can be zero along either axis, as for a canvas whose style or parent gives it no width. Between
/// two neighboring stops the host moves the canvas from the drawing at one to the drawing at the
/// other along the interval's easing, number by number and color by color, when the two match
/// as [`Animated::Drawing`](super::Animated::Drawing) says. When they do not, it shows the first
/// for the first half of the eased interval and the second for the rest. Before the first stop
/// it shows the drawing at the first stop, and after the last stop the drawing at the last.
///
/// The other closures draw each end of each interval, as [`canvas`](crate::canvas)'s draw the
/// canvas: `prepaint` is given the end, and `paint` what `prepaint` returned. Each end is drawn for
/// its interval, so neighboring intervals need not match each other: a stop between two intervals
/// is drawn once beside each neighbor, and a shape can morph from A into B and then from B into C.
/// The closures run in each render of the canvas once its size is known: `stops` once, and the
/// others twice for each interval. A render at a new size builds the stops again and sends their
/// drawings, and a value in the middle of a move goes on moving. Until the size is known the
/// canvas builds no stops and draws nothing, but follows `value` all the same, so a looping value
/// runs from the first frame that shows the canvas.
///
/// The canvas's drawing has no transition.
///
/// # Panics
///
/// The render that builds the stops panics where [`DrawingStops`] does, on a number that is not
/// finite or not above the one before. A debug build panics when it renders a canvas bound to a
/// value that has a transition of its drawing.
pub fn driven_canvas<S: 'static, T>(
	value: &Entity<DrivenValue>, stops: impl 'static + FnOnce(Size<Pixels>) -> DrawingStops<S>,
	prepaint: impl 'static + Fn(Bounds<Pixels>, IntervalEnd<'_, S>, &mut Window, &mut App) -> T,
	paint: impl 'static + Fn(Bounds<Pixels>, T, &mut Window, &mut App),
) -> Canvas<T> {
	let record = move |size: Size<Pixels>, window: &mut Window, cx: &mut App| {
		stops(size).drawings(|stop, neighbor| {
			let end = IntervalEnd { stop, neighbor };
			let paint_end = |bounds, window: &mut Window, cx: &mut App| {
				let prepainted = prepaint(bounds, end, window, cx);
				paint(bounds, prepainted, window, cx);
			};
			window.record(size, paint_end, cx)
		})
	};
	Canvas::new(PaintCanvas::Driven(DrivenPaint {
		value: value.clone(),
		record: Box::new(record),
	}))
}

/// What a canvas bound to a value draws with.
pub(crate) struct DrivenPaint {
	value: Entity<DrivenValue>,
	record: Box<RecordDrawings>,
}

type RecordDrawings = dyn FnOnce(Size<Pixels>, &mut Window, &mut App) -> DrawingsBuf;

impl DrivenPaint {
	/// The binding of the canvas's drawing to its value, drawn at `size`, or drawing nothing while
	/// its size is not known. Binding the canvas before it is drawn has the host run a looping
	/// value from the first frame that shows the canvas, as it does for any other node bound to it.
	pub(crate) fn bind(
		self, size: Option<Size<Pixels>>, window: &mut Window, cx: &mut App,
	) -> ElementBinding {
		let drawings = if let Some(size) = size {
			(self.record)(size, window, cx)
		} else {
			let blank = DisplayListBuf::default();
			DrawingsBuf::new(0., Interval {
				easing: CubicBezier::LINEAR.to_easing(),
				from: blank.as_list(),
				to: blank.as_list(),
				end: 1.,
			})
		};
		ElementBinding::drawings(self.value, drawings)
	}
}
