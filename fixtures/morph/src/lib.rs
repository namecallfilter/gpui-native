//! Canvases whose drawings follow looping values on the host. A red ring's stroke sweeps around
//! it, from nothing at its top to the whole ring, on a value that loops each 1.5 seconds: it stays
//! empty before its first stop, for the first quarter of each loop, sweeps half of the way round in
//! the next quarter and on to the whole ring in the one after, and stays whole past its last stop
//! for the rest. Each of its drawings has the same gold image in the ring's middle, of a pixel
//! that the app keeps in memory. A shape morphs from a red circle into a green square and on into a blue triangle,
//! and back, on a value that runs there and back each 2 seconds: the square is drawn of curves
//! beside the circle and of lines beside the triangle, so it moves into each, into the triangle
//! along an ease-in. "Star" swaps the triangle for a gold star, which does not match the square, so
//! the square changes into it at once where the ease-in is halfway, about two thirds of the way
//! between them, and "Triangle" swaps it back. A third canvas follows two values: it is as red as
//! a shade that "Shade" moves to its most over 1.5 seconds, and back, and as blue as the shape is
//! far from the circle, with a white dot in it as far right as the one and as far down as the
//! other. "Block" blocks the app's thread for 2 seconds, through which the canvases move on. A line
//! says how many times the app has woken from being blocked.

use std::f32::consts::{FRAC_PI_2, PI};
use std::sync::Arc;
use std::thread;
use std::time::Duration;

use gpui::native::{
	CubicBezier, DrawingStops, DrivenValue, ImageDrawing, Repeat, StrokeTrim, Timing,
	driven_canvas, driven_canvas2,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Bounds, Corners, Div, Entity, ObjectFit, PathBuilder, Pixels, Point,
	RenderImage, Result, Stateful, Window, WindowHandle, WindowOptions, div, point, px, rgb, size,
	white,
};
use image::{Frame, RgbaImage};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const RED: u32 = 0xff_0000;
const GREEN: u32 = 0x00_aa00;
const BLUE: u32 = 0x00_00ff;
const GOLD: u32 = 0xff_cc00;

/// The side of each canvas, in dp.
const SIDE: f32 = 100.;

/// How long "Shade" takes to move the shade.
const SHADING: Duration = Duration::from_millis(1500);

/// How long "Block" blocks the app's thread for, a moment after it is clicked.
const BLOCKED: Duration = Duration::from_secs(2);

/// What the shape's canvas draws at a stop.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Shape {
	/// A red circle 90 dp across.
	Circle,
	/// A green square 90 dp on a side.
	Square,
	/// A blue triangle as wide and tall as the square, with its point at the top.
	Triangle,
	/// A gold star with five points.
	Star,
}

impl Shape {
	/// Paints the shape in `bounds`, which are [`SIDE`] square, in a way that a drawing of
	/// `neighbor` matches: of four curves beside the circle, and of four lines beside the
	/// triangle.
	fn paint(self, neighbor: Self, bounds: Bounds<Pixels>, window: &mut Window) {
		let at = |x: f32, y: f32| point(bounds.origin.x + px(x), bounds.origin.y + px(y));
		let mut builder = PathBuilder::fill();
		let color = match (self, neighbor) {
			(Self::Circle, _) => {
				// A quarter of a circle is close to a cubic curve whose control points are this
				// far along its tangents, as fractions of its radius.
				let reach = 4. / 3. * (PI / 8.).tan();
				let around = |quarter: f32| {
					let (sin, cos) = (quarter * FRAC_PI_2 - 3. * PI / 4.).sin_cos();
					(cos, sin)
				};
				curves(&mut builder, |quarter| {
					let (cos, sin) = around(f32::from(quarter));
					let (to_cos, to_sin) = around(f32::from(quarter) + 1.);
					[
						at(
							50. + 45. * (cos - reach * sin),
							50. + 45. * (sin + reach * cos),
						),
						at(
							50. + 45. * (to_cos + reach * to_sin),
							50. + 45. * (to_sin - reach * to_cos),
						),
						at(50. + 45. * to_cos, 50. + 45. * to_sin),
					]
				});
				RED
			}
			(Self::Square, Self::Circle) => {
				let corners = [(5., 5.), (95., 5.), (95., 95.), (5., 95.)];
				curves(&mut builder, |side| {
					let (x, y) = corners[usize::from(side)];
					let (to_x, to_y) = corners[usize::from((side + 1) % 4)];
					let along = |part: f32| at(x + (to_x - x) * part, y + (to_y - y) * part);
					[along(1. / 3.), along(2. / 3.), along(1.)]
				});
				GREEN
			}
			(Self::Square, _) => {
				builder.add_polygon(&[at(5., 5.), at(95., 5.), at(95., 95.), at(5., 95.)], true);
				GREEN
			}
			(Self::Triangle, _) => {
				builder.add_polygon(&[at(50., 5.), at(50., 5.), at(95., 95.), at(5., 95.)], true);
				BLUE
			}
			(Self::Star, _) => {
				let corners: Vec<_> = (0_u8..10)
					.map(|corner| {
						let radius = if corner % 2 == 0 { 45. } else { 20. };
						let (sin, cos) = (f32::from(corner) * 36. - 90.).to_radians().sin_cos();
						at(50. + radius * cos, 50. + radius * sin)
					})
					.collect();
				builder.add_polygon(&corners, true);
				GOLD
			}
		};
		let path = builder
			.build()
			.expect("the app's shapes have finite points");
		window.paint_path(path, rgb(color));
	}
}

