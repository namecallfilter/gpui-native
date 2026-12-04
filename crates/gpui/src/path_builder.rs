// Adapted from gpui 0.2.2, `src/path_builder.rs`.

use std::error::Error;
use std::f32::consts::TAU;
use std::fmt::{self, Debug, Display, Formatter};

use gpui_native_wire::{self as wire, DisplayListBuf, Segment};
pub use gpui_native_wire::{FillRule, LineCap, LineJoin};

use crate::color::BackgroundTag;
use crate::native::StrokeTrim;
use crate::node_props::rgba;
use crate::{Background, Bounds, Pixels, Point, Size, point, px, size};

/// Style of the [`PathBuilder`].
#[derive(Debug, Clone, Copy, PartialEq)]
pub enum PathStyle {
	/// Stroke style.
	Stroke(StrokeOptions),
	/// Fill style.
	Fill(FillOptions),
}

/// How a path is filled.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct FillOptions {
	/// Which points are inside the path.
	pub fill_rule: FillRule,
}

impl FillOptions {
	/// The rule a fill has unless it is given another.
	pub const DEFAULT_FILL_RULE: FillRule = FillRule::EvenOdd;

	/// A fill with the even-odd rule.
	#[must_use]
	pub const fn even_odd() -> Self {
		Self {
			fill_rule: FillRule::EvenOdd,
		}
	}

	/// A fill with the non-zero rule.
	#[must_use]
	pub const fn non_zero() -> Self {
		Self {
			fill_rule: FillRule::NonZero,
		}
	}

	/// These options with `fill_rule`.
	#[must_use]
	pub const fn with_fill_rule(mut self, fill_rule: FillRule) -> Self {
		self.fill_rule = fill_rule;
		self
	}
}

impl Default for FillOptions {
	fn default() -> Self {
		Self {
			fill_rule: Self::DEFAULT_FILL_RULE,
		}
	}
}

/// How a path is stroked.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct StrokeOptions {
	/// What the stroke ends in, at the ends of a subpath that is not closed and of each dash.
	pub line_cap: LineCap,
	/// What the stroke draws on the outside of a corner.
	pub line_join: LineJoin,
	/// The width of the stroke, in pixels.
	pub line_width: f32,
	/// How far a miter can reach from its corner, in halves of the width, before the corner is
	/// beveled instead.
	pub miter_limit: f32,
}

impl StrokeOptions {
	/// The cap a stroke has unless it is given another.
	pub const DEFAULT_LINE_CAP: LineCap = LineCap::Butt;
	/// The join a stroke has unless it is given another.
	pub const DEFAULT_LINE_JOIN: LineJoin = LineJoin::Miter;
	/// The width a stroke has unless it is given another.
	pub const DEFAULT_LINE_WIDTH: f32 = 1.;
	/// The miter limit a stroke has unless it is given another.
	pub const DEFAULT_MITER_LIMIT: f32 = 4.;

	/// These options with `width`.
	#[must_use]
	pub const fn with_line_width(mut self, width: f32) -> Self {
		self.line_width = width;
		self
	}

	/// These options with `cap` at both ends.
	#[must_use]
	pub const fn with_line_cap(mut self, cap: LineCap) -> Self {
		self.line_cap = cap;
		self
	}

	/// These options with `join`.
	#[must_use]
	pub const fn with_line_join(mut self, join: LineJoin) -> Self {
		self.line_join = join;
		self
	}

	/// These options with `limit`.
	#[must_use]
	pub const fn with_miter_limit(mut self, limit: f32) -> Self {
		self.miter_limit = limit;
		self
	}
}

impl Default for StrokeOptions {
	fn default() -> Self {
		Self {
			line_cap: Self::DEFAULT_LINE_CAP,
			line_join: Self::DEFAULT_LINE_JOIN,
			line_width: Self::DEFAULT_LINE_WIDTH,
			miter_limit: Self::DEFAULT_MITER_LIMIT,
		}
	}
}

/// Why a [`PathBuilder`] could not build its path.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum PathError {
	/// A point, length or factor of the path is infinite or not a number.
	NotFinite,
	/// The stroke is narrower than nothing, or its miter limit is less than 1.
	OutOfRange,
}

