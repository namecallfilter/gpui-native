// Adapted from Compose Material 3 1.5.0, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/AppBar.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/AppBarTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/AppBarSmallTokens.kt`, `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/AppBarMediumFlexibleTokens.kt` and `compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/tokens/AppBarLargeFlexibleTokens.kt`.
//
// Copyright 2021 The Android Open Source Project
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

//! Top app bars, which display information and actions at the top of a screen, and how they follow
//! the content that scrolls under them.

use std::{fmt, slice};

use gpui::native::{
	Accessibility, AccessibleElement, Bound, DrivenElement, DrivenValue, SafeAreaElement, Sides,
};
use gpui::prelude::*;
use gpui::{
	App, Axis, Context, Div, Entity, Hsla, ListState, Pixels, ReadGlobal, ScrollHandle,
	SharedString, StyleRefinement, Subscription, Window, div, px,
};

use crate::{ColorScheme, IconButton, Theme, TypeStyle, TypeStyleExt, Typography, motion};

/// How tall a small bar is, and a medium or large bar once it is collapsed,
/// `AppBarSmallTokens.ContainerHeight`, in dp.
const SMALL_HEIGHT: f32 = 64.;

/// How tall a medium bar is while it is expanded, `AppBarMediumFlexibleTokens.ContainerHeight`, in
/// dp.
const MEDIUM_HEIGHT: f32 = 112.;

/// How tall a medium bar with a subtitle is while it is expanded,
/// `AppBarMediumFlexibleTokens.LargeContainerHeight`, in dp.
const MEDIUM_SUBTITLED_HEIGHT: f32 = 136.;

/// How tall a large bar is while it is expanded, `AppBarLargeFlexibleTokens.ContainerHeight`, in
/// dp.
const LARGE_HEIGHT: f32 = 120.;

/// How tall a large bar with a subtitle is while it is expanded,
/// `AppBarLargeFlexibleTokens.LargeContainerHeight`, in dp.
const LARGE_SUBTITLED_HEIGHT: f32 = 152.;

/// The space before the navigation icon, after the actions and at each side of the title,
/// `TopAppBarHorizontalPadding`, in dp.
const HORIZONTAL_PADDING: f32 = 4.;

/// The least space before the title's own padding, `TopAppBarTitleInset`, in dp.
const TITLE_INSET: f32 = 12.;

/// How far above the bottom of a medium bar's expanded row the baseline of the last line of its
/// title is, `MediumTitleBottomPadding`, in dp.
const MEDIUM_TITLE_BOTTOM_PADDING: f32 = 24.;

/// How far above the bottom of a large bar's expanded row the baseline of the last line of its
/// title is, `LargeTitleBottomPadding`, in dp.
const LARGE_TITLE_BOTTOM_PADDING: f32 = 28.;

/// The control points of the curve that fades in the title of a collapsing bar's top row,
/// `TopTitleAlphaEasing`: x1, y1, x2 and y2 of a cubic Bézier from (0, 0) to (1, 1).
const TOP_TITLE_ALPHA_EASING: [f32; 4] = [0.8, 0., 0.8, 0.15];

/// How many steps along its easing curve the stops of the top row's title take.
const TOP_TITLE_ALPHA_STEPS: u16 = 12;

/// How far the content scrolls from its top before a one-row bar is in its scrolled color, in dp.
/// Upstream starts a fade to it once the content has scrolled 1% of the bar's 64 dp, 0.64 dp, so
/// the color has changed by the time upstream's starts, and a drag goes past it within a frame.
const SCROLLED_DISTANCE: f32 = 1.;

/// How far above its baseline and below it Roboto, Android's sans serif font, reaches, in parts
/// of its size, as its `hhea` table has them: its ascender and descender, 1900 and 500 units of
/// 2048.
const FONT_ASCENT: f32 = 0.927_734_4;
const FONT_DESCENT: f32 = 0.244_140_63;

