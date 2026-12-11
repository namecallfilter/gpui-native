// `uniform_list` and `UniformList` take their names, their signatures and parts of their doc
// comments from gpui 0.2.2, `src/elements/uniform_list.rs`. The rest is written for this engine.

use std::ops::Range;

use gpui_native_wire as wire;

use crate::element::seal::Sealed;
use crate::element::{ElementKind, NodeElement, RenderRows, RowCount};
use crate::native::{ListElement, ListLayout};
use crate::{
	AnyElement, App, Element, ElementId, InteractiveElement, Interactivity, IntoElement, Pixels,
	StyleRefinement, Styled, Window,
};

/// `uniform_list` provides lazy rendering for a set of items that are of uniform height.
///
/// The list becomes an Android `RecyclerView`, which scrolls it without the app taking part and
/// asks for the items it shows and some around them. `f` is called with those, and each element
/// it returns becomes the views of one item. Until an item's views arrive the list shows a blank
/// in its place, as tall as its items are on average, or as tall as
/// [`row_height_estimate`](crate::native::ListElement::row_height_estimate) says before it has
/// shown any.
///
/// Where the host has yet to ask, as when the list is first shown or gets its first items, `f` is
/// called for the items that the list will show first: those that fill the window at that
/// estimate, and as many again after them. Their views come with the list, so its first frame
/// shows them.
///
/// Every item is laid out on its own, as wide as the list, or as one of its
/// [lanes](crate::native::ListElement::lanes), unless its style gives it a width, and as tall as
/// its content, so items of different heights are shown as they are. A
/// [horizontal](crate::native::ListElement::horizontal) list swaps the width and the height. The
/// list itself takes the size its style gives it and none from its items.
///
/// `f` is called again for every item the host has views for each time the view that renders the
/// list is rendered, and that view is rendered whenever the host asks for other items.
///
/// # Panics
///
/// When the list is rendered, panics if `item_count` is more than `i32::MAX`, the most items an
/// Android list has, or if `f` does not return an element for each item of the range it is given.
#[must_use]
pub fn uniform_list<R>(
	id: impl Into<ElementId>, item_count: usize,
	f: impl 'static + Fn(Range<usize>, &mut Window, &mut App) -> Vec<R>,
) -> UniformList
where
	R: IntoElement,
{
	let render_items = move |range: Range<usize>, window: &mut Window, cx: &mut App| {
		let items = f(range, window, cx).into_iter();
		items.map(IntoElement::into_any_element).collect()
	};
	UniformList {
		item_count,
		render_items: RenderRows::new(render_items),
		interactivity: Interactivity {
			element_id: Some(id.into()),
			..Interactivity::default()
		},
		layout: ListLayout::default(),
	}
}

/// A list element for efficiently laying out and displaying a list of uniform-height elements.
#[derive(Debug)]
pub struct UniformList {
	item_count: usize,
	render_items: RenderRows,
	interactivity: Interactivity,
	layout: ListLayout,
}

impl Styled for UniformList {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.interactivity.base_style
	}
}

impl InteractiveElement for UniformList {
	fn interactivity(&mut self) -> &mut Interactivity {
		&mut self.interactivity
	}
}

impl Sealed for UniformList {}

impl ListElement for UniformList {
	fn row_height_estimate(mut self, height: Pixels) -> Self {
		self.layout.estimate(height);
		self
	}

	fn horizontal(mut self) -> Self {
		self.layout.axis = wire::Axis::Horizontal;
		self
	}

	fn lanes(mut self, lanes: u16) -> Self {
		self.layout.lanes(lanes);
		self
	}

	fn staggered(mut self) -> Self {
		self.layout.staggered = true;
		self
	}
}

impl Element for UniformList {
	fn into_any(self) -> AnyElement {
		AnyElement(ElementKind::Node(NodeElement::List {
			interactivity: self.interactivity,
			rows: RowCount::Fixed(self.item_count),
			render: self.render_items,
			layout: self.layout,
		}))
	}
}

impl IntoElement for UniformList {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}