impl Display for PathError {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		match self {
			Self::NotFinite => write!(f, "a number of the path is infinite or not a number"),
			Self::OutOfRange => write!(
				f,
				"the stroke is narrower than nothing or its miter limit is less than 1"
			),
		}
	}
}

impl Error for PathError {}

/// A [`Path`] builder.
///
/// The path is in the pixels of the canvas it is painted in, from its top left corner. Its
/// segments are kept as they are given: the host draws a curve or an arc as smoothly as the
/// screen needs, so there is no tolerance.
#[derive(Debug, Clone)]
pub struct PathBuilder {
	/// In the coordinates the transform is applied to.
	segments: Vec<Segment>,
	/// Where the next segment starts.
	current: Point<Pixels>,
	/// Where the open subpath started, which closing it goes back to.
	start: Point<Pixels>,
	/// Whether a subpath is open: a segment that is not a move adds to it, and one that comes
	/// when none is open starts one at the current point.
	open: bool,
	transform: Affine,
	/// [`PathStyle`] of the [`PathBuilder`].
	pub style: PathStyle,
	dash_array: Option<Vec<Pixels>>,
	/// The fractions of the path's length that a stroke starts and ends at.
	trim: (f32, f32),
}

impl Default for PathBuilder {
	fn default() -> Self {
		Self {
			segments: Vec::new(),
			current: Point::default(),
			start: Point::default(),
			open: false,
			transform: Affine::IDENTITY,
			style: PathStyle::Fill(FillOptions::default()),
			dash_array: None,
			trim: (0., 1.),
		}
	}
}

impl PathBuilder {
	/// Creates a new [`PathBuilder`] to build a Stroke path.
	#[must_use]
	pub fn stroke(width: Pixels) -> Self {
		Self {
			style: PathStyle::Stroke(StrokeOptions::default().with_line_width(width.into())),
			..Self::default()
		}
	}

	/// Creates a new [`PathBuilder`] to build a Fill path, with the even-odd rule.
	#[must_use]
	pub fn fill() -> Self {
		Self::default()
	}

	/// Sets the style of the [`PathBuilder`].
	#[must_use]
	pub fn with_style(self, style: PathStyle) -> Self {
		Self { style, ..self }
	}

	/// Sets the dash array of the [`PathBuilder`]: lengths that are drawn and left out in turn,
	/// starting with one that is drawn. An odd number of them is repeated: 5, 3, 2 is 5, 3, 2, 5,
	/// 3, 2. A stroke with no lengths, a negative one or ones that add up to nothing is solid.
	///
	/// See [MDN](https://developer.mozilla.org/en-US/docs/Web/SVG/Reference/Attribute/stroke-dasharray).
	#[must_use]
	pub fn dash_array(mut self, dash_array: &[Pixels]) -> Self {
		let mut array = dash_array.to_vec();
		if dash_array.len() % 2 == 1 {
			array.extend_from_slice(dash_array);
		}
		self.dash_array = Some(array);
		self
	}

	/// Move the current point to the given point.
	pub fn move_to(&mut self, to: Point<Pixels>) {
		self.segments.push(Segment::MoveTo {
			x: to.x.into(),
			y: to.y.into(),
		});
		self.current = to;
		self.start = to;
		self.open = true;
	}

	/// Draw a straight line from the current point to the given point.
	pub fn line_to(&mut self, to: Point<Pixels>) {
		self.add(
			Segment::LineTo {
				x: to.x.into(),
				y: to.y.into(),
			},
			to,
		);
	}

	/// Draw a curve from the current point to the given point, using the given control point.
	pub fn curve_to(&mut self, to: Point<Pixels>, ctrl: Point<Pixels>) {
		self.add(
			Segment::QuadTo {
				control_x: ctrl.x.into(),
				control_y: ctrl.y.into(),
				x: to.x.into(),
				y: to.y.into(),
			},
			to,
		);
	}

	/// Adds a cubic Bézier to the [`Path`] given its two control points
	/// and its end point.
	pub fn cubic_bezier_to(
		&mut self, to: Point<Pixels>, control_a: Point<Pixels>, control_b: Point<Pixels>,
	) {
		self.add(
			Segment::CubicTo {
				control_a_x: control_a.x.into(),
				control_a_y: control_a.y.into(),
				control_b_x: control_b.x.into(),
				control_b_y: control_b.y.into(),
				x: to.x.into(),
				y: to.y.into(),
			},
			to,
		);
	}

