use std::fmt::{self, Debug, Formatter};
use std::marker::PhantomData;

use gpui_native_wire::{AttachmentId, BatchSeq, BatchWriter, Header};

use crate::App;
use crate::tree::Tree;
use crate::view::AnyView;

/// Hosts cannot re-attach yet, so every batch belongs to the first attachment.
const ATTACHMENT: AttachmentId = AttachmentId(1);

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
	dirty: bool,
}

impl Window {
	pub(crate) fn new() -> Self {
		Self {
			root: None,
			dirty: true,
		}
	}

	pub(crate) fn set_root(&mut self, root: AnyView) {
		self.root = Some(root);
	}

	pub(crate) fn invalidate(&mut self) {
		self.dirty = true;
	}
}

/// A window together with the tree the host shows for it.
///
/// The tree is beside the window and not in it, because updating the tree renders components,
/// which are given the window.
#[derive(Debug)]
pub(crate) struct Presentation {
	pub(crate) window: Window,
	tree: Tree,
	next_seq: BatchSeq,
}

impl Presentation {
	pub(crate) fn new(window: Window) -> Self {
		Self {
			window,
			tree: Tree::new(),
			next_seq: BatchSeq(1),
		}
	}

	/// Renders the root view if the window was invalidated, and returns the batch that brings the
	/// host up to date. Returns `None` if the host already shows what was rendered.
	pub(crate) fn draw(&mut self, cx: &mut App) -> Option<Vec<u8>> {
		let Self {
			window,
			tree,
			next_seq,
		} = self;
		if !window.dirty {
			return None;
		}
		window.dirty = false;

		let render = window
			.root
			.as_ref()
			.expect("`open_window` sets the root view before the window can be drawn")
			.renderer();
		let element = render(window, cx);

		let header = Header {
			attachment: ATTACHMENT,
			seq: *next_seq,
		};
		let mut writer = BatchWriter::new(Vec::new(), header);
		tree.update(element, window, cx, &mut writer);
		if writer.is_empty() {
			return None;
		}
		let following = next_seq.0.checked_add(1);
		*next_seq = BatchSeq(following.expect("a window sends fewer than 2^32 batches"));
		Some(writer.finish())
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