/// Adds to `builder` a closed path of four cubic curves, from where the fourth ends: the
/// control points and the end of each from `curve`, which is given which curve it is, from 0.
fn curves(builder: &mut PathBuilder, curve: impl Fn(u8) -> [Point<Pixels>; 3]) {
	let [.., start] = curve(3);
	builder.move_to(start);
	for index in 0..4 {
		let [control_a, control_b, to] = curve(index);
		builder.cubic_bezier_to(to, control_a, control_b);
	}
	builder.close();
}

/// Strokes the part of a ring 80 dp across in `bounds` that goes clockwise from its top for
/// `swept` of the way around, 10 dp thick and red, around `dot` stretched to 20 dp square.
fn ring(bounds: Bounds<Pixels>, swept: f32, dot: &Arc<RenderImage>, window: &mut Window) {
	let at = |x: f32, y: f32| point(bounds.origin.x + px(x), bounds.origin.y + px(y));
	let mut builder = PathBuilder::stroke(px(10.)).trim(0., swept);
	builder.move_to(at(50., 10.));
	for to in [at(90., 50.), at(50., 90.), at(10., 50.), at(50., 10.)] {
		builder.arc_to(point(px(40.), px(40.)), px(0.), false, true, to);
	}
	let path = builder.build().expect("the ring has finite points");
	window.paint_path(path, rgb(RED));
	let middle = Bounds::new(at(40., 40.), size(px(20.), px(20.)));
	let (corners, fit, grayscale) = (Corners::default(), ObjectFit::Fill, false);
	window.paint_image_source(middle, corners, Arc::clone(dot), fit, grayscale);
}

/// Fills `bounds`, which are [`SIDE`] square, with `red` and `blue`, and draws a white dot 10 dp
/// square in it, as far right of 5 dp in as `red` is far to its most, and as far down as `blue`
/// is.
fn mix(bounds: Bounds<Pixels>, red: u8, blue: u8, window: &mut Window) {
	let at = |x: f32, y: f32| point(bounds.origin.x + px(x), bounds.origin.y + px(y));
	let mut square = PathBuilder::fill();
	square.add_polygon(
		&[at(0., 0.), at(SIDE, 0.), at(SIDE, SIDE), at(0., SIDE)],
		true,
	);
	let square = square.build().expect("the square has finite points");
	window.paint_path(square, rgb(u32::from_be_bytes([0, red, 0, blue])));
	let (x, y) = (
		5. + 80. * f32::from(red) / 255.,
		5. + 80. * f32::from(blue) / 255.,
	);
	let mut dot = PathBuilder::fill();
	dot.add_polygon(
		&[
			at(x, y),
			at(x + 10., y),
			at(x + 10., y + 10.),
			at(x, y + 10.),
		],
		true,
	);
	let dot = dot.build().expect("the dot has finite points");
	window.paint_path(dot, white());
}

