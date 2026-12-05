//! A circular progress indicator strokes, with Compose's tokens and the theme's colors, its
//! progress clockwise from the top of a circle over a track the rest of the way, and tells
//! accessibility services its label and progress. An indeterminate one turns, grows and shrinks
//! its stroke with a value that it keeps through renders, and has no track and no progress.

use std::f32::consts::PI;

use gpui::native::{NodeId, Repeat, Role, TestApp};
use gpui::prelude::*;
use gpui::{App, div, px};
use gpui_native_components::CircularProgressIndicator;
use gpui_native_wire::{
	Batch, Binding, Command, DisplayList, Easing, Length, LineCap, Mapping, NodeKind, Op, Paint,
	Prop, PropChange, Rgba, Segment, ValueRange, ValueSource,
};

use crate::support;

const PRIMARY: Rgba = Rgba(0x6750_a4ff);
const SECONDARY_CONTAINER: Rgba = Rgba(0xe8de_f8ff);

/// What the indicator that `build` makes sends the host: the batch that adds it, and the one that
/// draws its canvas once the host lays the canvas out `size` dp wide and tall, as the canvas is
/// as large as the indicator.
fn sent(
	build: impl Fn() -> CircularProgressIndicator + 'static, size: (f32, f32),
) -> (Vec<u8>, Vec<u8>) {
	let mut app = TestApp::new();
	support::open(&mut app, move || build().into_any_element());
	let added = support::batch(&mut app);
	let batch = Batch::parse(&added).expect("the engine writes well-formed batches");
	let mut canvases = batch.ops().filter_map(|op| match op {
		Op::Create {
			node,
			kind: NodeKind::Canvas,
		} => Some(node),
		_ => None,
	});
	let canvas = canvases.next().expect("a node is a canvas");
	app.canvas_size(canvas, size.0, size.1);
	(added, support::batch(&mut app))
}

/// The props of the one node in `bytes` that is a progress indicator.
fn indicator(bytes: &[u8]) -> Vec<Prop<'_>> {
	let mut indicators = support::props(bytes)
		.into_values()
		.filter(|props| props.contains(&Prop::AccessibilityRole(Some(Role::ProgressIndicator))));
	let props = indicators.next().expect("a node is a progress indicator");
	assert!(
		indicators.next().is_none(),
		"one node is a progress indicator"
	);
	props
}

/// A stroke of the indicator's canvas.
#[derive(Debug)]
struct Stroke {
	color: Rgba,
	trim: (f32, f32),
	segments: Vec<Segment>,
}

/// The strokes of the one canvas that `bytes` draws, each 4 dp wide with round caps.
fn strokes(bytes: &[u8]) -> Vec<Stroke> {
	let nodes = support::props(bytes);
	let mut lists = nodes.values().flatten().filter_map(|prop| match prop {
		Prop::DisplayList(list) => Some(list),
		_ => None,
	});
	let list = lists.next().expect("a node is a canvas");
	assert!(lists.next().is_none(), "one node is a canvas");
	drawn(list)
}

/// The strokes of `list`, each 4 dp wide with round caps.
fn drawn(list: &DisplayList<'_>) -> Vec<Stroke> {
	let strokes = list.commands().map(|command| {
		let Command::Stroke {
			stroke,
			paint: Paint::Solid(color),
			segments,
			..
		} = command
		else {
			panic!("the indicator is drawn of solid strokes: {command:?}");
		};
		assert_eq!((stroke.width, stroke.cap), (4., LineCap::Round));
		Stroke {
			color,
			trim: (stroke.trim_start, stroke.trim_end),
			segments: segments.iter().collect(),
		}
	});
	strokes.collect()
}

/// The props that `bytes` binds to values, by node.
fn bindings(bytes: &[u8]) -> Vec<(NodeId, Binding<'_>)> {
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let mut bindings = Vec::new();
	for op in batch.ops() {
		if let Op::SetProps { node, props } = op {
			bindings.extend(props.filter_map(|change| match change {
				PropChange::Bind(binding) => Some((node, binding)),
				_ => None,
			}));
		}
	}
	bindings
}

/// How much of the way around a circle `width` dp across a gap of `gap` dp is.
fn around(gap: f32, width: f32) -> f32 {
	gap / (PI * width)
}

fn assert_trim(expected: (f32, f32), actual: (f32, f32)) {
	assert!(
		(expected.0 - actual.0).abs() < 1e-6 && (expected.1 - actual.1).abs() < 1e-6,
		"trimmed to {actual:?}, not {expected:?}"
	);
}

