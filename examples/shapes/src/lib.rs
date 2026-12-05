//! Canvases whose drawings the host moves from one display list to the next. "Turn" turns a bar
//! from lying and red to standing and blue and back, which a transition moves corner by corner and
//! color by color on the host's frames, and "Block" blocks the app's thread for a second, in which
//! the bar moves on. "Star" changes the bar into a gold star and back, whose drawing does not match
//! the bar's, so it changes at once. "Stretch" widens and narrows a box whose canvas fills its left
//! half: the canvas is drawn again at each width, and a drawing made at another size replaces the
//! one shown at once. A line says how many times the app has woken from being blocked.

use std::thread;
use std::time::Duration;

use gpui::native::{Animated, CubicBezier, Timing, TransitionElement};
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
const MOVE: Duration = Duration::from_millis(800);

/// How long "Block" blocks the app's thread for, a moment after it is clicked.
const BLOCKED: Duration = Duration::from_secs(1);

/// What the shape's canvas draws.
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
enum Shape {
	/// A red bar 10 dp tall across the middle.
	Lying,
	/// A blue bar 10 dp wide down the middle.
	Standing,
	/// A gold star with five points.
	Star,
}

impl Shape {
	/// The shape's corners in dp from the top left of its canvas, and its color.
	fn corners(self) -> (Vec<(f32, f32)>, u32) {
		match self {
			Self::Lying => (vec![(0., 45.), (100., 45.), (100., 55.), (0., 55.)], RED),
			Self::Standing => (vec![(45., 0.), (55., 0.), (55., 100.), (45., 100.)], BLUE),
			Self::Star => {
				let corners = (0_u8..10)
					.map(|corner| {
						let radius = if corner % 2 == 0 { 50. } else { 20. };
						let (sin, cos) = (f32::from(corner) * 36. - 90.).to_radians().sin_cos();
						(50. + radius * cos, 50. + radius * sin)
					})
					.collect();
				(corners, GOLD)
			}
		}
	}
}

/// The app's one screen.
#[derive(Debug)]
pub struct Shapes {
	shape: Shape,
	stretched: bool,
	woken: u32,
}

impl Render for Shapes {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let shape = self.shape;
		let moved = Timing::tween(MOVE, CubicBezier::LINEAR);
		let turn = cx.listener(|shapes: &mut Self, _, _, cx| {
			shapes.shape = if shapes.shape == Shape::Lying {
				Shape::Standing
			} else {
				Shape::Lying
			};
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
					move |bounds, (), window, _| {
						let (corners, color) = shape.corners();
						let corners = corners
							.into_iter()
							.map(|(x, y)| point(bounds.origin.x + px(x), bounds.origin.y + px(y)));
						fill(&corners.collect::<Vec<_>>(), color, window);
					},
				)
				.size(px(SIDE))
				.transition(Animated::Drawing, moved),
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
			stretched: false,
			woken: 0,
		})
	})
}
