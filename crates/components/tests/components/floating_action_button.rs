//! A FAB or an extended FAB is drawn with Compose's tokens and the theme's colors, raised, in a box
//! at least 48 dp square that the app's style places, tells accessibility services its label or
//! its text, and runs its handler when it is clicked. An extended FAB's text wraps where its box is
//! narrower than it.

use std::cell::Cell;
use std::collections::HashMap;
use std::rc::Rc;

use gpui::native::{NodeId, Role, TestApp};
use gpui::prelude::*;
use gpui::{ElementId, SharedString, Svg, div, px, svg};
use gpui_native_components::{ExtendedFloatingActionButton, FloatingActionButton};
use gpui_native_wire::{Prop, Rgba};

use crate::support::{self, ADD, Icons, frames};

/// The node of the one FAB in `nodes`, which is its container, and the props it is set.
fn container<'nodes, 'bytes>(
	nodes: &'nodes HashMap<NodeId, Vec<Prop<'bytes>>>,
) -> (NodeId, &'nodes [Prop<'bytes>]) {
	let mut buttons = nodes
		.iter()
		.filter(|(_, props)| props.contains(&Prop::AccessibilityRole(Some(Role::Button))));
	let (node, props) = buttons.next().expect("a node is a button");
	assert!(buttons.next().is_none(), "one node is a button");
	(*node, props)
}

/// The batch that opening a window that shows what `build` returns submits, with the icon in it.
fn shown<E: IntoElement>(build: impl Fn() -> E + 'static) -> Vec<u8> {
	let mut app = TestApp::with_assets(Icons);
	support::open(&mut app, move || build().into_any_element());
	support::batch(&mut app)
}

fn add() -> Svg {
	svg().path("add.svg")
}

#[test]
fn a_fab_is_drawn_with_compose_s_tokens_6_dp_up_and_does_not_change_while_pressed() {
	let bytes = shown(|| FloatingActionButton::new("add", "Add", add()).on_click(|_, _, _| {}));
	let nodes = support::props(&bytes);
	let (_, props) = container(&nodes);
	support::assert_sized(props, 56., 56.);
	let set = format!("{props:?}");
	for prop in [
		"TopLeftRadius(16.0), TopRightRadius(16.0), BottomRightRadius(16.0), BottomLeftRadius(16.0)",
		"Elevation(6.0)",
		"TouchTarget(48.0)",
		"AccessibilityLabel(\"Add\")",
	] {
		assert!(set.contains(prop), "{prop} in {set}");
	}
	for prop in [
		Prop::Background(Rgba(0xeadd_ffff)),
		Prop::Ripple(Some(Rgba(0x2100_5d1a))),
	] {
		assert!(props.contains(&prop), "{prop:?} in {set}");
	}
	assert!(
		!props
			.iter()
			.any(|prop| matches!(prop, Prop::Pressed(_) | Prop::Transitions(_))),
		"a FAB looks the same while it is pressed, but for its ripple: {set}"
	);
	let icon = nodes
		.values()
		.find(|props| props.contains(&Prop::SvgDocument(ADD)))
		.expect("a node shows the icon");
	assert!(
		icon.contains(&Prop::TextColor(Rgba(0x2100_5dff))),
		"the icon is in on_primary_container: {icon:?}"
	);
}

/// The corner radius of the container of `fab`.
fn corners(fab: fn() -> FloatingActionButton) -> f32 {
	let bytes = shown(fab);
	let nodes = support::props(&bytes);
	let (_, props) = container(&nodes);
	props
		.iter()
		.find_map(|prop| match prop {
			Prop::TopLeftRadius(radius) => Some(*radius),
			_ => None,
		})
		.expect("the container is rounded")
}

#[test]
fn each_size_of_fab_takes_its_corners_from_the_theme_s_shapes() {
	assert_eq!(corners(|| FloatingActionButton::new("f", "F", add())), 16.);
	assert_eq!(
		corners(|| FloatingActionButton::small("f", "F", add())),
		12.
	);
	assert_eq!(
		corners(|| FloatingActionButton::medium("f", "F", add())),
		20.
	);
	assert_eq!(
		corners(|| FloatingActionButton::large("f", "F", add())),
		28.
	);
}

