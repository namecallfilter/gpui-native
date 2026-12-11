//! A screen as large as what is in it, inside a 12 dp margin, that casts a blue shadow 6 dp past
//! its edges. On it are boxes that their styles decorate: a box with a rounded border, a border
//! over what reaches under it, beside boxes whose rounded borders have a gap along the right, the
//! bottom and the left edge, the right one's sliding down its edge at a click, and the bottom one,
//! taller than it is wide, running past its edge's end, a round box and a box with one corner
//! rounder than half its height, which cut what is in them, beside a button that raises and lowers
//! a box below. Then, in a gray area, boxes with a shadow under them, a shadow grown past its box,
//! a blurred shadow, a shadow drawn past the area, a box with nothing but a shadow, a box and its
//! shadow faded to half, which a click fades and shows in turn, and the box that the button raises,
//! with a shadow, and lowers, without one.
//! Below them are a box with a shadow past the end of what scrolls it, a box with a border that
//! scrolls a green band and a box under it, and a list whose rows cast their shadows into the
//! margins under them and turn blue while a keyboard focuses the list.
//!
//! Each box shows its label, by which the example's tests find it, but for those with a gap, whose
//! labels, in a color that cannot be seen, would reach over their borders.

use std::ops::Range;

use gpui::native::{Edge, GroupFocusElement, SafeAreaElement, StyledExt};
use gpui::prelude::*;
use gpui::{
	App, Application, BoxShadow, ClickEvent, Div, Result, Window, WindowHandle, WindowOptions,
	black, div, point, px, rgb, transparent_black, uniform_list, white,
};

fn main() {
	Application::new().run(|cx| {
		open(cx).expect("the app has no window yet");
	});
}

gpui::native::android_entry!(main);

/// The color of the areas behind the boxes, of the box with a border and of the button.
const GRAY: u32 = 0xdd_dddd;
const BLUE: u32 = 0x3b_6ea5;
const RED: u32 = 0xc0_3030;
const GREEN: u32 = 0x30_a050;

/// The labels of the list's rows.
const ROWS: [&str; 2] = ["Top row", "Next row"];

/// The app's one screen.
#[derive(Debug)]
pub struct Boxes {
	faded: bool,
	raised: bool,
	slid: bool,
}

impl Render for Boxes {
	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
		let raise = cx.listener(|boxes: &mut Self, _: &ClickEvent, _, cx| {
			boxes.raised = !boxes.raised;
			cx.notify();
		});
		let slide = cx.listener(|boxes: &mut Self, _: &ClickEvent, _, cx| {
			boxes.slid = !boxes.slid;
			cx.notify();
		});
		div()
			.flex()
			.flex_col()
			.gap_y(px(16.))
			.m(px(12.))
			.safe_area_padding()
			.p(px(16.))
			.bg(white())
			.shadow(vec![BoxShadow {
				color: rgb(BLUE).into(),
				..shadow(0., 0., 0., 6.)
			}])
			.text_xs()
			.child(
				labelled("Border")
					.w(px(100.))
					.h(px(60.))
					.border(px(8.))
					.border_color(rgb(BLUE))
					.rounded(px(16.))
					.bg(rgb(GRAY)),
			)
			.child(over_and_gapped(self.slid, slide))
			.child(
				div()
					.flex()
					.gap_x(px(16.))
					.child(filled("Round").rounded_full())
					.child(filled("Corner").w(px(120.)).rounded_tl(px(60.)))
					.child(
						labelled(if self.raised { "Lower" } else { "Raise" })
							.id("raise")
							.size(px(80.))
							.bg(rgb(GRAY))
							.on_click(raise),
					),
			)
			.child(self.shadows(cx))
			.child(
				div()
					.id("scroll")
					.overflow_y_scroll()
					.w(px(300.))
					.h(px(60.))
					.bg(rgb(GRAY))
					.child(
						labelled("Scrolled")
							.size(px(40.))
							.bg(white())
							.shadow(vec![shadow(0., 8., 0., 0.)]),
					),
			)
			.child(
				div()
					.id("bordered")
					.overflow_y_scroll()
					.w(px(300.))
					.h(px(60.))
					.border(px(4.))
					.border_color(rgb(BLUE))
					.bg(rgb(GRAY))
					.child(div().h(px(20.)).bg(rgb(GREEN)))
					.child(labelled("Bordered").h(px(100.))),
			)
			.child(
				uniform_list("rows", ROWS.len(), |rows: Range<usize>, _, _| {
					rows.map(|row| {
						labelled(ROWS[row])
							.h(px(40.))
							.mb(px(12.))
							.bg(white())
							.shadow(vec![shadow(0., 8., 0., 0.)])
							.group_focus("rows", |style| style.bg(rgb(BLUE)))
					})
					.collect::<Vec<_>>()
				})
				.group("rows")
				.w(px(300.))
				.h(px(104.))
				.bg(rgb(GRAY)),
			)
	}
}

