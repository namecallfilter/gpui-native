//! A switch draws its track and thumb with Compose's sizes in the theme's colors for its state,
//! moving its thumb to a new state with the theme's motion, in a box at least 48 dp tall that the
//! app's style places. While it is pressed, its thumb grows and a layer fades in around it. It
//! tells accessibility services it is a switch, its label and whether it is checked, and tells the
//! app the state it is to have when it is clicked, unless it is disabled. One that the app does not
//! listen to is only drawn.

use std::cell::Cell;
use std::rc::Rc;

use gpui::native::{NodeId, Role, TestApp};
use gpui::prelude::*;
use gpui::px;
use gpui_native_components::Switch;
use gpui_native_wire::{
	Batch, DefiniteLength, Mapping, Op, Prop, Rgba, Timing, TimingKind, Toggled, ValueId,
	ValueSource,
};

use crate::support::{self, frames};

const PRIMARY: Rgba = Rgba(0x6750_a4ff);
const ON_PRIMARY: Rgba = Rgba(0xffff_ffff);
const SURFACE: Rgba = Rgba(0xfef7_ffff);
const SURFACE_CONTAINER_HIGHEST: Rgba = Rgba(0xe6e0_e9ff);
const OUTLINE: Rgba = Rgba(0x7974_7eff);
const TRANSPARENT: Rgba = Rgba(0);
/// The theme's fast spatial motion.
const FAST_SPATIAL: Timing = Timing {
	kind: TimingKind::Spring,
	duration: 0.,
	x1: 0.,
	y1: 0.,
	x2: 0.,
	y2: 0.,
	stiffness: 800.,
	damping_ratio: 0.6,
};

/// What `switch` sends the host when it is first shown.
fn shown(switch: impl Fn() -> Switch + 'static) -> Vec<u8> {
	let mut app = TestApp::new();
	support::open(&mut app, move || switch().into_any_element());
	support::batch(&mut app)
}

/// A switch labelled "Wi-Fi" that the app listens to, checked if `checked` is.
fn listened(checked: bool) -> Switch {
	Switch::new("wifi", "Wi-Fi", checked).on_change(|_, _, _| {})
}

/// The node in `bytes` that is told it is a switch, and its props.
fn container(bytes: &[u8]) -> (NodeId, Vec<Prop<'_>>) {
	let mut switches = support::props(bytes)
		.into_iter()
		.filter(|(_, props)| props.contains(&Prop::AccessibilityRole(Some(Role::Switch))));
	let switch = switches.next().expect("a node is a switch");
	assert!(switches.next().is_none(), "one node is a switch");
	switch
}

