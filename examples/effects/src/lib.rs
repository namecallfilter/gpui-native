//! Boxes filled with gradients from red to blue: across, between two stops, in a box whose corners
//! cut it, toward the top right, out from a point, one that shows green while it is pressed, and one
//! with no width, as a bar of progress starts with.
//! Under them are a box cut to a diamond with a hole in it, with its border and the green box in
//! it, a gradient cut to the same shape, which a click replaces with a green box that is not cut,
//! while it turns the first gradient around, and another click brings back, a black box that is
//! blurred, one with round ends that cut a black box in it, which that click blurs, and a text input
//! with a border cut to the shape.
//!
//! Each box but the input shows its label, by which the example's tests find it, in a color that
//! cannot be seen, so that the label does not cover what the box shows.

use gpui::native::{
	ClippedElement, SafeAreaElement, StyledExt, TextInputState, radial_gradient, text_input,
};
use gpui::prelude::*;
use gpui::{
	App, Application, ClickEvent, Div, Entity, LinearColorStop, Path, PathBuilder, Pixels, Result,
	Size, Window, WindowHandle, WindowOptions, black, div, linear_color_stop, linear_gradient,
	point, px, rgb, size, transparent_black, white,
};

const RED: u32 = 0xff_0000;
const BLUE: u32 = 0x00_00ff;
const GREEN: u32 = 0x30_a050;

/// The box that [`diamond`] is drawn in.
const VIEW_BOX: Size<Pixels> = size(px(10.), px(10.));

/// The standard deviation of the boxes' blur.
const BLUR: Pixels = px(6.);

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The app's one screen.
#[derive(Debug)]
pub struct Effects {
	whole: bool,
	typed: Entity<TextInputState>,
}

impl Render for Effects {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let swap = cx.listener(|effects: &mut Self, _: &ClickEvent, _, cx| {
			effects.whole = !effects.whole;
			cx.notify();
		});
		let (across, swapped) = if self.whole {
			(270., boxed("Whole").bg(rgb(GREEN)))
		} else {
			let gradient = boxed("Shaped").bg(linear_gradient(90., red(0.), blue(1.)));
			(90., gradient.clip_path(&diamond(), VIEW_BOX))
		};
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.size_full()
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.child(
				row()
					.child(boxed("Across").rounded(px(16.)).bg(linear_gradient(
						across,
						red(0.25),
						blue(0.75),
					)))
					.child(boxed("Corner").bg(linear_gradient(45., red(0.), blue(1.)))),
			)
			.child(
				row()
					.child(boxed("Radial").bg(radial_gradient(
						point(0.25, 0.5),
						0.5,
						red(0.),
						blue(1.),
					)))
					.child(
						boxed("Pressed")
							.id("pressed")
							.bg(linear_gradient(90., red(0.), blue(1.)))
							.active(|style| style.bg(rgb(GREEN))),
					)
					.child(div().w(px(0.)).bg(linear_gradient(90., red(0.), blue(1.)))),
			)
			.child(
				row()
					.child(
						boxed("Cut")
							.border(px(6.))
							.border_color(rgb(BLUE))
							.clip_path(&diamond(), VIEW_BOX)
							.child(div().absolute().inset_0().bg(rgb(GREEN))),
					)
					.child(swapped.id("swapped").on_click(swap)),
			)
			.child(
				row()
					.gap_x(px(48.))
					.child(boxed("Blurred").bg(black()).blur(BLUR))
					.child(
						boxed("Round")
							.rounded_full()
							.child(div().absolute().inset_0().bg(black()))
							.when(self.whole, |round| round.blur(BLUR)),
					),
			)
			.child(
				text_input(&self.typed)
					.w(px(120.))
					.h(px(60.))
					.bg(rgb(GREEN))
					.border(px(6.))
					.border_color(rgb(BLUE))
					.clip_path(&diamond(), VIEW_BOX),
			)
	}
}

fn row() -> Div {
	div().flex().gap_x(px(16.))
}

/// A box 120 by 60 dp with the text `label` in it, in no color.
fn boxed(label: &'static str) -> Div {
	div()
		.relative()
		.w(px(120.))
		.h(px(60.))
		.text_xs()
		.text_color(transparent_black())
		.child(label)
}

fn red(percentage: f32) -> LinearColorStop {
	linear_color_stop(rgb(RED), percentage)
}

fn blue(percentage: f32) -> LinearColorStop {
	linear_color_stop(rgb(BLUE), percentage)
}

/// A diamond that reaches the middle of each side of [`VIEW_BOX`], with a square hole in its middle
/// a fifth as wide.
fn diamond() -> Path<Pixels> {
	let corners = |corners: [(f32, f32); 4]| corners.map(|(x, y)| point(px(x), px(y)));
	let mut builder = PathBuilder::fill();
	builder.add_polygon(&corners([(5., 0.), (10., 5.), (5., 10.), (0., 5.)]), true);
	builder.add_polygon(&corners([(4., 4.), (6., 4.), (6., 6.), (4., 6.)]), true);
	builder.build().expect("the corners are finite")
}

/// Opens the app's window, with the box that a click replaces cut to the diamond.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Effects>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|cx| Effects {
			whole: false,
			typed: cx.new(TextInputState::new),
		})
	})
}
