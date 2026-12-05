//! A checkbox draws its box and check with Compose's geometry in the theme's colors for its state,
//! moving its drawing to a new state with the theme's motion, in a box 48 dp square that the app's
//! style places. It tells accessibility services it is a checkbox, its label and whether it is
//! checked, and tells the app the state it is to have when it is clicked, unless it is disabled.
//! One that the app does not listen to is only drawn.

use std::cell::Cell;
use std::rc::Rc;

use gpui::native::{NodeId, Role, TestApp};
use gpui::prelude::*;
use gpui::px;
use gpui_native_components::Checkbox;
use gpui_native_wire::{Command, Paint, Prop, Rgba};

use crate::support::{self, frames};

const PRIMARY: Rgba = Rgba(0x6750_a4ff);
const ON_PRIMARY: Rgba = Rgba(0xffff_ffff);
const ON_SURFACE_VARIANT: Rgba = Rgba(0x4945_4fff);
/// `OnSurface` at the 38% of a disabled checkbox's box and outline.
const DISABLED: Rgba = Rgba(0x1d1b_2061);
const TRANSPARENT: Rgba = Rgba(0);

/// What `checkbox` sends the host when it is first shown.
fn shown(checkbox: impl Fn() -> Checkbox + 'static) -> Vec<u8> {
	let mut app = TestApp::new();
	support::open(&mut app, move || checkbox().into_any_element());
	support::batch(&mut app)
}

/// A checkbox labelled "Agree" that the app listens to, checked if `checked` is.
fn listened(checked: bool) -> Checkbox {
	Checkbox::new("agree", "Agree", checked).on_change(|_, _, _| {})
}

/// The node in `bytes` that is told it is a checkbox, and its props.
fn container(bytes: &[u8]) -> (NodeId, Vec<Prop<'_>>) {
	let mut checkboxes = support::props(bytes)
		.into_iter()
		.filter(|(_, props)| props.contains(&Prop::AccessibilityRole(Some(Role::Checkbox))));
	let checkbox = checkboxes.next().expect("a node is a checkbox");
	assert!(checkboxes.next().is_none(), "one node is a checkbox");
	checkbox
}

/// The commands of the one canvas in `bytes`, as text.
fn drawing(bytes: &[u8]) -> Vec<String> {
	let nodes = support::props(bytes);
	let mut lists = nodes.values().flatten().filter_map(|prop| match prop {
		Prop::DisplayList(list) => Some(*list),
		_ => None,
	});
	let list = lists.next().expect("a node is a canvas");
	assert!(lists.next().is_none(), "one node is a canvas");
	list.commands()
		.map(|command| format!("{command:?}"))
		.collect()
}

/// The colors of the box inside the outline, of the outline and of the check that `checkbox` is
/// drawn in, and how much of its check is drawn.
fn drawn(checkbox: fn() -> Checkbox) -> (Rgba, Rgba, Rgba, f32) {
	let bytes = shown(checkbox);
	let nodes = support::props(&bytes);
	let list = nodes
		.values()
		.flatten()
		.find_map(|prop| match prop {
			Prop::DisplayList(list) => Some(*list),
			_ => None,
		})
		.expect("a node is a canvas");
	let commands: Vec<Command<'_>> = list.commands().collect();
	let [
		Command::Quad(fill),
		Command::Quad(outline),
		Command::Stroke {
			stroke,
			paint: Paint::Solid(check),
			..
		},
	] = commands[..]
	else {
		panic!("a checkbox draws two quads and a stroke: {commands:?}");
	};
	(
		fill.background,
		outline.border_color,
		check,
		stroke.trim_end,
	)
}

#[test]
fn a_checkbox_draws_a_box_20_dp_square_with_2_dp_corners_and_outline_and_compose_s_check() {
	assert_eq!(drawing(&shown(|| listened(true))), [
		"Quad(Quad { x: 2.0, y: 2.0, width: 16.0, height: 16.0, top_left_radius: 0.0, \
		 top_right_radius: 0.0, bottom_right_radius: 0.0, bottom_left_radius: 0.0, background: \
		 Rgba(0x6750a4ff), border_top_width: 0.0, border_right_width: 0.0, border_bottom_width: \
		 0.0, border_left_width: 0.0, border_color: Rgba(0x00000000) })",
		"Quad(Quad { x: 0.0, y: 0.0, width: 20.0, height: 20.0, top_left_radius: 2.0, \
		 top_right_radius: 2.0, bottom_right_radius: 2.0, bottom_left_radius: 2.0, background: \
		 Rgba(0x00000000), border_top_width: 2.0, border_right_width: 2.0, border_bottom_width: \
		 2.0, border_left_width: 2.0, border_color: Rgba(0x6750a4ff) })",
		"Stroke { stroke: Stroke { width: 2.0, cap: Square, join: Miter, miter_limit: 4.0, \
		 trim_start: 0.0, trim_end: 1.0 }, dashes: [], paint: Solid(Rgba(0xffffffff)), segments: \
		 [MoveTo { x: 4.0, y: 10.0 }, LineTo { x: 8.0, y: 14.0 }, LineTo { x: 16.0, y: 6.0 }] }",
	]);
}