	/// Adds an elliptical arc, as an SVG path's `A` command does: from the current point to
	/// `to`, along an ellipse with the radii `radii` that is turned `x_rotation` degrees
	/// clockwise, the larger of the two arcs that fit if `large_arc`, going clockwise if
	/// `sweep`.
	///
	/// The arc is four cubic Béziers, whatever its numbers, so that two paths built from the
	/// same calls have the same segments. Radii too small to reach `to` are scaled up until
	/// they do, and an arc with a radius of zero, or that ends where it starts, is a straight
	/// line.
	#[expect(
		clippy::fn_params_excessive_bools,
		reason = "GPUI's signature, whose flags are those of an SVG arc"
	)]
	pub fn arc_to(
		&mut self, radii: Point<Pixels>, x_rotation: Pixels, large_arc: bool, sweep: bool,
		to: Point<Pixels>,
	) {
		let from = self.current;
		let flags = ArcFlags { large_arc, sweep };
		let quarters = match Arc::new(from, radii, x_rotation.into(), flags, to) {
			Some(arc) => arc.quarters(),
			None => straight_quarters(from, to),
		};
		for (index, [control_a, control_b, end]) in quarters.into_iter().enumerate() {
			let end = if index == 3 { to } else { end };
			self.cubic_bezier_to(end, control_a, control_b);
		}
	}

	/// Adds a polygon.
	pub fn add_polygon(&mut self, points: &[Point<Pixels>], closed: bool) {
		let Some((&first, rest)) = points.split_first() else {
			return;
		};
		self.move_to(first);
		for &point in rest {
			self.line_to(point);
		}
		if closed {
			self.close();
		}
	}

	/// Close the current sub-path.
	pub fn close(&mut self) {
		if self.open {
			self.segments.push(Segment::Close);
			self.current = self.start;
			self.open = false;
		}
	}

	/// Applies a translation to the path, after the transforms given before it.
	pub fn translate(&mut self, to: Point<Pixels>) {
		self.transform = self.transform.then(Affine::translation(to));
	}

	/// Applies a scale to the path, after the transforms given before it.
	pub fn scale(&mut self, scale: f32) {
		self.transform = self.transform.then(Affine::scale(scale));
	}

	/// Applies a rotation to the path, after the transforms given before it.
	///
	/// The `angle` is in degrees, clockwise.
	pub fn rotate(&mut self, angle: f32) {
		self.transform = self.transform.then(Affine::rotation(angle));
	}

	/// Builds into a [`Path`].
	///
	/// # Errors
	///
	/// Fails if a point, length or factor of the path is infinite or not a number, or if a stroke
	/// is narrower than nothing or has a miter limit of less than 1.
	pub fn build(self) -> Result<Path<Pixels>, PathError> {
		let Self {
			mut segments,
			transform,
			style,
			dash_array,
			trim,
			..
		} = self;
		for segment in &mut segments {
			*segment = transform.segment(*segment);
		}
		if !segments.iter().all(is_finite) {
			return Err(PathError::NotFinite);
		}
		let bounds = covered(&segments);
		let (outline, bounds) = match style {
			PathStyle::Fill(options) => (Outline::Fill(options.fill_rule), bounds),
			PathStyle::Stroke(options) => {
				let (trim_start, trim_end) = trim;
				let numbers = [
					options.line_width,
					options.miter_limit,
					trim_start,
					trim_end,
				];
				let dash_array = dash_array.unwrap_or_default();
				let dashes = dash_array.iter().map(|&dash| f32::from(dash));
				if !numbers
					.into_iter()
					.chain(dashes.clone())
					.all(f32::is_finite)
				{
					return Err(PathError::NotFinite);
				}
				if options.line_width < 0. || options.miter_limit < 1. {
					return Err(PathError::OutOfRange);
				}
				let mut dashes: Vec<f32> = dashes.collect();
				if dashes.iter().any(|&dash| dash < 0.) || dashes.iter().sum::<f32>() <= 0. {
					dashes.clear();
				}
				let stroke = wire::Stroke {
					width: options.line_width,
					cap: options.line_cap,
					join: options.line_join,
					miter_limit: options.miter_limit,
					trim_start: trim_start.clamp(0., 1.),
					trim_end: trim_end.clamp(0., 1.),
				};
				let half_width = px(options.line_width / 2.);
				let bounds = bounds.dilate(half_width);
				(Outline::Stroke { stroke, dashes }, bounds)
			}
		};
		Ok(Path {
			segments,
			outline,
			bounds,
		})
	}

	/// Adds `segment`, which ends at `to`, to the open subpath, or to one it starts at the
	/// current point.
	fn add(&mut self, segment: Segment, to: Point<Pixels>) {
		if !self.open {
			self.move_to(self.current);
		}
		self.segments.push(segment);
		self.current = to;
	}
}