/// The app's one screen.
#[derive(Debug)]
pub struct Morph {
	/// Where the ring is in its loop, from 0 to 1.
	ring: Entity<DrivenValue>,
	/// Where the shape is between the circle, at 0, and the triangle or the star, at 1.
	morphed: Entity<DrivenValue>,
	/// How red the third canvas is, from none at 0 to its most at 1.
	shade: Entity<DrivenValue>,
	shaded: bool,
	starred: bool,
	woken: u32,
	/// The gold pixel in the ring's middle.
	dot: Arc<RenderImage>,
}

impl Render for Morph {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let last = if self.starred {
			Shape::Star
		} else {
			Shape::Triangle
		};
		let shapes = DrawingStops::new(
			(0., Shape::Circle),
			(0.5, Shape::Square),
			CubicBezier::LINEAR,
		)
		.then((1., last), CubicBezier::EASE_IN);
		let sweeps = DrawingStops::new((0.25, 0.), (0.5, 0.5), CubicBezier::LINEAR)
			.then((0.75, 1.), CubicBezier::LINEAR);
		let dot = Arc::clone(&self.dot);
		let star = cx.listener(|morph: &mut Self, _, _, cx| {
			morph.starred = !morph.starred;
			cx.notify();
		});
		let shade = cx.listener(|morph: &mut Self, _, _, cx| {
			morph.shaded = !morph.shaded;
			let target = if morph.shaded { 1. } else { 0. };
			let timing = Timing::tween(SHADING, CubicBezier::LINEAR);
			morph.shade.update(cx, |shade, cx| {
				shade.animate_to(target, timing, cx).detach();
			});
		});
		let block = cx.listener(|_: &mut Self, _, _, cx| {
			let timers = cx.background_executor().clone();
			cx.spawn(async move |morph, cx| {
				// A render that a click just before asked for reaches the host first.
				timers.timer(Duration::from_millis(50)).await;
				thread::sleep(BLOCKED);
				// Nothing is woken once the window is gone.
				morph
					.update(cx, |morph, cx| {
						morph.woken += 1;
						cx.notify();
					})
					.ok();
			})
			.detach();
		});
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.p(px(16.))
			.bg(white())
			.text_xs()
			.child(
				driven_canvas(
					&self.ring,
					|_| sweeps,
					|_, end, _, _| *end.stop,
					move |bounds, swept, window, _| ring(bounds, swept, &dot, window),
				)
				.size(px(SIDE)),
			)
			.child(
				driven_canvas(
					&self.morphed,
					|_| shapes,
					|_, end, _, _| (*end.stop, *end.neighbor),
					|bounds, (shape, neighbor), window, _| shape.paint(neighbor, bounds, window),
				)
				.size(px(SIDE)),
			)
			.child(
				driven_canvas2(
					&self.shade,
					&self.morphed,
					|_| {
						let part =
							|| DrawingStops::new((0., 0), (1., u8::MAX), CubicBezier::LINEAR);
						(part(), part())
					},
					|_, red, blue, _, _| (*red.stop, *blue.stop),
					|bounds, (red, blue), window, _| mix(bounds, red, blue, window),
				)
				.size(px(SIDE)),
			)
			.child(format!("Woken: {}", self.woken))
			.child(button("star", if self.starred { "Triangle" } else { "Star" }).on_click(star))
			.child(button("shade", "Shade").on_click(shade))
			.child(button("block", "Block").on_click(block))
	}
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.text_color(white())
		.child(label)
}

/// An image of one gold pixel.
fn dot() -> RenderImage {
	// The bytes are blue, green, red and alpha, whatever their type calls them.
	let [blue, green, red, _] = GOLD.to_le_bytes();
	let pixel =
		RgbaImage::from_raw(1, 1, vec![blue, green, red, 0xff]).expect("a pixel is 4 bytes");
	RenderImage::new(vec![Frame::new(pixel)])
}

/// Opens the app's window, with the triangle last of the shapes.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Morph>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Morph {
			ring: cx
				.new(|cx| DrivenValue::looping(Duration::from_millis(1500), Repeat::Restart, cx)),
			morphed: cx.new(|cx| DrivenValue::looping(Duration::from_secs(1), Repeat::Reverse, cx)),
			shade: cx.new(|cx| DrivenValue::free(0., cx)),
			shaded: false,
			starred: false,
			woken: 0,
			dot: Arc::new(dot()),
		})
	})
}
