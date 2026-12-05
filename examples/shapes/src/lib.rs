//! Canvases whose drawings the host moves from one display list to the next. "Turn" turns a bar
//! from lying, red and cut short at its right to standing, blue and cut short at its top and back,
//! which a transition moves end by end, color by color and cut by cut on the host's frames, and
//! "Block" blocks the app's thread for a second, in which the bar moves on. "Snap" turns the bar in
//! the render that takes its canvas's transition away, and the bar still moves, by the transition
//! it had then; "Glide" turns it back in the render that gives the transition back, and the bar
//! changes at once. "Star" changes the bar into a gold star and back, whose drawing does not match
//! the bar's, so it changes at once. "Stretch" widens and narrows a box, and "Grow" heightens and
//! lowers it, whose canvas fills the left half of its top 40 dp: the canvas is drawn again at each
//! size, and a drawing made at another size replaces the one shown at once. "Shift" shifts a tile
//! that draws a stripe in a gradient, a dashed line and a quad in a clip and under a move, and the
//! clip, the move, the gradient, the dashes and the quad move with the rest of its drawing. "Space"
//! adds an empty box below the buttons, a node with no props, which takes no transition away from
//! the bar. A line says how many times the app has woken from being blocked.

use std::ops::Range;
use std::thread;
use std::time::Duration;

use gpui::native::{
	Animated, CubicBezier, StrokeTrim, Timing, Transform, TransformedDrawing, TransitionElement,
};
use gpui::prelude::*;
use gpui::{
	App, Application, Bounds, ContentMask, Corners, Div, Edges, PathBuilder, Pixels, Point, Result,
	Size, Stateful, Window, WindowHandle, WindowOptions, canvas, div, linear_color_stop,
	linear_gradient, point, px, rgb, size, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

const RED: u32 = 0xff_0000;
const BLUE: u32 = 0x00_00ff;
const GOLD: u32 = 0xff_cc00;
const GREEN: u32 = 0x00_aa00;

/// The side of the shape's canvas, and the width of the tile's, in dp.
const SIDE: f32 = 100.;

/// The height of the box's canvas that its drawing fills, and of the box before "Grow", in dp.
const FILLED: f32 = 40.;

/// The height of the tile's canvas, in dp.
const TILE: f32 = 40.;

/// How long the canvases' drawings take to move.
const MOVE: Duration = Duration::from_secs(2);

/// How long "Block" blocks the app's thread for, a moment after it is clicked.
const BLOCKED: Duration = Duration::from_secs(1);

/// What the shape's canvas draws.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Shape {
	/// A red bar 10 dp thick across the middle, of which the left 60% is drawn.
	Lying,
	/// A blue bar 10 dp thick down the middle, of which the bottom 90% is drawn.
	Standing,
	/// A gold star with five points.
	Star,
}

impl Shape {
	/// The bar that "Turn" turns this to: the lying one, unless this is it.
	fn turned(self) -> Self {
		if self == Self::Lying {
			Self::Standing
		} else {
			Self::Lying
		}
	}

	/// Paints the shape in `bounds`, which are [`SIDE`] square.
	fn paint(self, bounds: Bounds<Pixels>, window: &mut Window) {
		let at = |x: f32, y: f32| point(bounds.origin.x + px(x), bounds.origin.y + px(y));
		match self {
			Self::Lying => bar(at(0., 50.), at(100., 50.), 0.0..0.6, RED, window),
			Self::Standing => bar(at(50., 0.), at(50., 100.), 0.1..1.0, BLUE, window),
			Self::Star => {
				let corners: Vec<_> = (0_u8..10)
					.map(|corner| {
						let radius = if corner % 2 == 0 { 50. } else { 20. };
						let (sin, cos) = (f32::from(corner) * 36. - 90.).to_radians().sin_cos();
						at(50. + radius * cos, 50. + radius * sin)
					})
					.collect();
				fill(&corners, GOLD, window);
			}
		}
	}
}

/// The app's one screen.
#[derive(Debug)]
pub struct Shapes {
	shape: Shape,
	/// Whether the shape's canvas has no transition.
	snaps: bool,
	/// Which sides of the box "Stretch" and "Grow" have doubled.
	doubled: Size<bool>,
	shifted: bool,
	/// How many empty boxes "Space" has added.
	spaces: usize,
	woken: u32,
}

