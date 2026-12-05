use std::cmp::Reverse;

use gpui_native_wire::NodeId;

use super::Nodes;
use crate::event_targets::EventTargets;
use crate::{FocusHandle, WeakFocusHandle, Window};

/// What the tree keeps of an overlay.
#[derive(Debug)]
pub(super) struct Overlay {
	/// Where the overlay comes in the order the window's overlays were mounted in.
	order: u32,
	/// Present while the overlay is modal.
	modal: Option<Modal>,
}

/// The focus that a modal overlay takes while it is shown.
#[derive(Debug)]
pub(super) struct Modal {
	/// The handle the overlay's node tracks.
	handle: FocusHandle,
	/// Whether the overlay is shown: neither it nor a node it is in is hidden.
	shown: bool,
	/// The handle that had focus when the overlay was shown, which focus returns to.
	return_to: Option<WeakFocusHandle>,
}

/// How an update moves focus as it shows and hides modal overlays, which it does once it has
/// placed every element: an overlay takes focus as the window has it then.
#[derive(Debug, Default)]
pub(super) struct FocusMoves {
	/// The overlays that were shown modal and are gone, are no longer modal or are hidden, with
	/// their order and the handle focus returns to.
	giving_back: Vec<(u32, NodeId, Option<WeakFocusHandle>)>,
}

impl Overlay {
	pub(super) fn order(&self) -> u32 {
		self.order
	}

	/// The handle that the overlay's node tracks while it is modal.
	pub(super) fn modal_handle(&self) -> Option<&FocusHandle> {
		self.modal.as_ref().map(|modal| &modal.handle)
	}

	/// Moves `overlay`'s state to what an update gave it: the `order`th mounted if it is new, and
	/// modal with `handle` if it has one. Records in `moves` the focus that it gives back.
	pub(super) fn update(
		overlay: &mut Option<Self>, id: NodeId, order: u32, handle: Option<FocusHandle>,
		moves: &mut FocusMoves,
	) {
		let overlay = overlay.get_or_insert(Self { order, modal: None });
		match (overlay.modal.take(), handle) {
			(Some(mut modal), Some(handle)) => {
				modal.handle = handle;
				overlay.modal = Some(modal);
			}
			(Some(modal), None) => moves.gone(overlay.order, id, modal),
			(None, Some(handle)) => {
				overlay.modal = Some(Modal {
					handle,
					shown: false,
					return_to: None,
				});
			}
			(None, None) => {}
		}
	}

	/// Records in `moves` that the overlay `id` is deleted.
	pub(super) fn deleted(self, id: NodeId, moves: &mut FocusMoves) {
		if let Some(modal) = self.modal {
			moves.gone(self.order, id, modal);
		}
	}
}

impl FocusMoves {
	fn gone(&mut self, order: u32, id: NodeId, modal: Modal) {
		if modal.shown {
			self.giving_back.push((order, id, modal.return_to));
		}
	}

	/// Moves focus as the update recorded here does, once it is done, and as it showed and hid
	/// the modal overlays in the tree under `root`: `before` is the event targets of the tree as
	/// it was and `after` those of the tree as it is.
	///
	/// Focus goes back from the overlays that go or are hidden, from the one mounted last to the
	/// one mounted first, and then each modal overlay that is shown and was not takes it, from
	/// the one mounted first to the one mounted last.
	pub(super) fn apply(
		mut self, nodes: &mut Nodes, root: NodeId, before: &EventTargets, after: &EventTargets,
		window: &mut Window,
	) {
		let mut taking = Vec::new();
		for (id, shown) in modal_overlays(nodes, root) {
			let overlay = nodes.get_mut(id).overlay.as_mut();
			let overlay = overlay.expect("the node of an overlay keeps its state");
			let modal = overlay.modal.as_mut();
			let modal = modal.expect("the overlays found are modal");
			if shown == modal.shown {
				continue;
			}
			modal.shown = shown;
			if shown {
				taking.push((overlay.order, id));
			} else {
				let return_to = modal.return_to.take();
				self.giving_back.push((overlay.order, id, return_to));
			}
		}

		self.giving_back
			.sort_unstable_by_key(|&(order, ..)| Reverse(order));
		for (_, id, return_to) in self.giving_back {
			if has_focus_inside(id, before, window) {
				match return_to.as_ref().and_then(WeakFocusHandle::upgrade) {
					Some(handle) => window.focus(&handle),
					None => window.blur(),
				}
			}
		}

		taking.sort_unstable_by_key(|&(order, _)| order);
		for (_, id) in taking {
			let overlay = nodes.get_mut(id).overlay.as_mut();
			let modal = overlay.and_then(|overlay| overlay.modal.as_mut());
			let modal = modal.expect("an overlay that takes focus is modal until the update ends");
			let focus = window.focus_state();
			// The app can focus an element inside the overlay in the turn that shows it, and
			// the host has the element it had focused until it is told.
			if has_focus_inside(id, after, window) {
				modal.return_to = focus.shown().cloned();
			} else {
				modal.return_to = focus.target().cloned();
				window.focus(&modal.handle);
			}
		}
	}
}

/// Each modal overlay in the tree under `root`, with whether it is shown. The tree is walked only
/// while it has a modal overlay.
fn modal_overlays(nodes: &Nodes, root: NodeId) -> Vec<(NodeId, bool)> {
	let mut found = Vec::new();
	let is_modal = |&id: &NodeId| {
		nodes
			.get(id)
			.overlay
			.as_ref()
			.is_some_and(|overlay| overlay.modal.is_some())
	};
	if nodes.overlays.iter().any(is_modal) {
		walk(nodes, root, false, &mut found);
	}
	found
}

/// Adds to `found` each modal overlay in the subtree of `id`, which is in a hidden node if
/// `hidden`, with whether it is shown.
fn walk(nodes: &Nodes, id: NodeId, hidden: bool, found: &mut Vec<(NodeId, bool)>) {
	let node = nodes.get(id);
	let hidden = hidden || node.props.hides();
	if node
		.overlay
		.as_ref()
		.is_some_and(|overlay| overlay.modal.is_some())
	{
		found.push((id, !hidden));
	}
	for inside in node.inside() {
		walk(nodes, inside, hidden, found);
	}
}

/// Whether the handle that has focus is tracked by the overlay `id` or by a node inside it, as
/// `targets` have them.
fn has_focus_inside(id: NodeId, targets: &EventTargets, window: &Window) -> bool {
	let focused = window.focus_state().target();
	let node = focused.and_then(|handle| targets.node_tracking(handle));
	node.is_some_and(|node| targets.within(node, id))
}

/// The order of an overlay that is mounted now, where `mounted` overlays were before it.
pub(super) fn next_order(mounted: &mut u32) -> u32 {
	*mounted = mounted
		.checked_add(1)
		.expect("an app mounts fewer than 2^32 overlays");
	*mounted
}