impl StrokeTrim for PathBuilder {
	fn trim(mut self, start: f32, end: f32) -> Self {
		self.trim = (start, end);
		self
	}
}

/// A path of lines and curves, filled or stroked, that [`Window::paint_path`](crate::Window)
/// paints. A [`PathBuilder`] builds it.
#[derive(Debug, Clone, PartialEq)]
pub struct Path<P: Clone + Debug + Default + PartialEq> {
	segments: Vec<Segment>,
	outline: Outline,
	/// What the path covers, which a gradient that paints it spans.
	bounds: Bounds<P>,
}

/// How a path's segments are drawn.
#[derive(Debug, Clone, PartialEq)]
enum Outline {
	Fill(FillRule),
	Stroke {
		stroke: wire::Stroke,
		dashes: Vec<f32>,
	},
}

impl Path<Pixels> {
	/// Adds the command that paints the path with `background` to `list`. A pattern paints
	/// nothing, and so does a path that covers nothing: one whose bounds have no area, or a stroke
	/// with no width, which Android would draw a pixel wide.
	pub(crate) fn paint(self, background: &Background, list: &mut DisplayListBuf) {
		let Size { width, height } = self.bounds.size;
		let no_width =
			matches!(&self.outline, Outline::Stroke { stroke, .. } if stroke.width <= 0.);
		if width <= px(0.) || height <= px(0.) || no_width {
			return;
		}
		let Some(paint) = paint(background, &self.bounds) else {
			return;
		};
		match self.outline {
			Outline::Fill(rule) => list.fill(rule, paint, &self.segments),
			Outline::Stroke { stroke, dashes } => {
				list.stroke(&stroke, &dashes, paint, &self.segments);
			}
		}
	}
}

/// What paints a path in `bounds` with `background`, or `None` for a pattern.
///
/// A gradient is placed in `bounds` as GPUI's shaders place it: its angle is turned as the bounds
/// are stretched from a square, it spans the bounds along whichever of their sides that direction
/// is closer to, and its stops are where along that span its colors are.
fn paint(background: &Background, bounds: &Bounds<Pixels>) -> Option<wire::Paint> {
	match background.tag {
		BackgroundTag::Solid => Some(wire::Paint::Solid(rgba(background.solid))),
		BackgroundTag::LinearGradient => {
			let [from, to] = background.colors;
			let Bounds { origin, size } = *bounds;
			let (width, height) = (f32::from(size.width), f32::from(size.height));
			// GPUI's angles are CSS's: 0 points up and they turn clockwise.
			let angle = (background.gradient_angle_or_pattern_height % 360. - 90.).to_radians();
			let (mut x, mut y) = (angle.cos(), angle.sin());
			if width > height {
				y *= height / width;
			} else if height > 0. {
				x *= width / height;
			}
			let span = if x.abs() > y.abs() { width } else { height };
			let length = x.hypot(y);
			let (x, y) = (x / length * span, y / length * span);
			let start_x = f32::from(origin.x) + (width - x) / 2.;
			let start_y = f32::from(origin.y) + (height - y) / 2.;
			Some(wire::Paint::LinearGradient(wire::LinearGradient {
				start_x: start_x + x * from.percentage,
				start_y: start_y + y * from.percentage,
				start_color: rgba(from.color),
				end_x: start_x + x * to.percentage,
				end_y: start_y + y * to.percentage,
				end_color: rgba(to.color),
			}))
		}
		BackgroundTag::PatternSlash => None,
	}
}

