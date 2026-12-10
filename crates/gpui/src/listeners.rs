use std::fmt::{self, Debug, Formatter};

use gpui_native_wire::PointerEvents;

use crate::native::{BackEvent, DismissAction, DoubleTapEvent, LongPressEvent, RangeAction};
use crate::{
	App, Bounds, ClickEvent, MouseDownEvent, MouseMoveEvent, MouseUpEvent, Pixels, Window,
};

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
	pub(crate) long_press: Vec<ElementListener<LongPressEvent>>,
	pub(crate) double_tap: Vec<ElementListener<DoubleTapEvent>>,
	pub(crate) mouse_down: Vec<ElementListener<MouseDownEvent>>,
	pub(crate) mouse_move: Vec<ElementListener<MouseMoveEvent>>,
	pub(crate) mouse_up: Vec<ElementListener<MouseUpEvent>>,
	/// Those for a mouse that comes up when it is not over the element.
	pub(crate) mouse_up_out: Vec<ElementListener<MouseUpEvent>>,
	pub(crate) range_action: Vec<ElementListener<RangeAction>>,
	pub(crate) dismiss_action: Vec<ElementListener<DismissAction>>,
	pub(crate) layout: Vec<ElementListener<Bounds<Pixels>>>,
	pub(crate) back: Vec<ElementListener<BackEvent>>,
	/// Those of an overlay for a touch outside it.
	pub(crate) click_outside: Vec<ElementListener<ClickEvent>>,
}

impl Listeners {
	/// Whether the element has no listener of any event.
	pub(crate) fn is_empty(&self) -> bool {
		let Self {
			click,
			long_press,
			double_tap,
			mouse_down,
			mouse_move,
			mouse_up,
			mouse_up_out,
			range_action,
			dismiss_action,
			layout,
			back,
			click_outside,
		} = self;
		click.is_empty()
			&& long_press.is_empty()
			&& double_tap.is_empty()
			&& mouse_down.is_empty()
			&& mouse_move.is_empty()
			&& mouse_up.is_empty()
			&& mouse_up_out.is_empty()
			&& range_action.is_empty()
			&& dismiss_action.is_empty()
			&& layout.is_empty()
			&& back.is_empty()
			&& click_outside.is_empty()
	}

	/// Whether the element is a click target for these listeners. Android makes a long press and a
	/// double tap only on a view that it presses, as it does a click.
	pub(crate) fn make_click_target(&self) -> bool {
		!(self.click.is_empty() && self.long_press.is_empty() && self.double_tap.is_empty())
	}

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