#[test]
fn each_size_of_fab_has_its_container_and_icon_in_the_middle_of_its_box() {
	assert_eq!(
		frames(&shown(|| FloatingActionButton::new("f", "F", add())), 0.),
		[[0., 0., 56., 56.], [0., 0., 56., 56.], [16., 16., 24., 24.]]
	);
	assert_eq!(
		frames(&shown(|| FloatingActionButton::small("f", "F", add())), 0.),
		[[0., 0., 48., 48.], [4., 4., 40., 40.], [8., 8., 24., 24.]]
	);
	assert_eq!(
		frames(&shown(|| FloatingActionButton::medium("f", "F", add())), 0.),
		[[0., 0., 80., 80.], [0., 0., 80., 80.], [26., 26., 28., 28.]]
	);
	assert_eq!(
		frames(&shown(|| FloatingActionButton::large("f", "F", add())), 0.),
		[[0., 0., 96., 96.], [0., 0., 96., 96.], [30., 30., 36., 36.]]
	);
	let placed = shown(|| {
		FloatingActionButton::new("f", "F", add())
			.w(px(100.))
			.mt(px(8.))
	});
	assert_eq!(frames(&placed, 0.), [
		[0., 8., 100., 56.],
		[22., 0., 56., 56.],
		[16., 16., 24., 24.],
	]);
}

#[test]
fn a_click_on_a_fab_runs_its_handler() {
	let clicks = Rc::new(Cell::new(0));
	let mut app = TestApp::with_assets(Icons);
	let counted = Rc::clone(&clicks);
	support::open(&mut app, move || {
		let counted = Rc::clone(&counted);
		FloatingActionButton::small("add", "Add", add())
			.on_click(move |_, _, _| counted.set(counted.get() + 1))
			.into_any_element()
	});
	let bytes = support::batch(&mut app);
	let (fab, _) = container(&support::props(&bytes));
	app.click(fab);
	assert_eq!(clicks.get(), 1);
}

#[test]
fn an_extended_fab_is_drawn_with_compose_s_tokens_6_dp_up_in_the_type_style_of_its_size() {
	// The props of the container and of the text.
	let container = |build: fn() -> ExtendedFloatingActionButton| {
		let bytes = shown(build);
		let nodes = support::props(&bytes);
		let text = nodes
			.values()
			.find(|props| props.iter().any(|prop| matches!(prop, Prop::Text(_))))
			.expect("a node shows the text");
		format!("{:?} {text:?}", container(&nodes).1)
	};
	let set = container(|| ExtendedFloatingActionButton::new("e", "Edit", add()));
	for prop in [
		"MinHeight(Dp(56.0))",
		"PaddingRight(Dp(20.0))",
		"PaddingLeft(Dp(16.0))",
		"ColumnGap(Dp(12.0))",
		"TopLeftRadius(16.0), TopRightRadius(16.0), BottomRightRadius(16.0), BottomLeftRadius(16.0)",
		"Background(Rgba(0xeaddffff))",
		"Elevation(6.0)",
		"TouchTarget(48.0)",
		"Ripple(Some(Rgba(0x21005d1a)))",
		"AccessibilityRole(Some(Button))",
		"TextColor(Rgba(0x21005dff)), TextSize(14.0), FontWeight(500.0)",
	] {
		assert!(set.contains(prop), "{prop} in {set}");
	}
	for (build, size, corner) in [
		(
			(|| ExtendedFloatingActionButton::small("e", "Edit", add())) as fn() -> _,
			"FontWeight(500.0), LineHeight(1.5)",
			"TopLeftRadius(16.0)",
		),
		(
			|| ExtendedFloatingActionButton::medium("e", "Edit", add()),
			"TextSize(22.0), LineHeight(1.2727273)",
			"TopLeftRadius(20.0)",
		),
		(
			|| ExtendedFloatingActionButton::large("e", "Edit", add()),
			"TextSize(24.0), LineHeight(1.3333334)",
			"TopLeftRadius(28.0)",
		),
	] {
		let set = container(build);
		assert!(
			set.contains(size) && set.contains(corner),
			"{size} and {corner} in {set}"
		);
	}
}

