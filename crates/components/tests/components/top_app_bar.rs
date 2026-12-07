//! A top app bar lies over the top of what it is in, takes every touch that starts on it and is
//! as tall as its kind and its subtitle make it under the safe area. A one-row bar takes its
//! scrolled color over the first dp that the content scrolls. A medium or large bar collapses its
//! lower row as its scroll says, fading its title from the lower row into the top row, and
//! accessibility services read it as one label of its title and subtitle. The app hears nothing of
//! the scrolls that move a bar. A centered title is centered across the bar as far as the icons
//! leave room.

use std::collections::HashMap;
use std::iter;

use gpui::native::{Environment, NodeId, TestApp};
use gpui::prelude::*;
use gpui::{
	Context, Edges, Entity, ListAlignment, ListState, ScrollHandle, div, list, px, size, svg,
};
use gpui_native_components::{
	IconButton, Theme, TopAppBar, TopAppBarScroll, TypeStyle, Typography,
};
use gpui_native_wire::{Batch, Binding, DefiniteLength, Length, Mapping, Prop, Rgba};

use crate::support::{self, Icons};

const SURFACE: Rgba = Rgba(0xfef7_ffff);
const SURFACE_CONTAINER: Rgba = Rgba(0xf3ed_f7ff);

/// The bar's title.
const TITLE: &str = "Inbox";

/// What makes a bar, before its scroll.
type Make = fn() -> TopAppBar;

/// How far the safe area covers the top of the screen, in dp.
const STATUS_BAR: f32 = 24.;

/// Opens a window that shows the bar that `bar` makes over a page that tracks `handle`, both in
/// an element 400 dp wide and 800 dp tall.
fn open(app: &mut TestApp, handle: &ScrollHandle, bar: impl Fn() -> TopAppBar + 'static) {
	let handle = handle.clone();
	support::open(app, move || {
		div()
			.relative()
			.w(px(400.))
			.h(px(800.))
			.child(
				div()
					.id("page")
					.size_full()
					.overflow_y_scroll()
					.track_scroll(&handle),
			)
			.child(bar())
			.into_any_element()
	});
}

/// The first batch that a window showing what `bar` makes over a page sends, with the scroll that
/// `scroll` makes for the page's handle, and the batches after it.
fn shown(
	scroll: impl FnOnce(&ScrollHandle, &mut Context<TopAppBarScroll>) -> TopAppBarScroll,
	bar: impl Fn(&Entity<TopAppBarScroll>) -> TopAppBar + 'static,
) -> (TestApp, Vec<u8>, Vec<Vec<u8>>) {
	let mut app = TestApp::with_assets(Icons);
	let handle = ScrollHandle::new();
	let scroll = app.update(|cx| cx.new(|cx| scroll(&handle, cx)));
	open(&mut app, &handle, move || bar(&scroll));
	let mut batches = app.take_batches();
	let bytes = batches.remove(0);
	(app, bytes, batches)
}

fn back() -> IconButton {
	IconButton::standard("back", "Back", svg().path("add.svg"))
}

fn search() -> IconButton {
	IconButton::standard("search", "Search", svg().path("add.svg"))
}

/// The node of the bar, which is the one that occludes.
fn bar_node(bytes: &[u8]) -> NodeId {
	let props = support::props(bytes);
	let mut bars = props
		.iter()
		.filter(|(_, props)| props.contains(&Prop::Occlude(true)));
	let (node, _) = bars.next().expect("a node occludes");
	assert!(bars.next().is_none(), "one node occludes");
	*node
}

/// The nodes that hold each of the bar's titles with its subtitle, in the order they were made:
/// those of the top row before that of the lower row.
fn titles(bytes: &[u8]) -> Vec<NodeId> {
	let batch = Batch::parse(bytes).expect("the engine writes well-formed batches");
	let parents: HashMap<NodeId, NodeId> = support::children(batch.ops())
		.into_iter()
		.flat_map(|(parent, children)| children.into_iter().map(move |child| (child, parent)))
		.collect();
	let mut texts: Vec<NodeId> = support::props(bytes)
		.into_iter()
		.filter(|(_, props)| props.contains(&Prop::Text(TITLE)))
		.map(|(node, _)| node)
		.collect();
	texts.sort();
	texts
		.into_iter()
		.map(|text| parents[&parents[&text]])
		.collect()
}