fn is_finite(segment: &Segment) -> bool {
	points(*segment)
		.iter()
		.flatten()
		.all(|(x, y)| x.is_finite() && y.is_finite())
}

/// The points of `segment`, its end last.
fn points(segment: Segment) -> [Option<(f32, f32)>; 3] {
	match segment {
		Segment::MoveTo { x, y } | Segment::LineTo { x, y } => [None, None, Some((x, y))],
		Segment::QuadTo {
			control_x,
			control_y,
			x,
			y,
		} => [None, Some((control_x, control_y)), Some((x, y))],
		Segment::CubicTo {
			control_a_x,
			control_a_y,
			control_b_x,
			control_b_y,
			x,
			y,
		} => [
			Some((control_a_x, control_a_y)),
			Some((control_b_x, control_b_y)),
			Some((x, y)),
		],
		Segment::Close => [None; 3],
	}
}

/// The smallest bounds that hold each line and curve of `segments`, or empty bounds at the
/// origin if they have none. A move that no line or curve follows covers nothing.
fn covered(segments: &[Segment]) -> Bounds<Pixels> {
	let mut covered: Option<(f32, f32, f32, f32)> = None;
	let mut cover = |(x, y): (f32, f32)| {
		let (left, top, right, bottom) = covered.get_or_insert((x, y, x, y));
		*left = left.min(x);
		*top = top.min(y);
		*right = right.max(x);
		*bottom = bottom.max(y);
	};
	let (mut current, mut start) = ((0., 0.), (0., 0.));
	for &segment in segments {
		let from = current;
		match segment {
			Segment::MoveTo { x, y } => {
				start = (x, y);
				current = start;
			}
			Segment::Close => current = start,
			Segment::LineTo { x, y } => {
				current = (x, y);
				cover(from);
				cover(current);
			}
			Segment::QuadTo {
				control_x,
				control_y,
				x,
				y,
			} => {
				current = (x, y);
				let curve = Quad {
					start: from,
					control: (control_x, control_y),
					end: current,
				};
				cover(from);
				cover(current);
				let turns = [curve.turn(|point| point.0), curve.turn(|point| point.1)];
				for turn in turns.into_iter().flatten() {
					cover(curve.at(turn));
				}
			}
			Segment::CubicTo {
				control_a_x,
				control_a_y,
				control_b_x,
				control_b_y,
				x,
				y,
			} => {
				current = (x, y);
				let curve = Cubic {
					start: from,
					control_a: (control_a_x, control_a_y),
					control_b: (control_b_x, control_b_y),
					end: current,
				};
				cover(from);
				cover(current);
				let turns = [curve.turns(|point| point.0), curve.turns(|point| point.1)];
				for turn in turns.into_iter().flatten().flatten() {
					cover(curve.at(turn));
				}
			}
		}
	}
	let (left, top, right, bottom) = covered.unwrap_or_default();
	Bounds::new(
		point(px(left), px(top)),
		size(px(right - left), px(bottom - top)),
	)
}

/// A quadratic Bézier curve.
struct Quad {
	start: (f32, f32),
	control: (f32, f32),
	end: (f32, f32),
}

impl Quad {
	/// Where strictly between its ends the curve turns back along the axis `axis` picks, as the
	/// fraction of the way along it that the curve's parameter is there.
	fn turn(&self, axis: impl Fn((f32, f32)) -> f32) -> Option<f32> {
		let (start, control, end) = (axis(self.start), axis(self.control), axis(self.end));
		inside((start - control) / (start - 2. * control + end))
	}

	fn at(&self, along: f32) -> (f32, f32) {
		let rest = 1. - along;
		let mix = |axis: fn((f32, f32)) -> f32| {
			rest * rest * axis(self.start)
				+ 2. * rest * along * axis(self.control)
				+ along * along * axis(self.end)
		};
		(mix(|point| point.0), mix(|point| point.1))
	}
}

/// A cubic Bézier curve.
struct Cubic {
	start: (f32, f32),
	control_a: (f32, f32),
	control_b: (f32, f32),
	end: (f32, f32),
}