/// Asserts that `segments` go around the circle as wide as an indicator `width` dp wide, at its
/// top left, through the middle of its stroke, from the top and clockwise.
fn assert_circle(segments: &[Segment], width: f32) {
	let (middle, radius) = (width / 2., (width - 4.) / 2.);
	let mut ends = Vec::new();
	for segment in segments {
		match *segment {
			Segment::MoveTo { x, y } => ends.push((x, y)),
			Segment::CubicTo {
				control_a_x,
				control_a_y,
				control_b_x,
				control_b_y,
				x,
				y,
			} => {
				let &(from_x, from_y) = ends.last().expect("a curve follows where the path starts");
				let bulge = (
					(from_x + 3. * (control_a_x + control_b_x) + x) / 8.,
					(from_y + 3. * (control_a_y + control_b_y) + y) / 8.,
				);
				let from_middle = (bulge.0 - middle).hypot(bulge.1 - middle);
				assert!(
					(from_middle - radius).abs() < 0.01,
					"a curve bulges to {bulge:?}, not {radius} from the middle"
				);
				ends.push((x, y));
			}
			_ => panic!("a circle of curves: {segment:?}"),
		}
	}
	let top = (middle, middle - radius);
	assert_eq!((ends.first(), ends.last()), (Some(&top), Some(&top)));
	let at = |corner: (f32, f32)| ends.iter().position(|end| *end == corner);
	let corners = [
		(middle + radius, middle),
		(middle, middle + radius),
		(middle - radius, middle),
	]
	.map(at);
	assert!(
		corners.iter().all(Option::is_some) && corners.is_sorted(),
		"the circle passes its right, its bottom and its left in turn: {ends:?}"
	);
}

