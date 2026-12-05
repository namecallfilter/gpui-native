use std::cmp::Reverse;

use gpui_native_wire::{NodeId, NodeKind};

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

/// The focus that a modal overlay takes.
#[derive(Debug)]
pub(super) struct Modal {
	/// The handle the overlay's node tracks.
	handle: FocusHandle,
	/// The handle that had focus when the overlay took it, which focus returns to.
	return_to: Option<WeakFocusHandle>,
}

/// How the overlays that one update shows and takes away move focus, which they do once the
/// update has placed every element: an overlay that is mounted modal takes focus as the window has
/// it then.
#[derive(Debug, Default)]
pub(super) struct FocusMoves {
	/// The overlays that became modal, with their order.
	taking: Vec<(u32, NodeId)>,
	/// The overlays that were modal and are gone or are no longer modal, with their order.
	giving_back: Vec<(u32, NodeId, Modal)>,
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
	/// modal with `handle` if it has one. Records in `moves` the focus that it takes or gives
	/// back.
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
			(Some(modal), None) => moves.giving_back.push((overlay.order, id, modal)),
			(None, Some(handle)) => {
				overlay.modal = Some(Modal {
					handle,
					return_to: None,
				});
				moves.taking.push((overlay.order, id));
			}
			(None, None) => {}
		}
	}

	/// Records in `moves` that the overlay `id` is deleted.
	pub(super) fn deleted(self, id: NodeId, moves: &mut FocusMoves) {
		if let Some(modal) = self.modal {
			moves.giving_back.push((self.order, id, modal));
		}
	}
}

impl FocusMoves {
	/// Moves focus as the update recorded here does, once it is done: `before` is the event
	/// targets of the tree as it was and `after` those of the tree as it is.
	///
	/// Focus goes back from the overlays that go, from the one mounted last to the one mounted
	/// first, and then each overlay that comes takes it, from the one mounted first to the one
	/// mounted last.
	pub(super) fn apply(
		mut self, nodes: &mut Nodes, before: &EventTargets, after: &EventTargets,
		window: &mut Window,
	) {
		self.giving_back
			.sort_unstable_by_key(|&(order, ..)| Reverse(order));
		for (_, id, modal) in self.giving_back {
			if has_focus_inside(id, before, window) {
				match modal.return_to.as_ref().and_then(WeakFocusHandle::upgrade) {
					Some(handle) => window.focus(&handle),
					None => window.blur(),
				}
			}
		}

		self.taking.sort_unstable_by_key(|&(order, _)| order);
		for (_, id) in self.taking {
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

/// Whether the handle that has focus is tracked by the overlay `id` or by a node inside it, as
/// `targets` have them.
fn has_focus_inside(id: NodeId, targets: &EventTargets, window: &Window) -> bool {
	let focused = window.focus_state().target();
	let node = focused.and_then(|handle| targets.node_tracking(handle));
	node.is_some_and(|node| targets.within(node, id))
}

/// The nearest event target around a node of `kind` whose place has `around` as its nearest: none
/// around an overlay, out of which no event goes.
pub(super) fn targets_around(kind: NodeKind, around: Option<NodeId>) -> Option<NodeId> {
	if kind == NodeKind::Overlay {
		None
	} else {
		around
	}
}

/// The order of an overlay that is mounted now, where `mounted` overlays were before it.
pub(super) fn next_order(mounted: &mut u32) -> u32 {
	*mounted = mounted
		.checked_add(1)
		.expect("an app mounts fewer than 2^32 overlays");
	*mounted
}