impl Cubic {
	/// Where strictly between its ends the curve turns back along the axis `axis` picks, as
	/// [`Quad::turn`] has it: where its derivative, a quadratic, is zero.
	fn turns(&self, axis: impl Fn((f32, f32)) -> f32) -> [Option<f32>; 2] {
		let (start, control_a) = (axis(self.start), axis(self.control_a));
		let (control_b, end) = (axis(self.control_b), axis(self.end));
		let square = 3. * (control_a - control_b) + end - start;
		let linear = 2. * (start - 2. * control_a + control_b);
		let constant = control_a - start;
		if square == 0. {
			return [inside(-constant / linear), None];
		}
		let root = (linear * linear - 4. * square * constant).sqrt();
		[
			inside((-linear + root) / (2. * square)),
			inside((-linear - root) / (2. * square)),
		]
	}

	fn at(&self, along: f32) -> (f32, f32) {
		let rest = 1. - along;
		let mix = |axis: fn((f32, f32)) -> f32| {
			rest * rest * rest * axis(self.start)
				+ 3. * rest * rest * along * axis(self.control_a)
				+ 3. * rest * along * along * axis(self.control_b)
				+ along * along * along * axis(self.end)
		};
		(mix(|point| point.0), mix(|point| point.1))
	}
}

/// `along`, if it is strictly between 0 and 1, which an infinity or a NaN from a division by
/// zero or a square root of a negative number is not.
fn inside(along: f32) -> Option<f32> {
	(along > 0. && along < 1.).then_some(along)
}

/// An elliptical arc in its center parameterization, from the SVG specification's conversion of
/// an arc between two points: <https://www.w3.org/TR/SVG11/implnote.html#ArcConversionEndpointToCenter>.
struct Arc {
	center: (f32, f32),
	radii: (f32, f32),
	/// The cosine and sine of the ellipse's rotation.
	rotation: (f32, f32),
	/// The angle on the unturned ellipse that the arc starts at, in radians.
	start: f32,
	/// The angle it turns through, in radians: positive is clockwise.
	sweep: f32,
}

/// Which of the four arcs between two points on an ellipse of given radii an arc is.
#[derive(Clone, Copy)]
struct ArcFlags {
	/// The one that turns through more than half a turn, of the two that go that way.
	large_arc: bool,
	/// One that goes clockwise.
	sweep: bool,
}

impl Arc {
	/// The arc, or `None` if it is a straight line: one of its radii is zero, or its ends are
	/// the same point, where the SVG specification leaves the arc out.
	fn new(
		from: Point<Pixels>, radii: Point<Pixels>, x_rotation: f32, flags: ArcFlags,
		to: Point<Pixels>,
	) -> Option<Self> {
		let ArcFlags { large_arc, sweep } = flags;
		let (x1, y1) = (f32::from(from.x), f32::from(from.y));
		let (x2, y2) = (f32::from(to.x), f32::from(to.y));
		let (sin, cos) = x_rotation.to_radians().sin_cos();
		let (mut rx, mut ry) = (f32::from(radii.x).abs(), f32::from(radii.y).abs());
		if rx == 0. || ry == 0. || from == to {
			return None;
		}
		let (dx, dy) = ((x1 - x2) / 2., (y1 - y2) / 2.);
		let x = cos * dx + sin * dy;
		let y = -sin * dx + cos * dy;
		let reach = (x * x) / (rx * rx) + (y * y) / (ry * ry);
		if reach > 1. {
			rx *= reach.sqrt();
			ry *= reach.sqrt();
		}
		let (rx2, ry2, x2_, y2_) = (rx * rx, ry * ry, x * x, y * y);
		let factor = ((rx2 * ry2 - rx2 * y2_ - ry2 * x2_) / (rx2 * y2_ + ry2 * x2_))
			.max(0.)
			.sqrt();
		let factor = if large_arc == sweep { -factor } else { factor };
		let (center_x, center_y) = (factor * rx * y / ry, -factor * ry * x / rx);
		let center = (
			cos * center_x - sin * center_y + f32::midpoint(x1, x2),
			sin * center_x + cos * center_y + f32::midpoint(y1, y2),
		);
		let start_vector = ((x - center_x) / rx, (y - center_y) / ry);
		let end_vector = ((-x - center_x) / rx, (-y - center_y) / ry);
		let start = start_vector.1.atan2(start_vector.0);
		let mut turned = angle_between(start_vector, end_vector) % TAU;
		if !sweep && turned > 0. {
			turned -= TAU;
		} else if sweep && turned < 0. {
			turned += TAU;
		}
		Some(Self {
			center,
			radii: (rx, ry),
			rotation: (cos, sin),
			start,
			sweep: turned,
		})
	}