#[test]
fn a_checkbox_is_drawn_in_the_scheme_s_colors_for_its_state_with_its_check_drawn_if_checked() {
	assert_eq!(
		drawn(|| listened(false)),
		(TRANSPARENT, ON_SURFACE_VARIANT, TRANSPARENT, 0.)
	);
	assert_eq!(drawn(|| listened(true)), (PRIMARY, PRIMARY, ON_PRIMARY, 1.));
	assert_eq!(
		drawn(|| listened(false).disabled(true)),
		(TRANSPARENT, DISABLED, TRANSPARENT, 0.)
	);
	assert_eq!(
		drawn(|| listened(true).disabled(true)),
		(DISABLED, DISABLED, ON_PRIMARY, 1.)
	);
}

#[test]
fn a_checkbox_springs_to_checked_and_fades_to_unchecked_with_the_theme_s_motion_unless_disabled() {
	let transitions = |checkbox: fn() -> Checkbox| {
		let bytes = shown(checkbox);
		let nodes = support::props(&bytes);
		nodes
			.values()
			.flatten()
			.filter_map(|prop| match prop {
				Prop::Transitions(transitions) => Some(format!("{transitions:?}")),
				_ => None,
			})
			.collect::<Vec<_>>()
	};
	let spring = |stiffness: &str, damping_ratio: &str| {
		format!(
			"[Transition {{ prop: DisplayList, timing: Timing {{ kind: Spring, duration: 0.0, x1: \
			 0.0, y1: 0.0, x2: 0.0, y2: 0.0, stiffness: {stiffness}, damping_ratio: \
			 {damping_ratio} }} }}]"
		)
	};
	assert_eq!(transitions(|| listened(true)), [spring("380.0", "0.8")]);
	assert_eq!(transitions(|| listened(false)), [spring("3800.0", "1.0")]);
	assert_eq!(
		transitions(|| listened(true).disabled(true)),
		Vec::<String>::new()
	);
}

#[test]
fn a_checkbox_is_centered_in_a_box_48_dp_square_and_shows_a_ripple_in_a_circle_40_dp_across() {
	let bytes = shown(|| listened(false));
	assert_eq!(frames(&bytes, 0.), [
		[0., 0., 48., 48.],
		[4., 4., 40., 40.],
		[10., 10., 20., 20.],
	]);
	let (_, props) = container(&bytes);
	for prop in [
		Prop::TopLeftRadius(20.),
		Prop::TouchTarget(48.),
		Prop::Ripple(Some(Rgba(0x1d1b_201a))),
	] {
		assert!(props.contains(&prop), "{prop:?} is not in {props:?}");
	}
}

#[test]
fn the_app_s_style_places_and_sizes_the_box_and_the_checkbox_stays_in_its_middle() {
	let bytes = shown(|| listened(false).w(px(100.)).mt(px(8.)));
	assert_eq!(frames(&bytes, 0.), [
		[0., 8., 100., 48.],
		[30., 4., 40., 40.],
		[10., 10., 20., 20.],
	]);
}

#[test]
fn a_checkbox_is_told_a_checkbox_with_its_label_and_whether_it_is_checked() {
	let checked = |checkbox: fn() -> Checkbox| {
		let bytes = shown(checkbox);
		let (_, props) = container(&bytes);
		assert!(props.contains(&Prop::AccessibilityLabel("Agree")));
		props.iter().find_map(|prop| match prop {
			Prop::Checked(checked) => Some(format!("{checked:?}")),
			_ => None,
		})
	};
	assert_eq!(checked(|| listened(false)), Some("Some(False)".to_owned()));
	assert_eq!(checked(|| listened(true)), Some("Some(True)".to_owned()));
}

#[test]
fn a_click_on_a_checkbox_tells_the_app_the_state_it_is_to_have() {
	for checked in [false, true] {
		let told = Rc::new(Cell::new(None));
		let mut app = TestApp::new();
		let telling = Rc::clone(&told);
		support::open(&mut app, move || {
			let telling = Rc::clone(&telling);
			Checkbox::new("agree", "Agree", checked)
				.on_change(move |to, _, _| telling.set(Some(*to)))
				.into_any_element()
		});
		let (node, _) = container(&support::batch(&mut app));
		app.click(node);
		assert_eq!(told.get(), Some(!checked));
	}
}

#[test]
fn a_disabled_checkbox_takes_no_touches_and_is_told_disabled() {
	let bytes = shown(|| listened(true).disabled(true));
	let (_, props) = container(&bytes);
	assert!(props.contains(&Prop::Disabled(true)), "{props:?}");
	assert!(
		!props
			.iter()
			.any(|prop| matches!(prop, Prop::Clickable(_) | Prop::Ripple(_))),
		"a disabled checkbox is not pressed and takes no clicks: {props:?}"
	);
}

#[test]
fn a_checkbox_the_app_does_not_listen_to_is_only_drawn_with_2_dp_around_it_and_takes_its_style() {
	let bytes = shown(|| Checkbox::new("agree", "Agree", true).mt(px(8.)));
	assert_eq!(frames(&bytes, 0.), [[0., 8., 24., 24.], [2., 2., 20., 20.]]);
	let nodes = support::props(&bytes);
	assert!(
		!nodes.values().flatten().any(|prop| matches!(
			prop,
			Prop::AccessibilityRole(_) | Prop::Clickable(_) | Prop::Ripple(_)
		)),
		"a checkbox that is only drawn takes no touches and is told nothing: {nodes:?}"
	);
}