/// The colors of the track, of its outline and of the thumb that `switch` is drawn in.
fn drawn(switch: fn() -> Switch) -> (Rgba, Rgba, Rgba) {
	let bytes = shown(switch);
	let mut nodes: Vec<(NodeId, Vec<Prop<'_>>)> = support::props(&bytes).into_iter().collect();
	nodes.sort_by_key(|(node, _)| *node);
	let mut colored = nodes.iter().filter_map(|(_, props)| {
		let background = props.iter().find_map(|prop| match prop {
			Prop::Background(color) => Some(*color),
			_ => None,
		})?;
		let border = props.iter().find_map(|prop| match prop {
			Prop::BorderColor(color) => Some(*color),
			_ => None,
		});
		Some((background, border))
	});
	let (track, outline) = colored.next().expect("the track has a color");
	let (thumb, _) = colored.next().expect("the thumb has a color");
	(track, outline.unwrap_or(TRANSPARENT), thumb)
}

#[test]
fn a_switch_s_track_is_52_by_32_dp_in_a_box_48_dp_tall_and_its_thumb_grows_from_16_to_24_dp() {
	assert_eq!(frames(&shown(|| listened(false)), 0.), [
		[0., 0., 52., 48.],
		[0., 8., 52., 32.],
		[0., 0., 52., 32.],
		[-4., -4., 40., 40.],
		[12., 12., 16., 16.],
		[6., 6., 28., 28.],
		[0., 0., 40., 40.],
	]);
	assert_eq!(frames(&shown(|| listened(true)), 0.)[4], [8., 8., 24., 24.]);
}

#[test]
fn a_checked_switch_s_thumb_is_drawn_20_dp_toward_the_track_s_end() {
	let moved = |switch: fn() -> Switch| {
		let bytes = shown(switch);
		support::props(&bytes)
			.into_values()
			.flatten()
			.find_map(|prop| match prop {
				Prop::TranslateX(x) => Some(x),
				_ => None,
			})
	};
	assert_eq!(moved(|| listened(false)), None);
	assert_eq!(moved(|| listened(true)), Some(DefiniteLength::Dp(20.)));
}

#[test]
fn a_switch_is_drawn_in_the_scheme_s_colors_for_its_state() {
	assert_eq!(drawn(|| listened(true)), (PRIMARY, TRANSPARENT, ON_PRIMARY));
	assert_eq!(
		drawn(|| listened(false)),
		(SURFACE_CONTAINER_HIGHEST, OUTLINE, OUTLINE)
	);
	assert_eq!(
		drawn(|| listened(true).disabled(true)),
		(Rgba(0xe3dd_e4ff), TRANSPARENT, SURFACE),
		"`OnSurface` at 12% over the surface, and the surface"
	);
	assert_eq!(
		drawn(|| listened(false).disabled(true)),
		(Rgba(0xfbf4_fcff), Rgba(0xe3dd_e4ff), Rgba(0xa9a3_aaff)),
		"`SurfaceContainerHighest` and `OnSurface` at 12%, and `OnSurface` at 38%, over the surface"
	);
}

#[test]
fn a_switch_s_thumb_moves_and_grows_with_the_theme_s_fast_spatial_motion() {
	let bytes = shown(|| listened(false));
	let transitions: Vec<String> = support::props(&bytes)
		.into_values()
		.flatten()
		.filter_map(|prop| match prop {
			Prop::Transitions(transitions) => Some(format!("{transitions:?}")),
			_ => None,
		})
		.collect();
	let spring = format!("{FAST_SPATIAL:?}");
	let mut expected = [
		format!(
			"[Transition {{ prop: TranslateX, timing: {spring} }}, Transition {{ prop: TranslateY, timing: {spring} }}]"
		),
		format!(
			"[Transition {{ prop: Width, timing: {spring} }}, Transition {{ prop: Height, timing: {spring} }}]"
		),
	];
	let mut transitions = transitions;
	transitions.sort();
	expected.sort();
	assert_eq!(transitions, expected);
}

#[test]
fn pressing_a_switch_grows_a_thumb_28_dp_across_over_its_own_and_fades_in_a_layer_around_it() {
	let bytes = shown(|| listened(false));
	let (_, props) = container(&bytes);
	let pressed: Vec<_> = props
		.iter()
		.find_map(|prop| match prop {
			Prop::PressValues(values) => Some(values.iter().collect()),
			_ => None,
		})
		.expect("the switch presses a value");
	let batch = Batch::parse(&bytes).expect("the engine writes well-formed batches");
	let created: Vec<(ValueId, ValueSource)> = batch
		.ops()
		.filter_map(|op| match op {
			Op::CreateValue { value, source, .. } => Some((value, source)),
			_ => None,
		})
		.collect();
	let at_once = Timing {
		kind: TimingKind::Tween,
		duration: 0.,
		x1: 0.,
		y1: 0.,
		x2: 1.,
		y2: 1.,
		stiffness: 0.,
		damping_ratio: 0.,
	};
	assert_eq!(
		created,
		[(pressed[0], ValueSource::Pressed {
			press: at_once,
			release: FAST_SPATIAL
		})],
		"the switch is pressed at once and let go with the theme's fast spatial motion"
	);
	let mut bound: Vec<(NodeId, Vec<(f32, Prop<'_>)>)> = support::bindings(&bytes)
		.into_iter()
		.map(|(node, binding)| {
			assert_eq!([binding.value], pressed[..], "the value the switch presses");
			let Mapping::Stops(stops) = binding.mapping else {
				panic!("a pressed prop moves between stops: {binding:?}");
			};
			(node, stops.iter().collect())
		})
		.collect();
	bound.sort_by_key(|(node, stops)| (*node, format!("{stops:?}")));
	let stops: Vec<Vec<(f32, Prop<'_>)>> = bound.into_iter().map(|(_, stops)| stops).collect();
	assert_eq!(stops, [
		vec![(0., Prop::ScaleX(0.)), (1., Prop::ScaleX(1.))],
		vec![(0., Prop::ScaleY(0.)), (1., Prop::ScaleY(1.))],
		vec![
			(0., Prop::Background(TRANSPARENT)),
			(1., Prop::Background(Rgba(0x1d1b_201a)))
		],
	]);
}

#[test]
fn the_app_s_style_places_and_sizes_the_box_and_the_track_stays_in_its_middle() {
	let bytes = shown(|| listened(false).w(px(100.)).mt(px(8.)));
	assert_eq!(frames(&bytes, 0.)[..2], [[0., 8., 100., 48.], [
		24., 8., 52., 32.
	]]);
}

#[test]
fn a_switch_is_told_a_switch_with_its_label_and_whether_it_is_checked_in_48_dp_of_touch() {
	let told = |switch: fn() -> Switch| {
		let bytes = shown(switch);
		let (_, props) = container(&bytes);
		assert!(props.contains(&Prop::AccessibilityLabel("Wi-Fi")));
		assert!(props.contains(&Prop::TouchTarget(48.)));
		props.iter().find_map(|prop| match prop {
			Prop::Checked(checked) => *checked,
			_ => None,
		})
	};
	assert_eq!(told(|| listened(false)), Some(Toggled::False));
	assert_eq!(told(|| listened(true)), Some(Toggled::True));
}

#[test]
fn a_click_on_a_switch_tells_the_app_the_state_it_is_to_have() {
	for checked in [false, true] {
		let told = Rc::new(Cell::new(None));
		let mut app = TestApp::new();
		let telling = Rc::clone(&told);
		support::open(&mut app, move || {
			let telling = Rc::clone(&telling);
			Switch::new("wifi", "Wi-Fi", checked)
				.on_change(move |to, _, _| telling.set(Some(*to)))
				.into_any_element()
		});
		let (node, _) = container(&support::batch(&mut app));
		app.click(node);
		assert_eq!(told.get(), Some(!checked));
	}
}

#[test]
fn a_disabled_switch_takes_no_touches_and_is_told_disabled() {
	let bytes = shown(|| listened(true).disabled(true));
	let (_, props) = container(&bytes);
	assert!(props.contains(&Prop::Disabled(true)), "{props:?}");
	assert!(
		!props
			.iter()
			.any(|prop| matches!(prop, Prop::Clickable(_) | Prop::PressValues(_))),
		"a disabled switch is not pressed and takes no clicks: {props:?}"
	);
	assert_eq!(support::bindings(&bytes), []);
}

#[test]
fn a_switch_the_app_does_not_listen_to_is_only_drawn_in_the_middle_of_its_style() {
	let bytes = shown(|| Switch::new("wifi", "Wi-Fi", true).size(px(80.)));
	assert_eq!(frames(&bytes, 0.)[..2], [[0., 0., 80., 80.], [
		14., 24., 52., 32.
	]]);
	let nodes = support::props(&bytes);
	assert!(
		!nodes.values().flatten().any(|prop| matches!(
			prop,
			Prop::AccessibilityRole(_) | Prop::Clickable(_) | Prop::PressValues(_)
		)),
		"a switch that is only drawn takes no touches and is told nothing: {nodes:?}"
	);
	assert_eq!(support::bindings(&bytes), []);
}