	/// The controls and end of each of the cubic Béziers that draw a quarter of the arc.
	fn quarters(&self) -> [[Point<Pixels>; 3]; 4] {
		let step = self.sweep / 4.;
		// The length of the tangents that best fit a circular arc of `step` radians.
		let handle = 4. / 3. * (step / 4.).tan();
		[0., 1., 2., 3.].map(|index| {
			let from = self.start + step * index;
			let (sin_from, cos_from) = from.sin_cos();
			let (sin_to, cos_to) = (from + step).sin_cos();
			[
				self.at(cos_from - handle * sin_from, sin_from + handle * cos_from),
				self.at(cos_to + handle * sin_to, sin_to - handle * cos_to),
				self.at(cos_to, sin_to),
			]
		})
	}

	/// The point (`x`, `y`) of the unit circle, stretched to the ellipse and turned with it.
	fn at(&self, x: f32, y: f32) -> Point<Pixels> {
		let (rx, ry) = self.radii;
		let (cos, sin) = self.rotation;
		let (x, y) = (x * rx, y * ry);
		point(
			px(self.center.0 + cos * x - sin * y),
			px(self.center.1 + sin * x + cos * y),
		)
	}
}

/// The controls and end of each of four cubic Béziers that go in a straight line from `from` to
/// `to`, a quarter of the way each.
fn straight_quarters(from: Point<Pixels>, to: Point<Pixels>) -> [[Point<Pixels>; 3]; 4] {
	let along = |fraction: f32| from + (to - from) * fraction;
	[0., 1., 2., 3.].map(|index| {
		let start = index / 4.;
		[
			along(start + 1. / 12.),
			along(start + 2. / 12.),
			along(start + 1. / 4.),
		]
	})
}

/// The angle from `a` to `b`, in radians: positive is clockwise.
fn angle_between(a: (f32, f32), b: (f32, f32)) -> f32 {
	let cross = a.0 * b.1 - a.1 * b.0;
	let dot = a.0 * b.0 + a.1 * b.1;
	cross.atan2(dot)
}

/// A transform of the plane that keeps lines straight: a point (x, y) goes to (`xx` x + `xy` y +
/// `x0`, `yx` x + `yy` y + `y0`).
#[derive(Debug, Clone, Copy, PartialEq)]
struct Affine {
	xx: f32,
	yx: f32,
	xy: f32,
	yy: f32,
	x0: f32,
	y0: f32,
}

impl Affine {
	const IDENTITY: Self = Self {
		xx: 1.,
		yx: 0.,
		xy: 0.,
		yy: 1.,
		x0: 0.,
		y0: 0.,
	};

	fn translation(by: Point<Pixels>) -> Self {
		Self {
			x0: by.x.into(),
			y0: by.y.into(),
			..Self::IDENTITY
		}
	}

	fn scale(factor: f32) -> Self {
		Self {
			xx: factor,
			yy: factor,
			..Self::IDENTITY
		}
	}

	/// A turn of `degrees` clockwise about the origin.
	fn rotation(degrees: f32) -> Self {
		let (sin, cos) = degrees.to_radians().sin_cos();
		Self {
			xx: cos,
			yx: sin,
			xy: -sin,
			yy: cos,
			..Self::IDENTITY
		}
	}

	/// This transform, then `next`.
	fn then(self, next: Self) -> Self {
		let (x0, y0) = next.apply(self.x0, self.y0);
		Self {
			xx: next.xx * self.xx + next.xy * self.yx,
			yx: next.yx * self.xx + next.yy * self.yx,
			xy: next.xx * self.xy + next.xy * self.yy,
			yy: next.yx * self.xy + next.yy * self.yy,
			x0,
			y0,
		}
	}