/// [Material Design top app bar](https://m3.material.io/components/top-app-bar/overview).
///
/// Top app bars display information and actions at the top of a screen.
///
/// A [small](Self::small) bar has its navigation icon, its title and its actions in one row. A
/// [medium](Self::medium) or [large](Self::large) bar has its navigation icon and its actions in a
/// row at its top, and its title larger in a row under them, which collapses as the content under
/// the bar scrolls, as [`TopAppBarScroll`] says. Then the title fades out of the lower row, and
/// into the top row in the small bar's size. Accessibility services read one of the two titles:
/// the lower one until the bar has collapsed half way, and the top one from there.
///
/// The bar lies over the top of the element it is in, across its width, and takes every touch that
/// starts on it, as an element that [occludes](InteractiveElement::occlude) does. The app puts it
/// over the content, and pads the content's top by
/// [`expanded_height`](Self::expanded_height) and the safe area's top, so that the content starts
/// under the bar. The bar draws its color under the status bar, and pads what is in it by the
/// window's safe area at its top, left and right, so it belongs at the top of the window.
///
/// The bar is on the theme's surface color, and its scrolled color is the surface container color.
/// Its navigation icon is in the on surface color, its actions in the on surface variant color,
/// its title in the on surface color and its subtitle in the on surface variant color. The bar's
/// color, height and layout are its own, whatever the app's style says.
#[derive(IntoElement)]
#[must_use]
pub struct TopAppBar {
	kind: Kind,
	title: SharedString,
	subtitle: Option<SharedString>,
	centered: bool,
	navigation_icon: Option<IconButton>,
	actions: Vec<IconButton>,
	scroll: Option<Entity<TopAppBarScroll>>,
	style: StyleRefinement,
}

/// Which of the bars a [`TopAppBar`] is.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum Kind {
	Small,
	Medium,
	Large,
}

impl fmt::Debug for TopAppBar {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		f.debug_struct("TopAppBar")
			.field("kind", &self.kind)
			.field("title", &self.title)
			.field("subtitle", &self.subtitle)
			.field("centered", &self.centered)
			.field("navigation_icon", &self.navigation_icon)
			.field("actions", &self.actions)
			.finish_non_exhaustive()
	}
}

impl TopAppBar {
	/// A small bar with `title`, as Compose's `TopAppBar` draws it: one row 64 dp tall, with the
	/// title in the theme's title large style.
	pub fn small(title: impl Into<SharedString>) -> Self {
		Self::new(Kind::Small, title.into())
	}

	/// A medium bar with `title`, as Compose's `MediumFlexibleTopAppBar` draws it: 112 dp tall, or
	/// 136 dp with a subtitle, and collapsing to 64 dp, with the title in the theme's headline
	/// medium style while it is expanded.
	pub fn medium(title: impl Into<SharedString>) -> Self {
		Self::new(Kind::Medium, title.into())
	}

	/// A large bar with `title`, as Compose's `LargeFlexibleTopAppBar` draws it: 120 dp tall, or
	/// 152 dp with a subtitle, and collapsing to 64 dp, with the title in the theme's display small
	/// style while it is expanded.
	pub fn large(title: impl Into<SharedString>) -> Self {
		Self::new(Kind::Large, title.into())
	}

	fn new(kind: Kind, title: SharedString) -> Self {
		Self {
			kind,
			title,
			subtitle: None,
			centered: false,
			navigation_icon: None,
			actions: Vec::new(),
			scroll: None,
			style: StyleRefinement::default(),
		}
	}

	/// Puts `subtitle` under the title, which makes a medium or large bar taller.
	pub fn subtitle(mut self, subtitle: impl Into<SharedString>) -> Self {
		self.subtitle = Some(subtitle.into());
		self
	}

	/// Centers the title and the subtitle across the bar, as Compose's `CenterAlignedTopAppBar`
	/// and a `titleHorizontalAlignment` of `CenterHorizontally` do, as far as the navigation icon
	/// and the actions leave room.
	pub fn centered(mut self) -> Self {
		self.centered = true;
		self
	}

	/// Puts `icon` at the start of the bar, in the on surface color.
	pub fn navigation_icon(mut self, icon: IconButton) -> Self {
		self.navigation_icon = Some(icon);
		self
	}

	/// Puts `action` at the end of the bar's actions, in the on surface variant color.
	pub fn action(mut self, action: IconButton) -> Self {
		self.actions.push(action);
		self
	}

	/// Puts `actions` at the end of the bar's actions, in order.
	pub fn actions(mut self, actions: impl IntoIterator<Item = IconButton>) -> Self {
		self.actions.extend(actions);
		self
	}

	/// Has the bar follow the content that `scroll` tracks.
	pub fn scroll(mut self, scroll: &Entity<TopAppBarScroll>) -> Self {
		self.scroll = Some(scroll.clone());
		self
	}