/// The bindings that `bytes` gives `node`.
fn bound(bytes: &[u8], node: NodeId) -> Vec<Binding<'_>> {
	support::bindings(bytes)
		.into_iter()
		.filter(|(bound, _)| *bound == node)
		.map(|(_, binding)| binding)
		.collect()
}

/// The stops of the one binding in `bindings` of the prop that `prop` is.
fn stops<'a>(bindings: &[Binding<'a>], prop: Prop<'_>) -> support::Stops<'a> {
	let mut bound = bindings
		.iter()
		.filter(|binding| binding.prop() == prop.id());
	let binding = bound.next().expect("the prop is bound");
	assert!(bound.next().is_none(), "the prop is bound once");
	match binding.mapping {
		Mapping::Stops(stops) => stops.iter().collect(),
		other => panic!("the prop is bound through stops, not {other:?}"),
	}
}

/// The frame of `node`, as `[x, y, width, height]` in the node it is in, on a screen whose safe
/// area covers its top by [`STATUS_BAR`] dp, where every text is `text_width` dp wide.
fn frame(bytes: &[u8], node: NodeId, text_width: f32) -> [f32; 4] {
	let screen = Environment {
		viewport_size: size(px(400.), px(800.)),
		safe_area: Edges {
			top: px(STATUS_BAR),
			..Edges::default()
		},
		..Environment::default()
	};
	let frames = support::frames_in(bytes, text_width, &screen);
	frames[usize::try_from(node.0).expect("a node id fits a usize") - 1]
}