	fn apply(self, x: f32, y: f32) -> (f32, f32) {
		(
			self.xx * x + self.xy * y + self.x0,
			self.yx * x + self.yy * y + self.y0,
		)
	}

	fn segment(self, segment: Segment) -> Segment {
		match segment {
			Segment::MoveTo { x, y } => {
				let (x, y) = self.apply(x, y);
				Segment::MoveTo { x, y }
			}
			Segment::LineTo { x, y } => {
				let (x, y) = self.apply(x, y);
				Segment::LineTo { x, y }
			}
			Segment::QuadTo {
				control_x,
				control_y,
				x,
				y,
			} => {
				let (control_x, control_y) = self.apply(control_x, control_y);
				let (x, y) = self.apply(x, y);
				Segment::QuadTo {
					control_x,
					control_y,
					x,
					y,
				}
			}
			Segment::CubicTo {
				control_a_x,
				control_a_y,
				control_b_x,
				control_b_y,
				x,
				y,
			} => {
				let control_a = self.apply(control_a_x, control_a_y);
				let control_b = self.apply(control_b_x, control_b_y);
				let (x, y) = self.apply(x, y);
				Segment::CubicTo {
					control_a_x: control_a.0,
					control_a_y: control_a.1,
					control_b_x: control_b.0,
					control_b_y: control_b.1,
					x,
					y,
				}
			}
			Segment::Close => Segment::Close,
		}
	}
}

#[cfg(test)]
mod tests {
	use super::*;

	fn ends(builder: PathBuilder) -> Vec<(f32, f32)> {
		let path = builder.build().unwrap();
		let ends = path
			.segments
			.iter()
			.filter_map(|&segment| points(segment)[2]);
		ends.map(|(x, y)| ((x * 1000.).round() / 1000., (y * 1000.).round() / 1000.))
			.collect()
	}

	#[test]
	fn a_transform_given_later_applies_after_those_given_before() {
		let mut builder = PathBuilder::fill();
		builder.move_to(point(px(1.), px(0.)));
		builder.translate(point(px(10.), px(0.)));
		builder.rotate(90.);
		builder.scale(2.);
		// (1, 0) moves to (11, 0), turns clockwise to (0, 11) and doubles to (0, 22).
		assert_eq!(ends(builder), [(0., 22.)]);
	}

	#[test]
	fn a_half_circle_arc_ends_where_it_is_asked_to_through_the_far_side() {
		let mut builder = PathBuilder::fill();
		builder.move_to(point(px(0.), px(0.)));
		builder.arc_to(
			point(px(10.), px(10.)),
			px(0.),
			false,
			true,
			point(px(20.), px(0.)),
		);
		// Clockwise from the left of the circle around (10, 0) is up through its top.
		assert_eq!(ends(builder), [
			(0., 0.),
			(2.929, -7.071),
			(10., -10.),
			(17.071, -7.071),
			(20., 0.)
		]);
	}

	#[test]
	fn a_curve_covers_where_it_bulges_past_its_ends() {
		let mut builder = PathBuilder::fill();
		builder.move_to(point(px(0.), px(0.)));
		builder.curve_to(point(px(20.), px(0.)), point(px(10.), px(20.)));
		let path = builder.build().unwrap();
		assert_eq!(
			path.bounds,
			Bounds::new(point(px(0.), px(0.)), size(px(20.), px(10.)))
		);
	}

	#[test]
	fn a_stroke_covers_half_its_width_past_its_line() {
		let mut builder = PathBuilder::stroke(px(4.));
		builder.move_to(point(px(0.), px(0.)));
		builder.line_to(point(px(10.), px(0.)));
		let path = builder.build().unwrap();
		assert_eq!(
			path.bounds,
			Bounds::new(point(px(-2.), px(-2.)), size(px(14.), px(4.)))
		);
	}

	#[test]
	fn a_number_that_is_not_finite_fails_the_build() {
		let mut builder = PathBuilder::fill();
		builder.move_to(point(px(f32::NAN), px(0.)));
		assert_eq!(builder.build(), Err(PathError::NotFinite));
	}
}
