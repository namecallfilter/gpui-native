//! A canvas bound to a driven value reaches the host as a binding of its drawing: each end of each
//! interval between its stops, drawn by its closures at the canvas's size.

mod batches;

use batches::batches;
use gpui::native::{
	Animated, CubicBezier, DrawingStops, DrivenValue, NodeId, TestApp, Timing, TransitionElement,
	driven_canvas,
};
use gpui::prelude::*;
use gpui::{
	AnyElement, App, Canvas, Entity, Path, PathBuilder, Pixels, Window, WindowOptions, div, point,
	px, rgb,
};
use gpui_native_wire::{
	DisplayListBuf, DrawingsBuf, Easing, FillRule, Interval, Paint, Rgba, Segment,
};

/// Shows what `build` makes of a free value at 0.
struct Screen {
	value: Entity<DrivenValue>,
	build: fn(&Entity<DrivenValue>) -> AnyElement,
}

impl Render for Screen {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		(self.build)(&self.value)
	}
}

fn open(app: &mut TestApp, build: fn(&Entity<DrivenValue>) -> AnyElement) {
	app.update(|cx| {
		let value = cx.new(|cx| DrivenValue::free(0., cx));
		let screen = cx.new(|_| Screen { value, build });
		cx.open_window(WindowOptions::default(), |_, _| screen)
			.expect("the app has no window yet");
	});
}

/// A canvas whose value moves it through red bars at the numbers -1, 1 and 3, 10, 20 and 30 wide.
/// Each end of an interval is drawn as tall as its neighbor is wide.
fn bars(value: &Entity<DrivenValue>) -> Canvas<Path<Pixels>> {
	let stops = DrawingStops::new((-1., 10.), (1., 20.), CubicBezier::EASE)
		.then((3., 30.), CubicBezier::LINEAR);
	driven_canvas(
		value,
		stops,
		|_, end, _, _| {
			let (width, height) = (px(*end.stop), px(*end.neighbor));
			let mut builder = PathBuilder::fill();
			let corners = [
				point(px(0.), px(0.)),
				point(width, px(0.)),
				point(width, height),
				point(px(0.), height),
			];
			builder.add_polygon(&corners, true);
			builder.build().expect("a bar's corners are finite")
		},
		|_, bar, window, _| window.paint_path(bar, rgb(0xff_0000)),
	)
}

/// What [`bars`] sends for a canvas 40 by 30.
fn sent() -> String {
	let bar = |width: f32, height: f32| {
		let mut list = DisplayListBuf::new(40., 30.);
		list.fill(FillRule::EvenOdd, Paint::Solid(Rgba(0xff00_00ff)), &[
			Segment::MoveTo { x: 0., y: 0. },
			Segment::LineTo { x: width, y: 0. },
			Segment::LineTo {
				x: width,
				y: height,
			},
			Segment::LineTo { x: 0., y: height },
			Segment::Close,
		]);
		list
	};
	let mut drawings = DrawingsBuf::new(-1., Interval {
		easing: Easing {
			x1: 0.25,
			y1: 0.1,
			x2: 0.25,
			y2: 1.,
		},
		from: bar(10., 20.).as_list(),
		to: bar(20., 10.).as_list(),
		end: 1.,
	});
	drawings.push(Interval {
		easing: Easing {
			x1: 0.,
			y1: 0.,
			x2: 1.,
			y2: 1.,
		},
		from: bar(20., 30.).as_list(),
		to: bar(30., 20.).as_list(),
		end: 3.,
	});
	bound(&drawings)
}

/// The binding of a canvas's drawing to the value 0 as `drawings`.
fn bound(drawings: &DrawingsBuf) -> String {
	format!("Bind(Binding {{ value: ValueId(0), mapping: Drawings({drawings:?}) }})")
}

#[test]
fn a_canvas_bound_to_a_value_binds_each_end_of_each_interval_drawn_beside_its_neighbor() {
	let mut app = TestApp::new();
	open(&mut app, |value| {
		bars(value).w(px(40.)).h(px(30.)).into_any_element()
	});
	assert_eq!(batches(&mut app).concat(), [
		"CreateValue { value: ValueId(0), number: 0.0, source: Free }",
		"Create { node: NodeId(0), kind: Canvas }",
		&format!(
			"SetProps {{ node: NodeId(0), props: [Set(Width(Dp(40.0))), Set(Height(Dp(30.0))), {}] }}",
			sent()
		),
		"SetRoot { node: NodeId(0) }",
	]);
}

#[test]
fn a_canvas_bound_to_a_value_and_sized_by_layout_follows_it_blank_until_the_host_reports_its_size()
{
	let mut app = TestApp::new();
	open(&mut app, |value| {
		let bars = bars(value).size_full();
		div().w(px(40.)).h(px(30.)).child(bars).into_any_element()
	});
	let blank = DisplayListBuf::default();
	let blank = DrawingsBuf::new(0., Interval {
		easing: Easing {
			x1: 0.,
			y1: 0.,
			x2: 1.,
			y2: 1.,
		},
		from: blank.as_list(),
		to: blank.as_list(),
		end: 1.,
	});
	let created = batches(&mut app).concat();
	for op in [
		"CreateValue { value: ValueId(0), number: 0.0, source: Free }".to_owned(),
		format!(
			"SetProps {{ node: NodeId(1), props: [Set(Width(Fraction(1.0))), Set(Height(Fraction(1.0))), {}] }}",
			bound(&blank)
		),
	] {
		assert!(created.contains(&op), "{op} is not in {created:?}");
	}
	app.update(App::refresh_windows);
	let rendered = batches(&mut app).concat();
	assert!(rendered.is_empty(), "{rendered:?}");

	app.canvas_size(NodeId(1), 40., 30.);
	assert_eq!(batches(&mut app).concat(), [format!(
		"SetProps {{ node: NodeId(1), props: [{}] }}",
		sent()
	)]);
}

#[test]
#[cfg(debug_assertions)]
#[should_panic = "the element's Drawing is bound to a value, so no transition moves it"]
fn a_debug_build_panics_on_a_canvas_bound_to_a_value_with_a_transition_of_its_drawing() {
	let mut app = TestApp::new();
	open(&mut app, |value| {
		bars(value)
			.w(px(40.))
			.h(px(30.))
			.transition(Animated::Drawing, Timing::spring(16., 0.4))
			.into_any_element()
	});
}

#[test]
#[should_panic = "each stop's number is finite and above the one before"]
fn drawing_stops_out_of_order_are_refused_where_they_are_built() {
	let _ = DrawingStops::new((1., ()), (0., ()), CubicBezier::LINEAR);
}

#[test]
#[should_panic = "each stop's number is finite and above the one before"]
fn drawing_stops_at_one_number_are_refused_where_they_are_built() {
	let _ = DrawingStops::new((0., ()), (0., ()), CubicBezier::LINEAR);
}

#[test]
#[should_panic = "each stop's number is finite and above the one before"]
fn drawing_stops_that_are_not_finite_are_refused_where_they_are_built() {
	let _ = DrawingStops::new((0., ()), (f32::INFINITY, ()), CubicBezier::LINEAR);
}