/// Asserts that `props` size the indicator `width` and `height` dp.
fn assert_sized(props: &[Prop<'_>], width: f32, height: f32) {
	for prop in [
		Prop::Width(Length::Dp(width)),
		Prop::Height(Length::Dp(height)),
	] {
		assert!(props.contains(&prop), "{prop:?} is not in {props:?}");
	}
}

#[test]
fn a_determinate_indicator_strokes_its_progress_from_the_top_clockwise_and_its_track_apart_from_it()
{
	let (added, drawn) = sent(
		|| CircularProgressIndicator::determinate("upload", "Uploading", 0.25),
		(40., 40.),
	);
	let props = indicator(&added);
	assert_sized(&props, 40., 40.);
	for prop in [
		Prop::AccessibilityLabel("Uploading"),
		Prop::ValueRange(Some(ValueRange {
			min: 0.,
			max: 1.,
			value: 0.25,
		})),
	] {
		assert!(props.contains(&prop), "{prop:?} is not in {props:?}");
	}
	let strokes = strokes(&drawn);
	let [track, progress] = &strokes[..] else {
		panic!("a track and then the progress: {strokes:?}");
	};
	// Each round cap reaches half the stroke's 4 dp past its end, so the 4 dp gap is 8 dp apart.
	let gap = around(8., 40.);
	assert_eq!(
		(track.color, progress.color),
		(SECONDARY_CONTAINER, PRIMARY)
	);
	assert_trim((0.25 + gap, 1. - gap), track.trim);
	assert_trim((0., 0.25), progress.trim);
	assert_circle(&progress.segments, 40.);
	assert_eq!(track.segments, progress.segments);
}

#[test]
fn a_progress_past_either_end_is_shown_and_told_as_that_end_and_one_that_is_not_a_number_as_0() {
	let gap = around(8., 40.);
	for (progress, shown, track) in [
		(-0.5, 0., (0., 1.)),
		(f32::NEG_INFINITY, 0., (0., 1.)),
		(f32::INFINITY, 1., (1. - gap, 1.)),
		(f32::NAN, 0., (0., 1.)),
		(1.5, 1., (1. - gap, 1.)),
	] {
		let (added, drawn) = sent(
			move || CircularProgressIndicator::determinate("load", "Loading", progress),
			(40., 40.),
		);
		let range = Prop::ValueRange(Some(ValueRange {
			min: 0.,
			max: 1.,
			value: shown,
		}));
		assert!(
			indicator(&added).contains(&range),
			"{progress} is told as {shown}"
		);
		let strokes = strokes(&drawn);
		assert_trim(track, strokes[0].trim);
		assert_trim((0., shown), strokes[1].trim);
	}
}

#[test]
fn where_less_than_two_gaps_are_left_the_track_covers_what_compose_s_negative_sweep_does() {
	let gap = around(8., 40.);
	for (progress, track) in [(0.9, (1. - gap, 0.9 + gap)), (0.95, (1. - gap, 1.))] {
		let (_, drawn) = sent(
			move || CircularProgressIndicator::determinate("load", "Loading", progress),
			(40., 40.),
		);
		assert_trim(track, strokes(&drawn)[0].trim);
	}
}

#[test]
fn the_app_s_style_sizes_the_indicator_and_its_circle_and_gap_go_by_its_width() {
	// As in Compose, the gap goes around a circle as wide as the indicator, and leaves the caps out
	// where the indicator is taller than wide.
	for (size, gap) in [
		((80., 80.), around(8., 80.)),
		((60., 40.), around(8., 60.)),
		((40., 60.), around(4., 40.)),
	] {
		let (added, drawn) = sent(
			move || {
				CircularProgressIndicator::determinate("load", "Loading", 0.5)
					.w(px(size.0))
					.h(px(size.1))
			},
			size,
		);
		assert_sized(&indicator(&added), size.0, size.1);
		let strokes = strokes(&drawn);
		assert_trim((0.5 + gap, 1. - gap), strokes[0].trim);
		assert_circle(&strokes[0].segments, size.0);
	}
}

#[test]
fn an_indeterminate_indicator_is_told_as_a_progress_indicator_with_no_progress() {
	let (added, _) = sent(
		|| CircularProgressIndicator::indeterminate("sync", "Syncing"),
		(40., 40.),
	);
	let props = indicator(&added);
	assert_sized(&props, 40., 40.);
	assert!(props.contains(&Prop::AccessibilityLabel("Syncing")));
	assert!(
		!props
			.iter()
			.any(|prop| matches!(prop, Prop::ValueRange(Some(_)))),
		"{props:?}"
	);
}

#[test]
fn an_indeterminate_indicator_turns_and_grows_with_a_value_that_loops_every_six_seconds() {
	let (added, drawn_bytes) = sent(
		|| CircularProgressIndicator::indeterminate("sync", "Syncing"),
		(40., 40.),
	);
	let created = Batch::parse(&added).expect("the engine writes well-formed batches");
	let looping = created.ops().filter(|op| {
		matches!(op, Op::CreateValue {
			source: ValueSource::Looping {
				period: 6000.,
				repeat: Repeat::Restart,
			},
			..
		})
	});
	assert_eq!(looping.count(), 1, "one value loops every six seconds");

	// Compose's indicator starts at the right of the circle, and the turn adds Compose's global
	// rotation, linear over three turns a period, and its quarter turns, each linear over 300 ms.
	let turns = [
		(0., 90.),
		(0.05, 234.),
		(0.25, 450.),
		(0.3, 594.),
		(0.5, 810.),
		(0.55, 954.),
		(0.75, 1170.),
		(0.8, 1314.),
		(1., 1530.),
	];
	let rotations: Vec<Vec<(f32, f32)>> = bindings(&added)
		.into_iter()
		.filter_map(|(_, binding)| match binding.mapping {
			Mapping::Stops(stops) => Some(
				stops
					.iter()
					.map(|(at, prop)| match prop {
						Prop::Rotation(degrees) => (at, degrees),
						_ => panic!("the indicator is only turned: {prop:?}"),
					})
					.collect(),
			),
			_ => None,
		})
		.collect();
	assert_eq!(rotations, [turns.to_vec()]);

	let bound = bindings(&drawn_bytes);
	let [(_, binding)] = &bound[..] else {
		panic!("the canvas's drawing is bound: {bound:?}");
	};
	let Mapping::Drawings(drawings) = binding.mapping else {
		panic!("the canvas's drawing is bound: {binding:?}");
	};
	assert_eq!(drawings.start(), 0.);
	let shrinking = Easing {
		x1: 0.2,
		y1: 0.,
		x2: 0.,
		y2: 1.,
	};
	let linear = Easing {
		x1: 0.,
		y1: 0.,
		x2: 1.,
		y2: 1.,
	};
	let intervals: Vec<_> = drawings
		.intervals()
		.map(|interval| {
			let [from] = &drawn(&interval.from)[..] else {
				panic!("the indicator is one stroke, with no track");
			};
			let [to] = &drawn(&interval.to)[..] else {
				panic!("the indicator is one stroke, with no track");
			};
			assert_eq!((from.color, to.color), (PRIMARY, PRIMARY));
			assert_circle(&from.segments, 40.);
			(interval.easing, from.trim, to.trim, interval.end)
		})
		.collect();
	assert_eq!(intervals, [
		(linear, (0., 0.1), (0., 0.87), 0.5),
		(shrinking, (0., 0.87), (0., 0.1), 1.),
	]);
}

#[test]
fn indeterminate_indicators_with_two_ids_each_keep_a_value_of_their_own_through_renders() {
	let mut app = TestApp::new();
	support::open(&mut app, || {
		div()
			.child(CircularProgressIndicator::indeterminate("sync", "Syncing"))
			.child(CircularProgressIndicator::indeterminate(
				"upload",
				"Uploading",
			))
			.into_any_element()
	});
	let created = support::ops(&mut app);
	let values = created.iter().filter(|op| op.starts_with("CreateValue"));
	assert_eq!(values.count(), 2, "{created:?}");
	assert!(
		!created.iter().any(|op| op.starts_with("ObserveValue")),
		"the app is not told of each frame of the values, which would render it each frame: \
		 {created:?}"
	);

	app.update(App::refresh_windows);
	let rendered = support::ops(&mut app);
	assert!(
		!rendered.iter().any(|op| op.contains("Value {")),
		"the indicators keep their values: {rendered:?}"
	);
}