impl Render for Shapes {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let shape = self.shape;
		let moved = Timing::tween(MOVE, CubicBezier::LINEAR);
		let turn = cx.listener(|shapes: &mut Self, _, _, cx| {
			shapes.shape = shapes.shape.turned();
			cx.notify();
		});
		let snap = cx.listener(|shapes: &mut Self, _, _, cx| {
			shapes.snaps = !shapes.snaps;
			shapes.shape = shapes.shape.turned();
			cx.notify();
		});
		let block = cx.listener(|_: &mut Self, _, _, cx| {
			let timers = cx.background_executor().clone();
			cx.spawn(async move |shapes, cx| {
				// A render that a click just before asked for reaches the host first.
				timers.timer(Duration::from_millis(50)).await;
				thread::sleep(BLOCKED);
				// Nothing is woken once the window is gone.
				shapes
					.update(cx, |shapes, cx| {
						shapes.woken += 1;
						cx.notify();
					})
					.ok();
			})
			.detach();
		});
		let star = cx.listener(|shapes: &mut Self, _, _, cx| {
			shapes.shape = if shapes.shape == Shape::Star {
				Shape::Lying
			} else {
				Shape::Star
			};
			cx.notify();
		});
		let stretch = cx.listener(|shapes: &mut Self, _, _, cx| {
			shapes.doubled.width = !shapes.doubled.width;
			cx.notify();
		});
		let grow = cx.listener(|shapes: &mut Self, _, _, cx| {
			shapes.doubled.height = !shapes.doubled.height;
			cx.notify();
		});
		let shifted = self.shifted;
		let shift = cx.listener(|shapes: &mut Self, _, _, cx| {
			shapes.shifted = !shapes.shifted;
			cx.notify();
		});
		let space = cx.listener(|shapes: &mut Self, _, _, cx| {
			shapes.spaces += 1;
			cx.notify();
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
				canvas(
					|_, _, _| (),
					move |bounds, (), window, _| shape.paint(bounds, window),
				)
				.size(px(SIDE))
				.when(!self.snaps, |canvas| {
					canvas.transition(Animated::Drawing, moved)
				}),
			)
			.child(
				div()
					.w(px(SIDE * if self.doubled.width { 2. } else { 1. }))
					.h(px(FILLED * if self.doubled.height { 2. } else { 1. }))
					.child(
						canvas(|_, _, _| (), half)
							.size_full()
							.transition(Animated::Drawing, moved),
					),
			)
			.child(
				canvas(
					|_, _, _| (),
					move |bounds, (), window, _| tile(shifted, bounds, window),
				)
				.w(px(SIDE))
				.h(px(TILE))
				.transition(Animated::Drawing, moved),
			)
			.child(format!("Woken: {}", self.woken))
			.child(button("turn", "Turn").on_click(turn))
			.child(button("block", "Block").on_click(block))
			.child(button("star", "Star").on_click(star))
			.child(button("stretch", "Stretch").on_click(stretch))
			.child(button("grow", "Grow").on_click(grow))
			.child(button("shift", "Shift").on_click(shift))
			.child(button("snap", if self.snaps { "Glide" } else { "Snap" }).on_click(snap))
			.child(button("space", "Space").on_click(space))
			.children((0..self.spaces).map(|_| div()))
	}
}

/// Fills the left half of the top [`FILLED`] dp of `bounds` green.
fn half(bounds: Bounds<Pixels>, (): (), window: &mut Window, _: &mut App) {
	let half = Bounds::new(bounds.origin, size(bounds.size.width / 2., px(FILLED)));
	let corners = [
		half.origin,
		half.top_right(),
		half.bottom_right(),
		half.bottom_left(),
	];
	fill(&corners, GREEN, window);
}

/// Paints the tile in `bounds`, [`SIDE`] by [`TILE`]: in a clip and under a move, a stripe in a
/// gradient from red to gold, a green dashed line, and a red quad with a gold border. Shifted, the
/// clip is wider, the move goes further right, the gradient turns and starts blue, the dashes are
/// shorter, and the quad is wider, rounder and blue.
fn tile(shifted: bool, bounds: Bounds<Pixels>, window: &mut Window) {
	let shift = |from: f32, to: f32| if shifted { to } else { from };
	let color = rgb(if shifted { BLUE } else { RED });
	let at = |x: f32, y: f32| point(px(x), px(y));
	let clip = Bounds::new(bounds.origin, size(px(shift(80., 100.)), px(TILE)));
	window.with_content_mask(Some(ContentMask { bounds: clip }), |window| {
		let moved = Transform {
			translation: bounds.origin + at(shift(5., 15.), 0.),
			..Transform::default()
		};
		window.with_transform(moved, |window| {
			let mut stripe = PathBuilder::fill();
			stripe.add_polygon(&[at(0., 0.), at(40., 0.), at(40., 10.), at(0., 10.)], true);
			let stripe = stripe.build().expect("the stripe has finite corners");
			let gradient = linear_gradient(
				shift(90., 180.),
				linear_color_stop(color, 0.),
				linear_color_stop(rgb(GOLD), 1.),
			);
			window.paint_path(stripe, gradient);

			let mut line =
				PathBuilder::stroke(px(2.)).dash_array(&[px(shift(6., 3.)), px(shift(4., 2.))]);
			line.move_to(at(0., 35.));
			line.line_to(at(80., 35.));
			let line = line.build().expect("the line has finite ends");
			window.paint_path(line, rgb(GREEN));

			let quad = Bounds::new(at(50., 5.), size(px(shift(30., 35.)), px(25.)));
			let quad = gpui::fill(quad, color)
				.corner_radii(Corners::all(px(shift(2., 6.))))
				.border_widths(Edges::all(px(2.)))
				.border_color(rgb(GOLD));
			window.paint_quad(quad);
		});
	});
}

/// Strokes the part of the line from `from` to `to` that `trim` gives, as fractions of the way
/// along, 10 dp thick in `color`.
fn bar(from: Point<Pixels>, to: Point<Pixels>, trim: Range<f32>, color: u32, window: &mut Window) {
	let mut builder = PathBuilder::stroke(px(10.)).trim(trim.start, trim.end);
	builder.move_to(from);
	builder.line_to(to);
	let path = builder.build().expect("the app's bars have finite ends");
	window.paint_path(path, rgb(color));
}

/// Fills the polygon with `corners` in `color`.
fn fill(corners: &[Point<Pixels>], color: u32, window: &mut Window) {
	let mut builder = PathBuilder::fill();
	builder.add_polygon(corners, true);
	let path = builder
		.build()
		.expect("the app's shapes have finite corners");
	window.paint_path(path, rgb(color));
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.text_color(white())
		.child(label)
}

/// Opens the app's window, with the bar lying in the shape's canvas, the box narrow and short,
/// and the tile not shifted.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Shapes>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Shapes {
			shape: Shape::Lying,
			snaps: false,
			doubled: size(false, false),
			shifted: false,
			spaces: 0,
			woken: 0,
		})
	})
}