#[test]
fn each_bar_lies_over_the_top_as_tall_under_the_safe_area_as_its_kind_and_its_subtitle_make_it() {
	type Kind = fn(&'static str) -> TopAppBar;
	let kinds: [(Kind, bool, f32); 6] = [
		(|title| TopAppBar::small(title), false, 64.),
		(|title| TopAppBar::small(title), true, 64.),
		(|title| TopAppBar::medium(title), false, 112.),
		(|title| TopAppBar::medium(title), true, 136.),
		(|title| TopAppBar::large(title), false, 120.),
		(|title| TopAppBar::large(title), true, 152.),
	];
	for (kind, subtitled, height) in kinds {
		let make = move || {
			let bar = kind(TITLE).navigation_icon(back()).action(search());
			if subtitled { bar.subtitle("Mail") } else { bar }
		};
		assert_eq!(make().expanded_height(), px(height));
		let mut app = TestApp::with_assets(Icons);
		open(&mut app, &ScrollHandle::new(), make);
		let bytes = support::batch(&mut app);
		let bar = bar_node(&bytes);
		assert_eq!(
			frame(&bytes, bar, 100.),
			[0., 0., 400., STATUS_BAR + height],
			"a bar {height} dp tall"
		);
	}
}

#[test]
fn a_one_row_bar_takes_its_scrolled_color_over_the_first_dp_that_the_content_scrolls() {
	let (_, bytes, _) = shown(TopAppBarScroll::pinned, |scroll| {
		TopAppBar::small(TITLE).scroll(scroll)
	});
	let bar = bound(&bytes, bar_node(&bytes));
	assert_eq!(stops(&bar, Prop::Background(SURFACE)), [
		(0., Prop::Background(SURFACE)),
		(1., Prop::Background(SURFACE_CONTAINER))
	]);
	let ops = format!(
		"{:?}",
		Batch::parse(&bytes)
			.expect("a batch")
			.ops()
			.collect::<Vec<_>>()
	);
	assert!(
		ops.contains("source: ScrollOffset { axis: Vertical }"),
		"{ops}"
	);
}

#[test]
fn a_pinned_bar_with_two_rows_keeps_its_color_and_its_lower_title() {
	let (_, bytes, _) = shown(TopAppBarScroll::pinned, |scroll| {
		TopAppBar::large(TITLE).scroll(scroll)
	});
	assert!(support::bindings(&bytes).is_empty(), "nothing is bound");
	let props = support::props(&bytes);
	assert!(props[&bar_node(&bytes)].contains(&Prop::Background(SURFACE)));
	let [top, lower] = titles(&bytes)[..] else {
		panic!("the bar has two titles");
	};
	assert!(props[&top].contains(&Prop::Opacity(0.)));
	assert!(
		!props[&lower]
			.iter()
			.any(|prop| matches!(prop, Prop::Opacity(_)))
	);
}

#[test]
fn a_bar_with_two_rows_collapses_its_lower_row_as_far_as_the_content_is_scrolled_from_its_top() {
	let (_, bytes, _) = shown(TopAppBarScroll::exit_until_collapsed, |scroll| {
		TopAppBar::medium(TITLE)
			.navigation_icon(back())
			.scroll(scroll)
	});
	let ops = format!(
		"{:?}",
		Batch::parse(&bytes)
			.expect("a batch")
			.ops()
			.collect::<Vec<_>>()
	);
	assert!(
		ops.contains("source: ScrollOffset { axis: Vertical }"),
		"{ops}"
	);
	let bar = bar_node(&bytes);
	assert_eq!(stops(&bound(&bytes, bar), Prop::Background(SURFACE)), [
		(0., Prop::Background(SURFACE)),
		(48., Prop::Background(SURFACE_CONTAINER))
	]);
	let [top, lower] = titles(&bytes)[..] else {
		panic!("the bar has two titles");
	};
	let lower_title = stops(&bound(&bytes, lower), Prop::Opacity(1.));
	let top_title = stops(&bound(&bytes, top), Prop::Opacity(1.));
	assert_eq!(support::shown_at(&lower_title, 24.), Prop::Opacity(0.5));
	assert_eq!(support::shown_at(&lower_title, 100.), Prop::Opacity(0.));
	assert_eq!(top_title.first(), Some(&(0., Prop::Opacity(0.))));
	assert_eq!(top_title.last(), Some(&(48., Prop::Opacity(1.))));
	let Prop::Opacity(half) = support::shown_at(&top_title, 24.) else {
		panic!("the top title's opacity is bound");
	};
	assert!(
		(0.03..0.06).contains(&half),
		"the top title is barely in at half way, as TopTitleAlphaEasing has it, not {half}"
	);
	let all = support::bindings(&bytes);
	let (row, height) = all
		.iter()
		.find(|(_, binding)| binding.prop() == Prop::Height(Length::Auto).id())
		.expect("the lower row's height is bound");
	let Mapping::Stops(heights) = height.mapping else {
		panic!("the height is bound through stops");
	};
	let heights: support::Stops<'_> = heights.iter().collect();
	let at_half = support::shown_at(&heights, 24.);
	assert_eq!(at_half, Prop::Height(Length::Dp(24.)));
	let frames = support::frames_shown(&[&bytes], 100., [(*row, at_half)]);
	let index = |node: NodeId| usize::try_from(node.0).expect("a node id fits a usize") - 1;
	assert_eq!(frames[index(bar)][3], 64. + 24.);
	let collapsed =
		support::frames_shown(&[&bytes], 100., [(*row, support::shown_at(&heights, 500.))]);
	assert_eq!(collapsed[index(bar)][3], 64.);
}

#[test]
fn the_last_line_of_a_lower_title_has_its_baseline_as_far_above_the_bar_s_bottom_as_its_kind_says()
{
	/// How far above its baseline and below it Roboto, Android's sans serif font, reaches, in parts
	/// of its size: its `hhea` ascender and descender, 1900 and 500 units of 2048.
	const ASCENT: f32 = 1900. / 2048.;
	const DESCENT: f32 = 500. / 2048.;
	struct Case {
		make: Make,
		last_line: fn(&Typography) -> TypeStyle,
		baseline: f32,
	}
	let cases = [
		Case {
			make: || TopAppBar::medium(TITLE),
			last_line: |styles| styles.headline_medium,
			baseline: 24.,
		},
		Case {
			make: || TopAppBar::large(TITLE).subtitle("Mail"),
			last_line: |styles| styles.title_medium,
			baseline: 28.,
		},
	];
	for Case {
		make,
		last_line,
		baseline,
	} in cases
	{
		let mut app = TestApp::with_assets(Icons);
		open(&mut app, &ScrollHandle::new(), make);
		let bytes = support::batch(&mut app);
		let style = app.update(|cx| {
			use gpui::ReadGlobal;
			last_line(&Theme::global(cx).typography)
		});
		// The host lays a line out with half of its leading above the font and half below.
		let below =
			f32::from(style.line_height) / 2. + f32::from(style.size) * (DESCENT - ASCENT) / 2.;
		let padded: Vec<f32> = support::props(&bytes)
			.into_values()
			.flatten()
			.filter_map(|prop| match prop {
				Prop::PaddingBottom(DefiniteLength::Dp(dp)) if dp > 0. => Some(dp),
				_ => None,
			})
			.collect();
		let [padded] = padded[..] else {
			panic!("the lower row alone pads its bottom: {padded:?}");
		};
		assert!(
			(padded - (baseline - below)).abs() < 1e-4,
			"the baseline is {baseline} dp above the bar's bottom, not {}",
			padded + below
		);
	}
}

#[test]
fn accessibility_services_read_a_bar_with_two_rows_as_one_label_of_its_title_and_subtitle() {
	let cases: [(Make, &str); 2] = [
		(|| TopAppBar::large(TITLE).subtitle("Mail"), "Inbox, Mail"),
		(|| TopAppBar::medium(TITLE), "Inbox"),
	];
	for (make, label) in cases {
		let (_, bytes, _) = shown(TopAppBarScroll::exit_until_collapsed, move |scroll| {
			make().scroll(scroll)
		});
		let props = support::props(&bytes);
		assert!(
			props[&bar_node(&bytes)].contains(&Prop::AccessibilityLabel(label)),
			"the bar is labelled {label}"
		);
		for title in titles(&bytes) {
			assert!(
				props[&title].contains(&Prop::AccessibilityHidden(true)),
				"services read neither row's title"
			);
		}
	}
	let (_, bytes, _) = shown(TopAppBarScroll::enter_always, |scroll| {
		TopAppBar::small(TITLE).scroll(scroll)
	});
	let props = support::props(&bytes);
	let [title] = titles(&bytes)[..] else {
		panic!("a small bar has one title");
	};
	assert!(!props[&title].contains(&Prop::AccessibilityHidden(true)));
	assert!(
		!props[&bar_node(&bytes)]
			.iter()
			.any(|prop| matches!(prop, Prop::AccessibilityLabel(_))),
		"services read a small bar's one title"
	);
}

#[test]
fn the_app_hears_nothing_of_the_scrolls_that_move_a_bar() {
	type Scroll = fn(&ScrollHandle, &mut Context<TopAppBarScroll>) -> TopAppBarScroll;
	let scrolls: [Scroll; 3] = [
		TopAppBarScroll::pinned,
		TopAppBarScroll::enter_always,
		TopAppBarScroll::exit_until_collapsed,
	];
	let kinds: [Make; 2] = [
		|| TopAppBar::small(TITLE),
		|| TopAppBar::large(TITLE).subtitle("Mail"),
	];
	for scroll in scrolls {
		for make in kinds {
			let (mut app, bytes, later) = shown(scroll, move |scroll| make().scroll(scroll));
			for batch in iter::once(&bytes).chain(&later) {
				let ops = format!(
					"{:?}",
					Batch::parse(batch)
						.expect("a batch")
						.ops()
						.collect::<Vec<_>>()
				);
				assert!(!ops.contains("ObserveValue"), "{ops}");
			}
			for (_, binding) in support::bindings(&bytes) {
				for number in [10., 44., 300.] {
					app.value_changed(binding.value, number);
				}
			}
			assert!(
				app.take_batches().is_empty(),
				"the bar renders nothing for a scroll"
			);
		}
	}
}

#[test]
fn a_bar_that_enters_always_collapses_by_a_value_that_the_scrolls_move_as_far_as_it_collapses() {
	let (_, bytes, later) = shown(TopAppBarScroll::enter_always, |scroll| {
		TopAppBar::small(TITLE).scroll(scroll)
	});
	let ops = format!(
		"{:?}",
		Batch::parse(&bytes)
			.expect("a batch")
			.ops()
			.collect::<Vec<_>>()
	);
	assert!(
		ops.contains("source: ScrollMovement { axis: Vertical, min: 0.0, max: 64.0 }"),
		"{ops}"
	);
	let bar = bar_node(&bytes);
	let color = bound(&bytes, bar);
	assert_eq!(
		stops(&color, Prop::Background(SURFACE)).last(),
		Some(&(1., Prop::Background(SURFACE_CONTAINER)))
	);
	let row = support::bindings(&bytes)
		.into_iter()
		.find(|(_, binding)| binding.prop() == Prop::Height(Length::Auto).id())
		.expect("the row's height is bound")
		.1;
	assert_ne!(
		row.value, color[0].value,
		"the row collapses by its own value"
	);
	let links = format!("ScrollValues([{:?}, {:?}])", color[0].value, row.value);
	assert!(
		later.iter().any(|bytes| {
			Batch::parse(bytes)
				.expect("a batch")
				.ops()
				.any(|op| format!("{op:?}").contains(&links))
		}),
		"the page moves the value the bar makes on its first render once it is made"
	);
	let Mapping::Stops(heights) = row.mapping else {
		panic!("the height is bound through stops");
	};
	assert_eq!(heights.iter().collect::<Vec<_>>(), [
		(0., Prop::Height(Length::Dp(64.))),
		(64., Prop::Height(Length::Dp(0.)))
	]);
	let (_, bytes, _) = shown(TopAppBarScroll::enter_always, |scroll| {
		TopAppBar::large(TITLE).subtitle("Mail").scroll(scroll)
	});
	let ops = format!(
		"{:?}",
		Batch::parse(&bytes)
			.expect("a batch")
			.ops()
			.collect::<Vec<_>>()
	);
	assert!(
		ops.contains("source: ScrollMovement { axis: Vertical, min: 0.0, max: 88.0 }"),
		"{ops}"
	);
}

#[test]
fn a_bar_over_a_list_collapses_as_the_list_scrolls_and_keeps_its_color() {
	let mut app = TestApp::with_assets(Icons);
	let messages = ListState::new(20, ListAlignment::Top, px(0.));
	let scroll = app.update(|cx| cx.new(|cx| TopAppBarScroll::enter_always_in_list(&messages, cx)));
	support::open(&mut app, move || {
		div()
			.relative()
			.w(px(400.))
			.h(px(800.))
			.child(
				list(messages.clone(), |_, _, _| {
					div().h(px(40.)).into_any_element()
				})
				.size_full(),
			)
			.child(TopAppBar::small(TITLE).scroll(&scroll))
			.into_any_element()
	});
	let bytes = app.take_batches().remove(0);
	let ops = format!(
		"{:?}",
		Batch::parse(&bytes)
			.expect("a batch")
			.ops()
			.collect::<Vec<_>>()
	);
	assert!(
		ops.contains("source: ScrollMovement { axis: Vertical, min: 0.0, max: 64.0 }"),
		"{ops}"
	);
	assert!(
		bound(&bytes, bar_node(&bytes)).is_empty(),
		"the bar's color is not bound"
	);
}

#[test]
fn a_centered_title_is_centered_across_the_bar_as_far_as_the_icons_leave_room() {
	fn title_x(bar: impl Fn() -> TopAppBar + 'static, text_width: f32) -> f32 {
		let mut app = TestApp::with_assets(Icons);
		open(&mut app, &ScrollHandle::new(), bar);
		let bytes = support::batch(&mut app);
		frame(&bytes, titles(&bytes)[0], text_width)[0]
	}
	let start = || {
		TopAppBar::small(TITLE)
			.navigation_icon(back())
			.action(search())
	};
	assert_eq!(title_x(start, 100.), 52., "after the navigation icon");
	assert_eq!(
		title_x(|| TopAppBar::small(TITLE), 100.),
		12.,
		"after the title inset"
	);
	let centered = move || start().centered();
	// The title with its padding is 108 dp wide, in the middle of 400.
	assert_eq!(title_x(centered, 100.), 146.);
	// One 300 dp wide does not fit between the icons, which are 52 dp wide at each end.
	assert_eq!(title_x(centered, 300.), 52.);
	// One 208 dp wide with its padding ends 4 dp into two actions in the middle, so it moves left.
	let two = move || centered().action(search());
	assert_eq!(title_x(two, 200.), 92.);
}