	/// How tall the bar is under the safe area while it is expanded, by which the app pads the
	/// top of the content under it, with the safe area's top, as
	/// `div().pt(bar.expanded_height()).safe_area_padding_at(Sides::TOP)` pads it.
	#[must_use]
	pub fn expanded_height(&self) -> Pixels {
		px(self.kind.expanded_height(self.subtitle.is_some()))
	}
}

impl Kind {
	/// How tall the bar is while it is expanded, in dp.
	fn expanded_height(self, subtitled: bool) -> f32 {
		match (self, subtitled) {
			(Self::Small, _) => SMALL_HEIGHT,
			(Self::Medium, false) => MEDIUM_HEIGHT,
			(Self::Medium, true) => MEDIUM_SUBTITLED_HEIGHT,
			(Self::Large, false) => LARGE_HEIGHT,
			(Self::Large, true) => LARGE_SUBTITLED_HEIGHT,
		}
	}

	/// How far the bar collapses, in dp: a small bar all of its height, and a medium or large bar
	/// to a small bar's height.
	fn distance(self, subtitled: bool) -> f32 {
		match self {
			Self::Small => SMALL_HEIGHT,
			Self::Medium | Self::Large => self.expanded_height(subtitled) - SMALL_HEIGHT,
		}
	}

	/// The styles of the lower row's title, if the bar has a lower row.
	fn lower_title(self, typography: &Typography) -> Option<LowerTitle> {
		match self {
			Self::Small => None,
			Self::Medium => Some(LowerTitle {
				title: typography.headline_medium,
				subtitle: typography.label_large,
				baseline: MEDIUM_TITLE_BOTTOM_PADDING,
			}),
			Self::Large => Some(LowerTitle {
				title: typography.display_small,
				subtitle: typography.title_medium,
				baseline: LARGE_TITLE_BOTTOM_PADDING,
			}),
		}
	}
}

impl Styled for TopAppBar {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl RenderOnce for TopAppBar {
	fn render(self, window: &mut Window, cx: &mut App) -> impl IntoElement {
		let subtitled = self.subtitle.is_some();
		let distance = self.kind.distance(subtitled);
		let following = self.scroll.map_or_else(Following::default, |scroll| {
			scroll.update(cx, |scroll, cx| scroll.follow(distance, cx))
		});
		let theme = Theme::global(cx);
		let scheme = theme.colors.scheme(window);
		let drawn = Drawn {
			title: self.title,
			subtitle: self.subtitle,
			centered: self.centered,
			navigation_icon: self
				.navigation_icon
				.map(|icon| icon.content_color(scheme.on_surface.into())),
			actions: self
				.actions
				.into_iter()
				.map(|action| action.content_color(scheme.on_surface_variant.into()))
				.collect(),
			scheme: &scheme,
			typography: &theme.typography,
		};
		let bar = div().occlude().absolute().top_0().left_0().w_full();
		let mut bar = match self.kind.lower_title(&theme.typography) {
			Some(lower) => drawn.two_rows(bar, lower, distance, &following),
			None => drawn.one_row(bar, &following),
		};
		bar.style().refine(&self.style);
		bar
	}
}

/// What a bar draws, and the colors and type styles it draws it in.
struct Drawn<'a> {
	title: SharedString,
	subtitle: Option<SharedString>,
	centered: bool,
	navigation_icon: Option<IconButton>,
	actions: Vec<IconButton>,
	scheme: &'a ColorScheme,
	typography: &'a Typography,
}

/// The styles of the title and the subtitle in the lower row of a medium or large bar, and how far
/// above the row's bottom the baseline of the last of them is, in dp.
#[derive(Clone, Copy)]
struct LowerTitle {
	title: TypeStyle,
	subtitle: TypeStyle,
	baseline: f32,
}

