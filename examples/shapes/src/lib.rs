//! Canvases whose drawings the host moves from one display list to the next. "Turn" turns a bar
//! from lying, red and cut short at its right to standing, blue and cut short at its top and back,
//! which a transition moves end by end, color by color and cut by cut on the host's frames, and
//! "Block" blocks the app's thread for a second, in which the bar moves on. "Snap" turns the bar in
//! the render that takes its canvas's transition away, and the bar still moves, by the transition
//! it had then; "Glide" turns it back in the render that gives the transition back, and the bar
//! changes at once. "Star" changes the bar into a gold star and back, whose drawing does not match
//! the bar's, so it changes at once. "Stretch" widens and narrows a box whose canvas fills its left
//! half: the canvas is drawn again at each width, and a drawing made at another size replaces the
//! one shown at once. A line says how many times the app has woken from being blocked.

use std::ops::Range;
use std::thread;
use std::time::Duration;

use gpui::native::{Animated, CubicBezier, StrokeTrim, Timing, TransitionElement};
use gpui::prelude::*;
use gpui::{
	App, Application, Bounds, Div, PathBuilder, Pixels, Point, Result, Stateful, Window,
	WindowHandle, WindowOptions, canvas, div, point, px, rgb, size, white,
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

/// The side of the shape's canvas, in dp.
const SIDE: f32 = 100.;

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
	stretched: bool,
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
			shapes.stretched = !shapes.stretched;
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
					.w(px(if self.stretched { 2. * SIDE } else { SIDE }))
					.h(px(40.))
					.child(
						canvas(|_, _, _| (), half)
							.size_full()
							.transition(Animated::Drawing, moved),
					),
			)
			.child(format!("Woken: {}", self.woken))
			.child(button("turn", "Turn").on_click(turn))
			.child(button("block", "Block").on_click(block))
			.child(button("star", "Star").on_click(star))
			.child(button("stretch", "Stretch").on_click(stretch))
			.child(button("snap", if self.snaps { "Glide" } else { "Snap" }).on_click(snap))
	}
}

/// Fills the left half of `bounds` green.
fn half(bounds: Bounds<Pixels>, (): (), window: &mut Window, _: &mut App) {
	let half = Bounds::new(
		bounds.origin,
		size(bounds.size.width / 2., bounds.size.height),
	);
	let corners = [
		half.origin,
		half.top_right(),
		half.bottom_right(),
		half.bottom_left(),
	];
	fill(&corners, GREEN, window);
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

/// Opens the app's window, with the bar lying in the shape's canvas and the narrow box.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Shapes>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Shapes {
			shape: Shape::Lying,
			snaps: false,
			stretched: false,
			woken: 0,
		})
	})
}
