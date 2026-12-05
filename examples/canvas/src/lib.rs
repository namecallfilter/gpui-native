//! Canvases that draw paths: one of a fixed size, half red and half blue, one as wide as a box
//! that the buttons below it narrow and widen, gray with a red square in its top right corner,
//! one that strokes, clips, turns and trims what it draws, and one that paints a green quad with
//! a round top left corner and a black border.
//!
//! The first is drawn in the render that shows it. The second is drawn once the host has laid it
//! out, and again at each width it is laid out at after that.

use gpui::native::{SafeAreaElement, StrokeTrim, Transform, TransformedDrawing};
use gpui::prelude::*;
use gpui::{
	App, Application, Bounds, ContentMask, Corners, Div, Edges, LineCap, Path, PathBuilder,
	PathStyle, Pixels, Result, Stateful, StrokeOptions, Window, WindowHandle, WindowOptions, black,
	canvas, div, fill, linear_color_stop, linear_gradient, point, px, rgb, size, white,
};

/// The side of the square in the corner of the canvas the buttons resize, in dp.
const SQUARE: f32 = 20.;

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Drawing {
	wide: bool,
}

impl Render for Drawing {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let width = if self.wide { 200. } else { 100. };
		div()
			.flex()
			.flex_col()
			.gap_y(px(8.))
			.size_full()
			.safe_area_padding()
			.p(px(8.))
			.bg(white())
			.child(canvas(|_, _, _| (), halves).w(px(120.)).h(px(80.)))
			.child(
				div()
					.w(px(width))
					.h(px(60.))
					.child(canvas(|_, _, _| (), corner).size_full()),
			)
			.child(button("narrow", "Narrow").on_click(cx.listener(
				|drawing: &mut Self, _, _, cx| {
					drawing.wide = false;
					cx.notify();
				},
			)))
			.child(
				button("wide", "Wide").on_click(cx.listener(|drawing: &mut Self, _, _, cx| {
					drawing.wide = true;
					cx.notify();
				})),
			)
			.child(canvas(|_, _, _| (), showcase).w(px(160.)).h(px(100.)))
			.child(canvas(|_, _, _| (), panel).w(px(120.)).h(px(60.)))
	}
}

/// Fills the left half of `bounds` red and the right half blue.
fn halves(bounds: Bounds<Pixels>, (): (), window: &mut Window, _: &mut App) {
	let half = size(bounds.size.width / 2., bounds.size.height);
	window.paint_path(rectangle(Bounds::new(bounds.origin, half)), rgb(0xff_0000));
	let right = point(bounds.origin.x + half.width, bounds.origin.y);
	window.paint_path(rectangle(Bounds::new(right, half)), rgb(0x00_00ff));
}

/// Fills `bounds` gray, with a red square in its top right corner.
fn corner(bounds: Bounds<Pixels>, (): (), window: &mut Window, _: &mut App) {
	window.paint_path(rectangle(bounds), rgb(0xdd_dddd));
	let square = Bounds::new(
		point(bounds.right() - px(SQUARE), bounds.top()),
		size(px(SQUARE), px(SQUARE)),
	);
	window.paint_path(rectangle(square), rgb(0xff_0000));
}

/// A circle in a gradient cut to a band across its middle, a dashed square turned about the
/// middle, and three quarters of a ring.
fn showcase(bounds: Bounds<Pixels>, (): (), window: &mut Window, _: &mut App) {
	let center = bounds.center();
	let band = Bounds::new(
		point(bounds.left(), center.y - px(30.)),
		size(bounds.size.width, px(60.)),
	);
	window.with_content_mask(Some(ContentMask { bounds: band }), |window| {
		let mut circle = PathBuilder::fill();
		let radius = point(px(40.), px(40.));
		circle.move_to(point(center.x - px(40.), center.y));
		circle.arc_to(
			radius,
			px(0.),
			false,
			true,
			point(center.x + px(40.), center.y),
		);
		circle.arc_to(
			radius,
			px(0.),
			false,
			true,
			point(center.x - px(40.), center.y),
		);
		circle.close();
		let gradient = linear_gradient(
			90.,
			linear_color_stop(rgb(0xff_8800), 0.),
			linear_color_stop(rgb(0x88_00ff), 1.),
		);
		window.paint_path(built(circle), gradient);
	});

	let turned = Transform {
		translation: center,
		rotation: 30.,
		..Transform::default()
	};
	window.with_transform(turned, |window| {
		let mut square = PathBuilder::stroke(px(2.)).dash_array(&[px(6.), px(4.)]);
		let corners = [(-25., -25.), (25., -25.), (25., 25.), (-25., 25.)];
		square.add_polygon(&corners.map(|(x, y)| point(px(x), px(y))), true);
		window.paint_path(built(square), rgb(0x22_2222));
	});

	let options = StrokeOptions::default()
		.with_line_width(4.)
		.with_line_cap(LineCap::Round);
	let mut ring = PathBuilder::fill()
		.with_style(PathStyle::Stroke(options))
		.trim(0., 0.75);
	let radius = point(px(12.), px(12.));
	let right = point(bounds.right() - px(8.), bounds.top() + px(20.));
	let left = point(right.x - px(24.), right.y);
	ring.move_to(right);
	ring.arc_to(radius, px(0.), false, true, left);
	ring.arc_to(radius, px(0.), false, true, right);
	window.paint_path(built(ring), rgb(0x00_8800));
}

/// A green quad 10 dp inside `bounds`, with a top left corner of 12 dp and a black border 8 dp
/// wide on the left and 2 dp wide on the other sides.
fn panel(bounds: Bounds<Pixels>, (): (), window: &mut Window, _: &mut App) {
	let corners = Corners {
		top_left: px(12.),
		..Corners::default()
	};
	let border = Edges {
		left: px(8.),
		..Edges::all(px(2.))
	};
	let quad = fill(bounds.inset(px(10.)), rgb(0x00_aa00))
		.corner_radii(corners)
		.border_widths(border)
		.border_color(black());
	window.paint_quad(quad);
}

/// A path that fills `bounds`.
fn rectangle(bounds: Bounds<Pixels>) -> Path<Pixels> {
	let mut builder = PathBuilder::fill();
	let corners = [
		bounds.origin,
		bounds.top_right(),
		bounds.bottom_right(),
		bounds.bottom_left(),
	];
	builder.add_polygon(&corners, true);
	built(builder)
}

fn built(builder: PathBuilder) -> Path<Pixels> {
	builder
		.build()
		.expect("the app's paths are of finite numbers")
}

fn button(id: &'static str, label: &'static str) -> Stateful<Div> {
	div()
		.id(id)
		.p(px(12.))
		.bg(rgb(0x58_65f2))
		.text_color(white())
		.child(label)
}

/// Opens the app's window, with the narrow box.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Drawing>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Drawing { wide: false })
	})
}
