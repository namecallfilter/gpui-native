use std::fmt::{self, Debug, Formatter};

use gpui_native_wire::PointerEvents;

use crate::native::RangeAction;
use crate::{App, ClickEvent, MouseDownEvent, MouseMoveEvent, MouseUpEvent, Window};

/// A callback that an element was given for its events of type `E`.
pub(crate) struct ElementListener<E>(Box<ListenerFn<E>>);

type ListenerFn<E> = dyn Fn(&E, &mut Window, &mut App);

impl<E> ElementListener<E> {
	pub(crate) fn new(listener: impl Fn(&E, &mut Window, &mut App) + 'static) -> Self {
		Self(Box::new(listener))
	}

	pub(crate) fn call(&self, event: &E, window: &mut Window, cx: &mut App) {
		(self.0)(event, window, cx);
	}
}

impl<E> Debug for ElementListener<E> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("ElementListener").finish_non_exhaustive()
	}
}

/// The listeners of one element.
#[derive(Debug, Default)]
pub(crate) struct Listeners {
	pub(crate) click: Vec<ElementListener<ClickEvent>>,
	pub(crate) mouse_down: Vec<ElementListener<MouseDownEvent>>,
	pub(crate) mouse_move: Vec<ElementListener<MouseMoveEvent>>,
	pub(crate) mouse_up: Vec<ElementListener<MouseUpEvent>>,
	/// Those for a mouse that comes up when it is not over the element.
	pub(crate) mouse_up_out: Vec<ElementListener<MouseUpEvent>>,
	pub(crate) range_action: Vec<ElementListener<RangeAction>>,
}

impl Listeners {
	/// The events of a pointer over the element's view that these listeners are for.
	pub(crate) fn pointer_events(&self) -> PointerEvents {
		if !self.mouse_move.is_empty() {
			PointerEvents::All
		} else if self.mouse_down.is_empty()
			&& self.mouse_up.is_empty()
			&& self.mouse_up_out.is_empty()
		{
			PointerEvents::None
		} else {
			PointerEvents::Edges
		}
	}
}