impl Boxes {
	/// The gray area, with the boxes in it that cast shadows.
	fn shadows(&self, cx: &mut Context<Self>) -> Div {
		let fade = cx.listener(|boxes: &mut Self, _: &ClickEvent, _, cx| {
			boxes.faded = !boxes.faded;
			cx.notify();
		});
		let (label, opacity) = if self.faded {
			("Faded", 0.5)
		} else {
			("Solid", 1.)
		};
		div()
			.relative()
			.w(px(350.))
			.h(px(100.))
			.bg(rgb(GRAY))
			.child(shadowed("Sharp", 10., 10., shadow(0., 8., 0., 0.)))
			.child(shadowed("Spread", 70., 10., shadow(0., 0., 0., 4.)))
			.child(shadowed("Blurred", 130., 10., shadow(0., 0., 4., 0.)))
			.child(shadowed("Past", 190., 60., shadow(0., 20., 0., 0.)).h(px(30.)))
			.child(
				labelled("Bare")
					.absolute()
					.left(px(190.))
					.top(px(10.))
					.size(px(40.))
					.shadow(vec![shadow(0., 8., 0., 0.)]),
			)
			.child(
				shadowed(label, 240., 10., shadow(0., 44., 0., 0.))
					.id("fade")
					.bg(black())
					.opacity(opacity)
					.on_click(fade),
			)
			.child(
				labelled("Raised")
					.absolute()
					.left(px(300.))
					.top(px(10.))
					.size(px(40.))
					.bg(white())
					.when(self.raised, |raised| {
						raised.shadow(vec![shadow(0., 8., 0., 0.)])
					}),
			)
	}
}

/// A box with the text `label` in it.
fn labelled(label: &'static str) -> Div {
	div().child(label)
}

/// A row of a box with a border that a child is drawn over, and boxes with a gap in their border
/// along each edge but the top. The right one's gap is 8 dp further down its edge while it is
/// `slid`, which a click on it toggles with `slide`.
fn over_and_gapped(
	slid: bool, slide: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static,
) -> Div {
	div()
		.flex()
		.gap_x(px(16.))
		.child(
			labelled("Over")
				.w(px(100.))
				.h(px(40.))
				.border(px(6.))
				.border_color(rgb(RED))
				.child(
					div()
						.absolute()
						.top(px(-10.))
						.right(px(-10.))
						.bottom(px(-10.))
						.left(px(-10.))
						.bg(rgb(GREEN)),
				),
		)
		.child(
			gapped("Right gap", Edge::Right, if slid { 16. } else { 8. }, 16.)
				.id("right gap")
				.on_click(slide),
		)
		.child(gapped("Bottom gap", Edge::Bottom, 24., 40.).h(px(48.)))
		.child(gapped("Left gap", Edge::Left, 0., 20.))
}

/// A box 40 dp square with the text `label` in it, in no color, and a blue border 4 dp wide with
/// corners of 8 dp, which has a gap `length` dp long along `edge`, `start` dp from its left or top
/// end.
fn gapped(label: &'static str, edge: Edge, start: f32, length: f32) -> Div {
	labelled(label)
		.size(px(40.))
		.border(px(4.))
		.border_color(rgb(BLUE))
		.rounded(px(8.))
		.border_gap(edge, px(start), px(length))
		.text_color(transparent_black())
}

/// An 80 dp square with the text `label` in it, filled by a green box that reaches its edges.
fn filled(label: &'static str) -> Div {
	labelled(label)
		.relative()
		.size(px(80.))
		.child(div().absolute().inset_0().bg(rgb(GREEN)))
}

/// A white box 40 dp square with the text `label` in it, `left` and `top` dp from the top left of
/// its parent, that casts `shadow`.
fn shadowed(label: &'static str, left: f32, top: f32, shadow: BoxShadow) -> Div {
	labelled(label)
		.absolute()
		.left(px(left))
		.top(px(top))
		.size(px(40.))
		.bg(white())
		.shadow(vec![shadow])
}

/// A black shadow `x` and `y` dp from its box, blurred by `blur` and grown by `spread` dp.
fn shadow(x: f32, y: f32, blur: f32, spread: f32) -> BoxShadow {
	BoxShadow {
		color: black(),
		offset: point(px(x), px(y)),
		blur_radius: px(blur),
		spread_radius: px(spread),
	}
}

/// Opens the app's window, with the box that a click fades faded and the one that the button raises
/// raised.
///
/// # Errors
///
/// Returns an error if the app already has a window.
pub fn open(cx: &mut App) -> Result<WindowHandle<Boxes>> {
	cx.open_window(WindowOptions::default(), |_, cx| {
		cx.new(|_| Boxes {
			faded: true,
			raised: true,
			slid: false,
		})
	})
}
