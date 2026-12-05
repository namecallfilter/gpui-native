//! A badge is a dot of the theme's error color, or a pill of it around its content, and a badged
//! box is as big as its anchor and draws the badge over the anchor's top right corner.

use gpui::native::TestApp;
use gpui::prelude::*;
use gpui::{div, px};
use gpui_native_components::{Badge, BadgedBox};
use gpui_native_wire::{Prop, Rgba};

use crate::support;

/// Material's baseline light error color.
const ERROR: Rgba = Rgba(0xb326_1eff);
/// Material's baseline light on error color.
const ON_ERROR: Rgba = Rgba(0xffff_ffff);

fn shown<E: IntoElement>(build: impl Fn() -> E + 'static) -> Vec<u8> {
	let mut app = TestApp::new();
	support::open(&mut app, move || build().into_any_element());
	support::batch(&mut app)
}

/// The frames of what `build` makes, as [`support::frames`] gives them, with each text
/// `text_width` dp wide.
fn laid_out<E: IntoElement>(text_width: f32, build: impl Fn() -> E + 'static) -> Vec<[f32; 4]> {
	support::frames(&shown(build), text_width)
}

/// A badge's anchor, 24 dp square.
fn anchor() -> gpui::Div {
	div().w(px(24.)).h(px(24.))
}

/// A badged box over an [`anchor`], in a row that leaves the box its own width. Its frames, after
/// the row's, are the box's, the anchor's, those of the box's place for the badge and the badge's.
fn badged(badge: fn() -> Badge) -> impl Fn() -> gpui::Div {
	move || div().flex().child(BadgedBox::new(badge(), anchor()))
}

#[test]
fn a_badge_with_no_content_is_a_dot_of_the_error_color_6_dp_across() {
	let bytes = shown(|| div().child(Badge::new()));
	assert_eq!(support::frames(&bytes, 50.)[1], [0., 0., 6., 6.]);
	let stretching = laid_out(50., || {
		div().w(px(100.)).flex().flex_col().child(Badge::new())
	});
	assert_eq!(stretching[1], [0., 0., 6., 6.]);
	let props = support::props(&bytes);
	let dot = props
		.values()
		.find(|props| props.contains(&Prop::Background(ERROR)))
		.expect("a node is the badge's color");
	let radius = dot.iter().find_map(|prop| match prop {
		Prop::TopLeftRadius(radius) => Some(*radius),
		_ => None,
	});
	assert!(
		radius.is_some_and(|radius| radius >= 3.),
		"the dot is round: {dot:?}"
	);
}

#[test]
fn a_badge_with_content_is_at_least_16_dp_with_4_dp_at_each_side_of_it() {
	let small = laid_out(50., || {
		div().child(Badge::new().child(div().w(px(4.)).h(px(4.))))
	});
	assert_eq!((small[1], small[2]), ([0., 0., 16., 16.], [6., 6., 4., 4.]));
	let wide = laid_out(30., || div().child(Badge::new().child("999+")));
	assert_eq!(wide[1], [0., 0., 38., 20.]);
	let narrow = laid_out(4., || div().child(Badge::new().child("8")));
	assert_eq!(narrow[1], [0., 0., 16., 20.]);
	// A parent narrower than the badge.
	let squeezed = laid_out(30., || {
		div().w(px(10.)).flex().child(Badge::new().child("999+"))
	});
	assert_eq!(squeezed[1][2], 38.);
}

#[test]
fn a_badge_s_text_is_on_error_label_small_on_one_line() {
	let bytes = shown(|| Badge::new().child("8"));
	let props = support::props(&bytes);
	let text = props
		.values()
		.find(|props| props.contains(&Prop::Text("8")))
		.expect("the badge shows its text");
	let pill = props
		.values()
		.find(|props| props.contains(&Prop::Background(ERROR)))
		.expect("a node is the badge's color");
	let checked: Vec<_> = pill.iter().chain(text).collect();
	for prop in [
		Prop::TextColor(ON_ERROR),
		Prop::TextSize(11.),
		Prop::FontWeight(500.),
		Prop::LineHeight(16. / 11.),
		// Letter spacing is sent in ems.
		Prop::LetterSpacing(0.5 / 11.),
		Prop::TextWrap(false),
	] {
		assert!(checked.contains(&&prop), "{prop:?} in {checked:#?}");
	}
}

#[test]
fn a_badged_box_is_as_big_as_its_anchor_and_draws_a_dot_6_dp_in_from_its_right_at_its_top() {
	let frames = laid_out(50., badged(Badge::new));
	assert_eq!(frames[1..], [
		[0., 0., 24., 24.],
		[0., 0., 24., 24.],
		[18., 0., 6., 6.],
		[0., 0., 6., 6.]
	]);
}

#[test]
fn a_badge_with_content_starts_12_dp_in_from_the_right_and_reaches_14_dp_down_over_the_top() {
	let short = laid_out(8., badged(|| Badge::new().child("8")));
	assert_eq!(
		(short[1], short[3]),
		([0., 0., 24., 24.], [12., -6., 16., 20.])
	);
	// A badge wider than 12 dp still starts 12 dp in from the box's right, and reaches past it.
	let long = laid_out(30., badged(|| Badge::new().child("999+")));
	assert_eq!(long[3], [12., -6., 38., 20.]);
}

#[test]
fn the_app_s_style_sizes_a_badged_box_which_centers_its_anchor_and_keeps_the_badge_at_its_corner() {
	let frames = laid_out(50., || {
		div().flex().child(
			BadgedBox::new(Badge::new(), div().w(px(24.)).h(px(24.)))
				.w(px(48.))
				.h(px(48.)),
		)
	});
	assert_eq!(frames[1..], [
		[0., 0., 48., 48.],
		[12., 12., 24., 24.],
		[42., 0., 6., 6.],
		[0., 0., 6., 6.]
	]);
}

#[test]
fn a_badged_box_places_its_badge_against_its_padding_box_and_leaves_the_badge_its_style() {
	let padded = laid_out(50., || {
		div()
			.flex()
			.child(BadgedBox::new(Badge::new(), anchor()).p(px(8.)))
	});
	assert_eq!(padded[1..4], [[0., 0., 40., 40.], [8., 8., 24., 24.], [
		34., 0., 6., 6.
	]]);
	// A column that stretches the box across it, with the anchor in the middle.
	let stretched = laid_out(50., || {
		div()
			.w(px(100.))
			.flex()
			.flex_col()
			.child(BadgedBox::new(Badge::new(), anchor()))
	});
	assert_eq!(stretched[1..4], [
		[0., 0., 100., 24.],
		[38., 0., 24., 24.],
		[94., 0., 6., 6.]
	]);
	// A margin that the app gives the badge moves it in its place.
	let moved = laid_out(50., badged(|| Badge::new().ml(px(4.))));
	assert_eq!(moved[3..], [[18., 0., 10., 6.], [4., 0., 6., 6.]]);
}
