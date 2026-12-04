use std::fmt::{self, Debug, Formatter};
use std::marker::PhantomData;

use gpui_native_wire::{BatchWriter, Header, NodeId};

use crate::app::RenderState;
use crate::event_targets::EventTargets;
use crate::native::Base;
use crate::tree::{ListScrolled, Tree};
use crate::{AnyView, App};

/// The variables that can be configured when creating a new window.
///
/// GPUI's options describe a desktop window: its bounds, titlebar, decorations and display. On
/// Android the window is the host Activity's and those have no effect, so there are no options
/// yet.
#[derive(Debug, Default, Clone)]
pub struct WindowOptions {}

/// Holds the state for a specific window.
#[derive(Debug)]
pub struct Window {
	root: Option<AnyView>,
}

impl Window {
	pub(crate) fn new() -> Self {
		Self { root: None }
	}

	pub(crate) fn set_root(&mut self, root: AnyView) {
		self.root = Some(root);
	}
}

/// A window together with the tree the host shows for it.
///
/// The tree is beside the window and not in it, because updating the tree renders components,
/// which are given the window.
#[derive(Debug)]
pub(crate) struct Presentation {
	window: Window,
	tree: Tree,
}

/// What takes a host to the window as it was last rendered.
#[derive(Debug)]
pub(crate) struct Rendered {
	pub(crate) batch: Vec<u8>,
	/// The event targets of what the host shows until it applies `batch`, or `None` if they are
	/// the window's: the batch changes no node.
	pub(crate) shown: Option<EventTargets>,
}

impl Presentation {
	pub(crate) fn new(window: Window) -> Self {
		Self {
			window,
			tree: Tree::new(),
		}
	}

	/// The window, and the event targets of it as it was last rendered.
	pub(crate) fn window_and_event_targets(&mut self) -> (&mut Window, &EventTargets) {
		(&mut self.window, self.tree.event_targets())
	}

	/// The tree, for what a host tells of its views to be recorded in.
	pub(crate) fn tree_mut(&mut self) -> &mut Tree {
		&mut self.tree
	}

	/// Records in the tree where the host has the list `node`, and tells the scroll handler of
	/// the state that the list shows.
	pub(crate) fn list_scrolled(&mut self, cx: &mut App, node: NodeId, scrolled: ListScrolled) {
		let Self { window, tree } = self;
		if let Some((state, event)) = tree.list_scrolled(node, scrolled) {
			state.scrolled(&event, window, cx);
		}
	}

	/// Renders the views that are out of date if the window was invalidated, and returns the batch
	/// that takes a host from `base` to what was rendered and scrolls what a handle was asked to.
	/// Returns `None` if the host already shows all of it.
	pub(crate) fn batch(&mut self, cx: &mut App, header: Header, base: Base) -> Option<Rendered> {
		let Self { window, tree } = self;
		for view in tree.views_of_spliced_lists() {
			cx.notified.insert(view);
			cx.render_state = RenderState::Invalidated;
		}
		if base == Base::LastBatch
			&& cx.render_state == RenderState::UpToDate
			&& !tree.has_scroll_requests()
		{
			return None;
		}
		let mut writer = BatchWriter::new(Vec::new(), header);
		let mut shown = None;
		if cx.render_state == RenderState::Invalidated {
			cx.render_state = RenderState::Rendering;
			// The handle is the element's own, as a view's is that a render puts in its tree.
			let root = window
				.root
				.clone()
				.expect("`open_window` sets the root view before the window can be drawn");
			shown = Some(tree.update(root, window, cx, &mut writer));
			cx.notified.clear();
			cx.render_state = RenderState::UpToDate;
		}
		if base == Base::Nothing {
			// The ops so far change a tree this host does not have. The ops that build the tree
			// as it now is take their place, and this host has no view to touch until it applies
			// them.
			writer = BatchWriter::new(writer.finish(), header);
			tree.snapshot(&mut writer);
			shown = Some(EventTargets::default());
		}
		tree.take_scroll_requests(&mut writer);
		(!writer.is_empty()).then(|| Rendered {
			batch: writer.finish(),
			shown,
		})
	}
}

/// A handle to a window with a specific root view type.
/// Note that this does not keep the window alive on its own.
pub struct WindowHandle<V> {
	state_type: PhantomData<fn(V) -> V>,
}

impl<V> WindowHandle<V> {
	pub(crate) fn new() -> Self {
		Self {
			state_type: PhantomData,
		}
	}
}

impl<V> Copy for WindowHandle<V> {}

impl<V> Clone for WindowHandle<V> {
	fn clone(&self) -> Self {
		*self
	}
}

impl<V> Debug for WindowHandle<V> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("WindowHandle").finish()
	}
}