impl Drawn<'_> {
	/// `bar` as a small bar, which collapses its one row out of sight, and takes its scrolled
	/// color as soon as the content is off its top.
	fn one_row(self, bar: Div, following: &Following) -> Div {
		let scheme = self.scheme;
		let title = self.title(self.typography.title_large, self.typography.label_medium);
		let row = row(self.navigation_icon, title, self.actions, self.centered).overflow_hidden();
		let row = match &following.collapse {
			Some((collapse, _)) => row.bind(
				collapse,
				Bound::height([(0., px(SMALL_HEIGHT)), (SMALL_HEIGHT, px(0.))]),
			),
			None => row.h(px(SMALL_HEIGHT)),
		};
		let bar = match &following.offset {
			Some(offset) => bar.bind(
				offset,
				Bound::background([
					(0., scheme.surface),
					(SCROLLED_DISTANCE, scheme.surface_container),
				]),
			),
			None => bar.bg(scheme.surface),
		};
		bar.child(rows([row]))
	}

	/// `bar` as a medium or large bar, whose lower row, with the title in `lower`'s styles,
	/// collapses by `distance` dp, while the bar takes its scrolled color and the title fades from
	/// the lower row into the top row.
	fn two_rows(self, bar: Div, lower: LowerTitle, distance: f32, following: &Following) -> Div {
		let scheme = self.scheme;
		let past_half = following.collapse.as_ref().is_some_and(|(_, past)| *past);
		let top_title = self.title(self.typography.title_large, self.typography.label_medium);
		let top_title = match &following.collapse {
			Some((collapse, _)) => {
				let stops = motion::curve_points(TOP_TITLE_ALPHA_EASING, TOP_TITLE_ALPHA_STEPS)
					.map(|(part, alpha)| (part * distance, alpha));
				top_title.bind(collapse, Bound::opacity(stops))
			}
			None => top_title.opacity(0.),
		}
		.when(!past_half, |title| {
			title.accessibility(Accessibility::hidden)
		});
		let last_line = if self.subtitle.is_some() {
			lower.subtitle
		} else {
			lower.title
		};
		let lower_title = self
			.title(lower.title, lower.subtitle)
			.when(past_half, |title| {
				title.accessibility(Accessibility::hidden)
			});
		let lower_title = match &following.collapse {
			Some((collapse, _)) => {
				lower_title.bind(collapse, Bound::opacity([(0., 1.), (distance, 0.)]))
			}
			None => lower_title,
		};
		let lower_row = row(None, lower_title, Vec::new(), self.centered)
			.absolute()
			.left_0()
			.bottom_0()
			.w_full()
			.pb(px(lower.baseline) - below_baseline(last_line));
		let lower_row = div().relative().overflow_hidden().child(lower_row);
		let (bar, lower_row) = match &following.collapse {
			Some((collapse, _)) => (
				bar.bind(
					collapse,
					Bound::background([(0., scheme.surface), (distance, scheme.surface_container)]),
				),
				lower_row.bind(
					collapse,
					Bound::height([(0., px(distance)), (distance, px(0.))]),
				),
			),
			None => (bar.bg(scheme.surface), lower_row.h(px(distance))),
		};
		let top_row =
			row(self.navigation_icon, top_title, self.actions, self.centered).h(px(SMALL_HEIGHT));
		bar.child(rows([top_row, lower_row]))
	}

	/// The title in `title_style` over the subtitle in `subtitle_style`, each on one line that
	/// ends in an ellipsis where it does not fit.
	fn title(&self, title_style: TypeStyle, subtitle_style: TypeStyle) -> Div {
		let line = |style: TypeStyle, color: Hsla, text: SharedString| {
			div()
				.truncate()
				.type_style(style)
				.text_color(color)
				.child(text)
		};
		div()
			.flex()
			.flex_col()
			.when(self.centered, Styled::items_center)
			.child(line(
				title_style,
				self.scheme.on_surface.into(),
				self.title.clone(),
			))
			.when_some(self.subtitle.clone(), |title, subtitle| {
				title.child(line(
					subtitle_style,
					self.scheme.on_surface_variant.into(),
					subtitle,
				))
			})
	}
}

/// The rows of a bar, one under another, padded by the safe area at their top, left and right.
fn rows(rows: impl IntoIterator<Item = Div>) -> Div {
	div()
		.safe_area_padding_at(Sides::TOP | Sides::RIGHT | Sides::LEFT)
		.flex()
		.flex_col()
		.children(rows)
}

/// A row of a bar: the navigation icon, or the title's least inset, then `title`, then the
/// actions, each centered down the row. A centered title is centered across the row, and moved
/// from the middle as far as it takes to clear the icon and the actions, as upstream's
/// `TopAppBarLayout` places it.
fn row(
	navigation_icon: Option<IconButton>, title: Div, actions: Vec<IconButton>, centered: bool,
) -> Div {
	let start = div().flex().items_center();
	let start = match navigation_icon {
		Some(icon) => start.pl(px(HORIZONTAL_PADDING)).child(icon),
		None => start.min_w(px(TITLE_INSET)),
	};
	let end = div()
		.flex()
		.items_center()
		.justify_end()
		.pr(px(HORIZONTAL_PADDING))
		.children(actions);
	let title = title.min_w_0().px(px(HORIZONTAL_PADDING));
	let (start, title, end) = if centered {
		(start.flex_1(), title, end.flex_1())
	} else {
		(start.flex_none(), title.flex_1(), end.flex_none())
	};
	div()
		.flex()
		.items_center()
		.child(start)
		.child(title)
		.child(end)
}

