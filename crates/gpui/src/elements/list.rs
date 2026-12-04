// `list`, `List`, `ListState` and `ListAlignment` take their names, their signatures and parts of
// their doc comments from gpui 0.2.2, `src/elements/list.rs`. The rest is written for this engine.

use std::cell::RefCell;
use std::fmt::{self, Debug, Formatter};
use std::mem;
use std::ops::Range;
use std::rc::{Rc, Weak};
use std::sync::atomic::{AtomicU64, Ordering};

use gpui_native_wire as wire;

use crate::element::seal::Sealed;
use crate::element::{ElementKind, NodeElement, RenderRows, RowCount, Splice, row_count};
use crate::{
	AnyElement, App, Element, ElementId, Interactivity, IntoElement, Pixels, StyleRefinement,
	Styled, Window,
};

/// Construct a new list element.
///
/// The list becomes an Android `RecyclerView`, as a [`uniform_list`](crate::uniform_list) does,
/// and what is said there of when items are rendered, how they are laid out and what stands in
/// for one whose views have yet to arrive holds for it. `render_item` is called for each item
/// that the host asks for or still has views for.
///
/// The view that renders the list is rendered again at the end of a turn that
/// [spliced](ListState::splice) its state, whether or not it was notified.
///
/// A list is told apart from the elements beside it by its state: it stays where it is scrolled
/// to and keeps the views of its items as those elements come and go, and a list that is given
/// another state is another list, which starts with no views.
#[must_use]
pub fn list(
	state: ListState,
	mut render_item: impl FnMut(usize, &mut Window, &mut App) -> AnyElement + 'static,
) -> List {
	let render_items = move |range: Range<usize>, window: &mut Window, cx: &mut App| {
		range.map(|item| render_item(item, window, cx)).collect()
	};
	let interactivity = Interactivity {
		element_id: Some(state.element_id()),
		..Interactivity::default()
	};
	List {
		state,
		render_items: RenderRows::new(render_items),
		interactivity,
	}
}

/// A list element.
#[derive(Debug)]
pub struct List {
	state: ListState,
	render_items: RenderRows,
	interactivity: Interactivity,
}

impl Styled for List {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.interactivity.base_style
	}
}

impl Sealed for List {}

impl Element for List {
	fn into_any(self) -> AnyElement {
		AnyElement(ElementKind::Node(NodeElement::List {
			interactivity: self.interactivity,
			rows: RowCount::Tracked(self.state),
			render: self.render_items,
		}))
	}
}

impl IntoElement for List {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}

/// The list state that views must hold on behalf of the list element.
///
/// It says how many items the list has and where items come and go. Android scrolls the list, so
/// the state does not say where the list is scrolled to.
#[derive(Clone)]
pub struct ListState(Rc<RefCell<StateInner>>);

impl Debug for ListState {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.write_str("ListState")
	}
}

struct StateInner {
	/// Tells this state apart from every other.
	id: u64,
	item_count: usize,
	alignment: ListAlignment,
	/// What each list that shows this state keeps of its splices. Nothing is kept for a state
	/// that no list shows: a list that starts to show one takes all of its items as new.
	logs: Vec<Weak<RefCell<Vec<Splice>>>>,
}

/// The id of the next state.
static NEXT_ID: AtomicU64 = AtomicU64::new(0);

/// Whether the list is scrolling from top to bottom or bottom to top.
#[derive(Clone, Copy, Debug, Eq, PartialEq)]
pub enum ListAlignment {
	/// The list is scrolling from top to bottom, like most lists.
	Top,
	/// The list is scrolling from bottom to top, like a chat log.
	///
	/// It starts at its last item. While it is scrolled to its bottom it stays there as items
	/// come after the last one, and otherwise it keeps the items it shows where they are.
	Bottom,
}

impl ListState {
	/// Construct a new list state, for storage on a view.
	///
	/// `overdraw` has no effect: the host decides how far around the items in sight it asks for
	/// items.
	///
	/// # Panics
	///
	/// Panics if `item_count` is more than `i32::MAX`, the most items an Android list has.
	#[must_use]
	pub fn new(item_count: usize, alignment: ListAlignment, _overdraw: Pixels) -> Self {
		let state = Self(Rc::new(RefCell::new(StateInner {
			id: NEXT_ID.fetch_add(1, Ordering::Relaxed),
			item_count: 0,
			alignment,
			logs: Vec::new(),
		})));
		state.splice(0..0, item_count);
		state
	}

	/// Reset this instantiation of the list state.
	///
	/// Every item is replaced, so the list shows the new ones from its start: its top, or its
	/// bottom if it is [aligned](ListAlignment::Bottom) there.
	///
	/// # Panics
	///
	/// Panics if `element_count` is more than `i32::MAX`.
	pub fn reset(&self, element_count: usize) {
		self.splice(0..self.item_count(), element_count);
	}

	/// The number of items in this list.
	#[must_use]
	pub fn item_count(&self) -> usize {
		self.0.borrow().item_count
	}

	/// Inform the list state that the items in `old_range` have been replaced
	/// by `count` new items that must be recalculated.
	///
	/// The views of the replaced items go, and the items around them keep their views. New items
	/// that come among the ones the list shows, or right after them, get their views in the same
	/// update of the screen, and the list asks for the others as it comes to show them.
	///
	/// # Panics
	///
	/// Panics if `old_range` is not a range of items that the list has, or if the list would have
	/// more than `i32::MAX` items.
	pub fn splice(&self, old_range: Range<usize>, count: usize) {
		let mut state = self.0.borrow_mut();
		assert!(
			old_range.start <= old_range.end && old_range.end <= state.item_count,
			"a list of {} items has no items {old_range:?} to replace",
			state.item_count
		);
		let kept = state.item_count - old_range.len();
		let item_count = kept.checked_add(count);
		let item_count = item_count.filter(|&items| i32::try_from(items).is_ok());
		state.item_count = item_count.expect("a list has at most `i32::MAX` items");
		let splice = Splice {
			start: row_count(old_range.start),
			removed: row_count(old_range.len()),
			inserted: row_count(count),
		};
		state.logs.retain(|log| {
			let shown = log.upgrade();
			if let Some(log) = &shown {
				log.borrow_mut().push(splice);
			}
			shown.is_some()
		});
	}

	/// What a list is told apart from the elements beside it by.
	fn element_id(&self) -> ElementId {
		ElementId::NamedInteger("gpui::ListState".into(), self.0.borrow().id)
	}

	pub(crate) fn alignment(&self) -> wire::ListAlignment {
		match self.0.borrow().alignment {
			ListAlignment::Top => wire::ListAlignment::Top,
			ListAlignment::Bottom => wire::ListAlignment::Bottom,
		}
	}

	pub(crate) fn row_count(&self) -> u32 {
		row_count(self.0.borrow().item_count)
	}

	/// Keeps the splices of this state from here on for a list that starts to show it.
	pub(crate) fn splices(&self) -> Splices {
		let splices = Splices::default();
		self.0.borrow_mut().logs.push(Rc::downgrade(&splices.0));
		splices
	}
}

/// The splices of a state that a list which shows it has yet to make, oldest first. The list
/// keeps them, and the state keeps none once the list is gone.
#[derive(Debug, Default)]
pub(crate) struct Splices(Rc<RefCell<Vec<Splice>>>);

impl Splices {
	pub(crate) fn is_empty(&self) -> bool {
		self.0.borrow().is_empty()
	}

	pub(crate) fn take(&self) -> Vec<Splice> {
		mem::take(&mut *self.0.borrow_mut())
	}
}
