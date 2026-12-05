//! A FAB is drawn with Compose's tokens and the theme's colors, raised, in a box at least 48 dp
//! square that the app's style places, tells accessibility services its label, and runs its handler
//! when it is clicked.

use std::cell::Cell;
use std::collections::HashMap;
use std::rc::Rc;

use gpui::native::{NodeId, Role, TestApp};
use gpui::prelude::*;
use gpui::{Svg, px, svg};
use gpui_native_components::FloatingActionButton;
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
fn shown(build: impl Fn() -> FloatingActionButton + 'static) -> Vec<u8> {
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
	let set = format!("{props:?}");
	for prop in [
		"Width(Dp(56.0))",
		"Height(Dp(56.0))",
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