/// How far a line of text in `style` reaches below its baseline: half of what its line height is
/// more than its font's height, and the font's descent, as the host lays a line out.
fn below_baseline(style: TypeStyle) -> Pixels {
	style.line_height / 2. + style.size * ((FONT_DESCENT - FONT_ASCENT) / 2.)
}

/// How a [`TopAppBar`] follows the content that scrolls under it, as Compose's
/// `TopAppBarScrollBehavior` has it. The app makes one as it makes the content's [`ScrollHandle`]
/// or [`ListState`], with `cx.new(|cx| TopAppBarScroll::pinned(&handle, cx))`, keeps the entity,
/// and gives it to the bar on each render with [`scroll`](TopAppBar::scroll).
///
/// The host moves the bar as the content scrolls, whether or not the app thread is free. A
/// one-row bar takes its scrolled color as soon as the content scrolls from its top, and goes
/// back to its color as the content comes back to it, where the scroll knows the content's place.
/// A medium or large bar moves to its scrolled color as it collapses.
///
/// Accessibility services are told which of a medium or large bar's titles to read once the app
/// thread is free, so the app is told of each scroll that collapses or expands such a bar.
pub struct TopAppBarScroll {
	follow: Follow,
}

/// What a [`TopAppBarScroll`] has a bar do as the content scrolls.
enum Follow {
	/// The bar stays as it is, and takes its scrolled color while the content is off its top.
	Pinned { offset: Entity<DrivenValue> },
	/// The bar collapses as the content scrolls down, as far as it collapses, and expands as the
	/// content scrolls back up, wherever the content is. Each bar collapses by a value made for
	/// its distance.
	EnterAlways {
		content: Content,
		offset: Option<Entity<DrivenValue>>,
		collapses: Vec<Collapse>,
	},
	/// The bar collapses as far as the content is scrolled from its top.
	ExitUntilCollapsed { collapse: Collapse },
}

/// The content that a [`TopAppBarScroll`] follows.
enum Content {
	Element(ScrollHandle),
	List(ListState),
}

/// A value that collapses a bar, from 0 for expanded to `distance` for collapsed.
struct Collapse {
	value: Entity<DrivenValue>,
	/// How far the bar it collapses collapses, in dp.
	distance: f32,
	/// The value's number, as the host last told it.
	number: f32,
	_changes: Subscription,
}

/// What a bar follows of a [`TopAppBarScroll`] on one render.
#[derive(Default)]
struct Following {
	/// How far the content is scrolled from its top, where the scroll knows it.
	offset: Option<Entity<DrivenValue>>,
	/// The value that collapses the bar, if it collapses, and whether it is collapsed half way or
	/// further.
	collapse: Option<(Entity<DrivenValue>, bool)>,
}

impl fmt::Debug for TopAppBarScroll {
	fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
		let follow = match self.follow {
			Follow::Pinned { .. } => "Pinned",
			Follow::EnterAlways { .. } => "EnterAlways",
			Follow::ExitUntilCollapsed { .. } => "ExitUntilCollapsed",
		};
		f.debug_struct("TopAppBarScroll")
			.field("follow", &follow)
			.finish_non_exhaustive()
	}
}

impl TopAppBarScroll {
	/// A bar that stays as it is while the element that tracks `handle` scrolls, as Compose's
	/// `pinnedScrollBehavior` has it. A one-row bar takes its scrolled color while the element is
	/// scrolled from its top.
	pub fn pinned(handle: &ScrollHandle, cx: &mut Context<Self>) -> Self {
		let offset = cx.new(|cx| DrivenValue::scroll_offset(handle, Axis::Vertical, cx));
		Self {
			follow: Follow::Pinned { offset },
		}
	}

	/// A bar that collapses as the element that tracks `handle` scrolls down, and expands as soon
	/// as it scrolls back up, as Compose's `enterAlwaysScrollBehavior` has it. A small bar
	/// collapses out of sight, and a medium or large bar to its top row. A one-row bar takes its
	/// scrolled color while the element is scrolled from its top.
	pub fn enter_always(handle: &ScrollHandle, cx: &mut Context<Self>) -> Self {
		let offset = cx.new(|cx| DrivenValue::scroll_offset(handle, Axis::Vertical, cx));
		Self {
			follow: Follow::EnterAlways {
				content: Content::Element(handle.clone()),
				offset: Some(offset),
				collapses: Vec::new(),
			},
		}
	}

