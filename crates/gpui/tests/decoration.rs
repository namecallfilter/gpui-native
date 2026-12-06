//! The border, whether it is an overlay, the corners, the shadows, the elevation, the opacity and
//! the overflow of an element reach the host as the props of its node.

mod batches;
mod support;

use std::sync::Mutex;

use gpui::native::{Animated, Edge, StyledExt, TestApp, Timing, TransitionElement};
use gpui::prelude::*;
use gpui::{AnyElement, BoxShadow, Overflow, div, hsla, point, px, rems, rgb};
use log::{LevelFilter, Log, Metadata, Record};

/// The `SetProps` of each node of `build`'s tree when it is first shown.
fn set_props(build: fn() -> AnyElement) -> Vec<String> {
	let mut app = TestApp::new();
	support::open(&mut app, build);
	let ops = batches::batches(&mut app).concat();
	ops.into_iter()
		.filter(|op| op.starts_with("SetProps"))
		.collect()
}

#[test]
fn an_element_sends_its_border_its_corners_and_its_opacity() {
	let props = set_props(|| {
		div()
			.border_t_1()
			.border_r(px(2.))
			.border_b(rems(0.25))
			.border_color(rgb(0x11_2233))
			.rounded_tl(px(4.))
			.rounded_br(rems(0.5))
			.opacity(0.5)
			.into_any_element()
	});
	assert_eq!(props, [
		"SetProps { node: NodeId(0), props: [Set(BorderTopWidth(1.0)), Set(BorderRightWidth(2.0)), \
		 Set(BorderBottomWidth(4.0)), Set(BorderColor(Rgba(0x112233ff))), Set(Opacity(0.5)), \
		 Set(TopLeftRadius(4.0)), Set(BottomRightRadius(8.0))] }"
	]);
}

#[test]
fn an_element_sends_its_shadows_in_the_order_it_gives_them() {
	let props = set_props(|| {
		div()
			.map(|mut element| {
				element.style().box_shadow = Some(vec![
					BoxShadow {
						color: hsla(0., 0., 0., 0.5),
						offset: point(px(1.), px(2.)),
						blur_radius: px(3.),
						spread_radius: px(-1.),
					},
					BoxShadow {
						color: hsla(0., 0., 1., 1.),
						offset: point(px(0.), px(-4.)),
						blur_radius: px(0.),
						spread_radius: px(2.),
					},
				]);
				element
			})
			.into_any_element()
	});
	assert_eq!(props, [
		"SetProps { node: NodeId(0), props: [Set(BoxShadows([BoxShadow { color: \
		 Rgba(0x00000080), offset_x: 1.0, offset_y: 2.0, blur: 3.0, spread: -1.0 }, BoxShadow { \
		 color: Rgba(0xffffffff), offset_x: 0.0, offset_y: -4.0, blur: 0.0, spread: 2.0 }]))] }"
	]);
}

#[test]
fn an_element_sends_what_it_does_with_what_overflows_it_along_each_axis() {
	let props = set_props(|| {
		div()
			.child(div().overflow_x_hidden())
			.child(div().overflow_y_hidden())
			.child(div().map(|mut element| {
				element.style().overflow.y = Some(Overflow::Clip);
				element
			}))
			.into_any_element()
	});
	assert_eq!(props, [
		"SetProps { node: NodeId(1), props: [Set(OverflowX(Hidden))] }",
		"SetProps { node: NodeId(2), props: [Set(OverflowY(Hidden))] }",
		"SetProps { node: NodeId(3), props: [Set(OverflowY(Clip))] }",
	]);
}

#[test]
fn an_element_sends_whether_its_border_is_an_overlay_and_resets_it_once_it_is_not() {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, || {
		div().border_1().border_overlay().into_any_element()
	});
	let ops = batches::batches(&mut app).concat();
	assert!(
		ops.iter()
			.any(|op| op.starts_with("SetProps") && op.contains("Set(BorderOverlay(true))")),
		"the overlay is sent: {ops:?}"
	);

	support::show(&mut app, &screen, || div().border_1().into_any_element());
	assert_eq!(batches::batches(&mut app).concat(), [
		"SetProps { node: NodeId(0), props: [Reset(BorderOverlay)] }"
	]);
}

#[test]
fn an_element_sends_the_gap_in_its_border() {
	let props = set_props(|| {
		div()
			.border_gap(Edge::Left, px(3.), rems(0.5))
			.into_any_element()
	});
	assert_eq!(props, [
		"SetProps { node: NodeId(0), props: [Set(BorderGapEdge(Left)), Set(BorderGapStart(3.0)), \
		 Set(BorderGapLength(8.0))] }"
	]);
}

