use collections::HashMap;

use crate::elements::{AnimationState, RenderAnimation};
use crate::{AnyElement, ElementId, Window};

/// The state of each animation that a view's last render rendered, by the ids of the elements
/// that it is in within the view, and its own.
#[derive(Debug, Default)]
pub(super) struct ViewAnimations(HashMap<Vec<ElementId>, AnimationState>);

/// The animations of a view that is being rendered: those of its last render, which each takes
/// its state from, and those it renders now.
#[derive(Debug)]
pub(super) struct RenderingAnimations {
	before: ViewAnimations,
	now: ViewAnimations,
	/// How many nodes the view is placed in, which are not the view's own.
	pub(super) depth: usize,
}

impl RenderingAnimations {
	pub(super) fn new(before: ViewAnimations, depth: usize) -> Self {
		Self {
			before,
			now: ViewAnimations::default(),
			depth,
		}
	}

	/// The state of the animations that the render rendered. Those of the last render that it did
	/// not render are dropped.
	pub(super) fn finish(self) -> ViewAnimations {
		self.now
	}

	/// Renders `animation`, which is in the elements with ids `ids` within the view, for the last
	/// frame the host drew, and asks for the next frame for the view unless the animation ended.
	/// Animations with the same ids share their state, as the first of them leaves it.
	pub(super) fn render<'id>(
		&mut self, animation: RenderAnimation, ids: impl Iterator<Item = &'id ElementId>,
		window: &mut Window,
	) -> AnyElement {
		let mut key: Vec<ElementId> = ids.cloned().collect();
		key.push(animation.id.clone());
		let state = self.now.0.get(&key).copied();
		let mut state = state
			.or_else(|| self.before.0.remove(&key))
			.unwrap_or_default();
		let (element, done) = animation.render(&mut state, window.drawn_frame());
		if !done {
			window.request_animation_frame();
		}
		self.now.0.insert(key, state);
		element
	}
}
