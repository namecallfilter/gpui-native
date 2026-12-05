//! A circular progress indicator strokes, with Compose's tokens and the theme's colors, its
//! progress clockwise from the top of a circle over a track the rest of the way, and tells
//! accessibility services its label and progress.

use std::f32::consts::PI;

use gpui::native::{Role, TestApp};
use gpui::prelude::*;
use gpui::px;
use gpui_native_components::CircularProgressIndicator;
use gpui_native_wire::{
	Batch, Command, Length, LineCap, NodeKind, Op, Paint, Prop, Rgba, Segment, ValueRange,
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
	// A circle of the radius to the middle of the stroke, from the top and clockwise.
	let mut ends = Vec::new();
	for segment in &progress.segments {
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
				let middle = (
					(from_x + 3. * (control_a_x + control_b_x) + x) / 8.,
					(from_y + 3. * (control_a_y + control_b_y) + y) / 8.,
				);
				let radius = (middle.0 - 20.).hypot(middle.1 - 20.);
				assert!(
					(radius - 18.).abs() < 0.01,
					"a curve bulges to {middle:?}, 18 from the middle"
				);
				ends.push((x, y));
			}
			_ => panic!("a circle of curves: {segment:?}"),
		}
	}
	assert_eq!(ends.first(), Some(&(20., 2.)));
	assert_eq!(ends.last(), Some(&(20., 2.)));
	let at = |corner: (f32, f32)| ends.iter().position(|end| *end == corner);
	let corners = [(38., 20.), (20., 38.), (2., 20.)].map(at);
	assert!(
		corners.iter().all(Option::is_some) && corners.is_sorted(),
		"the circle passes its right, its bottom and its left in turn: {ends:?}"
	);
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
fn where_less_than_two_gaps_are_left_the_track_sweeps_back_from_its_end_as_compose_s_does() {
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
fn the_app_s_style_sizes_the_indicator_and_its_gap_goes_as_far_around_its_width() {
	let (added, drawn) = sent(
		|| CircularProgressIndicator::determinate("load", "Loading", 0.5).size(px(80.)),
		(80., 80.),
	);
	assert_sized(&indicator(&added), 80., 80.);
	assert_trim(
		(0.5 + around(8., 80.), 1. - around(8., 80.)),
		strokes(&drawn)[0].trim,
	);

	// As in Compose, the caps are left out of the gap of an indicator taller than wide.
	let (added, drawn) = sent(
		|| {
			CircularProgressIndicator::determinate("load", "Loading", 0.5)
				.w(px(40.))
				.h(px(60.))
		},
		(40., 60.),
	);
	assert_sized(&indicator(&added), 40., 60.);
	assert_trim(
		(0.5 + around(4., 40.), 1. - around(4., 40.)),
		strokes(&drawn)[0].trim,
	);
}