#[test]
fn each_element_that_moves_the_widths_of_a_border_that_takes_room_is_warned_of_once() {
	log::set_logger(&LOGGED).expect("no other test of this file sets a logger");
	log::set_max_level(LevelFilter::Warn);
	let mut app = TestApp::new();
	let screen = support::open(&mut app, || {
		let spring = Timing::spring(400., 0.5);
		div()
			.child(div().border_1().transition(Animated::BorderWidths, spring))
			.child(div().border_1().transition(Animated::BorderWidths, spring))
			.into_any_element()
	});
	support::show(&mut app, &screen, || {
		let spring = Timing::spring(400., 0.5);
		div()
			.child(div().border_2().transition(Animated::BorderWidths, spring))
			.child(div().border_2().transition(Animated::BorderWidths, spring))
			.into_any_element()
	});
	let mut unwarned = TestApp::new();
	support::open(&mut unwarned, || {
		let spring = Timing::spring(400., 0.5);
		div()
			.child(
				div()
					.border_1()
					.border_overlay()
					.transition(Animated::BorderWidths, spring),
			)
			.child(div().border_1().transition(Animated::Opacity, spring))
			.child(div().transition(Animated::BorderWidths, spring))
			.into_any_element()
	});

	let logged = LOGGED
		.0
		.lock()
		.expect("no test panics while it holds the lock");
	let warnings = logged
		.iter()
		.filter(|message| message.contains("`Animated::BorderWidths`"))
		.count();
	assert_eq!(warnings, 2, "{logged:?}");
}

/// Keeps each message logged.
struct Logged(Mutex<Vec<String>>);

impl Log for Logged {
	fn enabled(&self, _metadata: &Metadata) -> bool {
		true
	}

	fn log(&self, record: &Record) {
		self.0
			.lock()
			.expect("no test panics while it holds the lock")
			.push(record.args().to_string());
	}

	fn flush(&self) {}
}

static LOGGED: Logged = Logged(Mutex::new(Vec::new()));

#[test]
fn an_opacity_past_either_end_is_sent_as_that_end() {
	let props = set_props(|| {
		div()
			.child(div().opacity(1.5))
			.child(div().opacity(-0.5))
			.into_any_element()
	});
	assert_eq!(props, [
		"SetProps { node: NodeId(2), props: [Set(Opacity(0.0))] }"
	]);
}

#[test]
fn an_element_back_at_the_default_box_resets_its_decoration() {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, || {
		div()
			.border_2()
			.border_color(rgb(0x11_2233))
			.rounded_md()
			.shadow_sm()
			.opacity(0.)
			.into_any_element()
	});
	batches::batches(&mut app);

	support::show(&mut app, &screen, || {
		div()
			.border_0()
			.rounded_none()
			.shadow_none()
			.into_any_element()
	});
	assert_eq!(batches::batches(&mut app).concat(), [
		"SetProps { node: NodeId(0), props: [Reset(BorderTopWidth), Reset(BorderRightWidth), \
		 Reset(BorderBottomWidth), Reset(BorderLeftWidth), Reset(BorderColor), Reset(Opacity), \
		 Reset(BoxShadows), Reset(TopLeftRadius), Reset(TopRightRadius), \
		 Reset(BottomRightRadius), Reset(BottomLeftRadius)] }"
	]);
}

#[test]
fn an_element_sends_its_elevation_what_it_rises_to_while_pressed_and_where_it_exits_to() {
	let mut app = TestApp::new();
	let screen = support::open(&mut app, || {
		div()
			.id("raised")
			.elevation(px(1.))
			.active(|style| style.elevation(px(6.)))
			.transition(Animated::Elevation, Timing::spring(1500., 1.))
			.exit(|style| style.elevation(px(0.)))
			.into_any_element()
	});
	let ops = batches::batches(&mut app).concat();
	let props = ops
		.iter()
		.find(|op| op.starts_with("SetProps"))
		.expect("the element has props");
	for sent in [
		"Set(Elevation(1.0))",
		"Set(Pressed([Elevation(6.0)]))",
		"Transition { prop: Elevation",
		"Set(Exit([Elevation(0.0)]))",
	] {
		assert!(props.contains(sent), "{sent} is not in {props}");
	}

	support::show(&mut app, &screen, || div().id("raised").into_any_element());
	let ops = batches::batches(&mut app).concat();
	assert!(
		ops.iter().any(|op| op.contains("Reset(Elevation)")),
		"an elevation taken away is reset: {ops:?}"
	);
}