	/// A bar that collapses as a list that shows `list` scrolls down, and expands as soon as it
	/// scrolls back up, as [`enter_always`](Self::enter_always) has it. A one-row bar keeps its
	/// color.
	pub fn enter_always_in_list(list: &ListState, _cx: &mut Context<Self>) -> Self {
		Self {
			follow: Follow::EnterAlways {
				content: Content::List(list.clone()),
				offset: None,
				collapses: Vec::new(),
			},
		}
	}

	/// A bar that collapses as far as the element that tracks `handle` is scrolled from its top,
	/// and expands only as it comes back to it, as Compose's `exitUntilCollapsedScrollBehavior`
	/// has it. A small bar collapses out of sight, and a medium or large bar to its top row. A
	/// one-row bar takes its scrolled color while the element is scrolled from its top.
	pub fn exit_until_collapsed(handle: &ScrollHandle, cx: &mut Context<Self>) -> Self {
		let offset = cx.new(|cx| DrivenValue::scroll_offset(handle, Axis::Vertical, cx));
		let number = offset.read(cx).number();
		Self {
			follow: Follow::ExitUntilCollapsed {
				collapse: Collapse::new(offset, f32::INFINITY, number, cx),
			},
		}
	}

	/// What a bar that collapses by `distance` dp follows.
	fn follow(&mut self, distance: f32, cx: &mut Context<Self>) -> Following {
		match &mut self.follow {
			Follow::Pinned { offset } => Following {
				offset: Some(offset.clone()),
				collapse: None,
			},
			Follow::EnterAlways {
				content,
				offset,
				collapses,
			} => {
				#[expect(
					clippy::float_cmp,
					reason = "a distance is a whole number of dp, from the bars' heights"
				)]
				let index = if let Some(index) = collapses
					.iter()
					.position(|collapse| collapse.distance == distance)
				{
					index
				} else {
					let value = cx.new(|cx| content.movement(distance, cx));
					collapses.push(Collapse::new(value, distance, 0., cx));
					collapses.len() - 1
				};
				Following {
					offset: offset.clone(),
					collapse: Some(collapses[index].following()),
				}
			}
			Follow::ExitUntilCollapsed { collapse } => {
				collapse.distance = distance;
				Following {
					offset: Some(collapse.value.clone()),
					collapse: Some(collapse.following()),
				}
			}
		}
	}

	/// Takes the number that the host told of `value`, and has the bar it collapses render again
	/// if that moves it across half way.
	fn told(&mut self, value: &Entity<DrivenValue>, cx: &mut Context<Self>) {
		let number = value.read(cx).number();
		let collapses = match &mut self.follow {
			Follow::Pinned { .. } => return,
			Follow::EnterAlways { collapses, .. } => collapses.as_mut_slice(),
			Follow::ExitUntilCollapsed { collapse } => slice::from_mut(collapse),
		};
		if let Some(collapse) = collapses
			.iter_mut()
			.find(|collapse| collapse.value == *value)
		{
			let was = collapse.past_half();
			collapse.number = number;
			if collapse.past_half() != was {
				cx.notify();
			}
		}
	}
}

impl Content {
	/// A value that the content's scrolls move from 0 to `distance`.
	fn movement(&self, distance: f32, cx: &mut Context<DrivenValue>) -> DrivenValue {
		match self {
			Self::Element(handle) => {
				DrivenValue::scroll_movement(handle, Axis::Vertical, 0.0..=distance, cx)
			}
			Self::List(list) => DrivenValue::list_movement(list, 0.0..=distance, cx),
		}
	}
}

impl Collapse {
	/// Follows the host's changes of `value`, which is at `number`.
	fn new(
		value: Entity<DrivenValue>, distance: f32, number: f32, cx: &mut Context<TopAppBarScroll>,
	) -> Self {
		let changes = cx.observe(&value, |scroll, value, cx| scroll.told(&value, cx));
		Self {
			value,
			distance,
			number,
			_changes: changes,
		}
	}

	fn past_half(&self) -> bool {
		self.number >= self.distance / 2.
	}

	fn following(&self) -> (Entity<DrivenValue>, bool) {
		(self.value.clone(), self.past_half())
	}
}
