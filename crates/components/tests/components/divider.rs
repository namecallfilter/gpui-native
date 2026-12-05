//! A divider is a line of the theme's outline variant color, 1 dp thick, across its parent or down
//! it, which keeps its thickness in a parent too small for its children, and which the app's style
//! sizes.

use gpui::native::TestApp;
use gpui::prelude::*;
use gpui::{AnyElement, div, px};
use gpui_native_components::Divider;
use gpui_native_wire::{Prop, Rgba};

use crate::support;

/// Material's baseline light outline variant.
const OUTLINE_VARIANT: Rgba = Rgba(0xcac4_d0ff);

/// The frames of what `build` makes, which has one divider, as [`support::frames`] gives them,
/// with each text 50 dp wide.
fn laid_out(build: fn() -> AnyElement) -> Vec<[f32; 4]> {
	let mut app = TestApp::new();
	support::open(&mut app, build);
	let added = support::batch(&mut app);
	let colored = support::props(&added)
		.into_values()
		.filter(|props| props.contains(&Prop::Background(OUTLINE_VARIANT)));
	assert_eq!(colored.count(), 1, "one node is the divider's color");
	support::frames(&added, 50.)
}

#[test]
fn a_horizontal_divider_is_1_dp_tall_and_stretches_across_a_column_or_a_block() {
	let column = laid_out(|| {
		div()
			.w(px(200.))
			.flex()
			.flex_col()
			.child(Divider::horizontal())
			.into_any_element()
	});
	assert_eq!(column[1], [0., 0., 200., 1.]);
	let block = laid_out(|| {
		div()
			.w(px(200.))
			.child(Divider::horizontal())
			.into_any_element()
	});
	assert_eq!(block[1], [0., 0., 200., 1.]);
	// A column as wide as its text, which centers its children.
	let centering = laid_out(|| {
		div()
			.flex()
			.flex_col()
			.items_center()
			.child("Above")
			.child(Divider::horizontal())
			.into_any_element()
	});
	assert_eq!(centering[2], [0., 20., 50., 1.]);
}

#[test]
fn a_vertical_divider_is_1_dp_wide_and_stretches_down_a_row() {
	let centering = laid_out(|| {
		div()
			.h(px(40.))
			.flex()
			.items_center()
			.child(Divider::vertical())
			.into_any_element()
	});
	assert_eq!(centering[1], [0., 0., 1., 40.]);
	// A row as tall as its texts.
	let texts = laid_out(|| {
		div()
			.flex()
			.child("Left")
			.child(Divider::vertical())
			.child("Right")
			.into_any_element()
	});
	assert_eq!(texts[2], [50., 0., 1., 20.]);
}

#[test]
fn a_divider_keeps_its_thickness_in_a_parent_too_small_for_its_children() {
	let frames = laid_out(|| {
		div()
			.w(px(200.))
			.h(px(30.))
			.flex()
			.flex_col()
			.child("Above")
			.child(Divider::horizontal())
			.child("Below")
			.into_any_element()
	});
	assert_eq!(frames[2], [0., 20., 200., 1.]);
}

#[test]
fn the_app_s_style_sizes_a_divider() {
	let frames = laid_out(|| {
		div()
			.w(px(200.))
			.child(Divider::horizontal().w(px(100.)).h(px(2.)))
			.into_any_element()
	});
	assert_eq!(frames[1], [0., 0., 100., 2.]);
	let frames = laid_out(|| {
		div()
			.h(px(40.))
			.flex()
			.child(Divider::vertical().w(px(3.)).h(px(10.)))
			.into_any_element()
	});
	assert_eq!(frames[1], [0., 0., 3., 10.]);
}