#[test]
fn each_size_of_extended_fab_lays_out_its_icon_and_text_with_compose_s_spaces() {
	// The box, the container, the icon, the text's room and the text, with a text 50 dp wide.
	assert_eq!(
		frames(
			&shown(|| ExtendedFloatingActionButton::new("e", "E", add())),
			50.
		),
		[
			[0., 0., 122., 56.],
			[0., 0., 122., 56.],
			[16., 16., 24., 24.],
			[52., 18., 50., 20.],
			[0., 0., 50., 20.]
		]
	);
	assert_eq!(
		frames(
			&shown(|| ExtendedFloatingActionButton::small("e", "E", add())),
			50.
		)[..4],
		[
			[0., 0., 114., 56.],
			[0., 0., 114., 56.],
			[16., 16., 24., 24.],
			[48., 18., 50., 20.]
		]
	);
	assert_eq!(
		frames(
			&shown(|| ExtendedFloatingActionButton::medium("e", "E", add())),
			50.
		)[..4],
		[
			[0., 0., 142., 80.],
			[0., 0., 142., 80.],
			[26., 26., 28., 28.],
			[66., 30., 50., 20.]
		]
	);
	assert_eq!(
		frames(
			&shown(|| ExtendedFloatingActionButton::large("e", "E", add())),
			50.
		)[..4],
		[
			[0., 0., 158., 96.],
			[0., 0., 158., 96.],
			[28., 30., 36., 36.],
			[80., 38., 50., 20.]
		]
	);
}

#[test]
fn an_extended_fab_is_at_least_its_least_width_with_what_is_in_it_centered() {
	assert_eq!(
		frames(
			&shown(|| ExtendedFloatingActionButton::new("e", "E", add())),
			0.
		)[..4],
		[
			[0., 0., 80., 56.],
			[0., 0., 80., 56.],
			[20., 16., 24., 24.],
			[56., 18., 0., 20.]
		]
	);
	assert_eq!(
		frames(
			&shown(|| ExtendedFloatingActionButton::small("e", "E", add())),
			0.
		)[..2],
		[[0., 0., 64., 56.], [0., 0., 64., 56.]]
	);
}

#[test]
fn the_box_and_the_container_of_an_extended_fab_in_a_narrower_parent_are_its_least_width_wide() {
	type Size = fn(ElementId, SharedString, Svg) -> ExtendedFloatingActionButton;
	let sizes: [(Size, f32); 4] = [
		(ExtendedFloatingActionButton::new, 80.),
		(ExtendedFloatingActionButton::small, 56.),
		(ExtendedFloatingActionButton::medium, 80.),
		(ExtendedFloatingActionButton::large, 96.),
	];
	for (fab, least) in sizes {
		let frames = frames(
			&shown(move || div().w(px(40.)).child(fab("e".into(), "E".into(), add()))),
			0.,
		);
		assert_eq!(
			[frames[1][2], frames[2][2]],
			[least, least],
			"in a parent 40 dp wide"
		);
	}
}

#[test]
fn an_extended_fab_s_text_takes_the_room_its_parent_leaves_it() {
	// The parent, the box, the container, the icon and the text's room, with a text 80 dp wide in a
	// parent 100 dp wide, where the text's room is 28 dp wide.
	let in_column = shown(|| {
		div()
			.w(px(100.))
			.child(ExtendedFloatingActionButton::new("e", "E", add()))
	});
	assert_eq!(frames(&in_column, 80.)[1..5], [
		[0., 0., 100., 56.],
		[0., 0., 100., 56.],
		[16., 16., 24., 24.],
		[52., 18., 28., 20.],
	]);
	let in_row = shown(|| {
		div()
			.flex()
			.w(px(100.))
			.child(ExtendedFloatingActionButton::new("e", "E", add()))
	});
	assert_eq!(frames(&in_row, 80.)[1..5], [
		[0., 0., 100., 56.],
		[0., 0., 100., 56.],
		[16., 16., 24., 24.],
		[52., 18., 28., 20.],
	]);
}

#[test]
fn a_click_on_an_extended_fab_runs_its_handler() {
	let clicks = Rc::new(Cell::new(0));
	let mut app = TestApp::with_assets(Icons);
	let counted = Rc::clone(&clicks);
	support::open(&mut app, move || {
		let counted = Rc::clone(&counted);
		ExtendedFloatingActionButton::small("edit", "Edit", add())
			.on_click(move |_, _, _| counted.set(counted.get() + 1))
			.into_any_element()
	});
	let bytes = support::batch(&mut app);
	let (fab, _) = container(&support::props(&bytes));
	app.click(fab);
	assert_eq!(clicks.get(), 1);
}
