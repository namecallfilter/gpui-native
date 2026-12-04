// `Interactivity`, `InteractiveElement`, `StatefulInteractiveElement` and `Stateful` are adapted from
// gpui 0.2.2, `src/elements/div.rs`. The rest is written for this engine.

use crate::element::seal::Sealed;
use crate::element::{ElementKind, NodeElement};
use crate::listeners::{ElementListener, Listeners};
use crate::{
	AnyElement, App, ClickEvent, Element, ElementId, IntoElement, MouseButton, MouseDownEvent,
	MouseMoveEvent, MouseUpEvent, ParentElement, StyleRefinement, Styled, Window,
};

/// Construct a new [`Div`] element.
#[must_use]
pub fn div() -> Div {
	Div {
		interactivity: Interactivity::default(),
		style: Box::default(),
		children: Vec::new(),
	}
}

/// A [`Div`] element, the all-in-one element for building complex UIs in GPUI.
///
/// It becomes a container view on the host.
#[derive(Debug)]
pub struct Div {
	interactivity: Interactivity,
	style: Box<StyleRefinement>,
	children: Vec<AnyElement>,
}

/// The interactivity state of an element: what identifies it between renders, its event
/// listeners, and the style it has while it is pressed.
#[derive(Debug, Default)]
pub struct Interactivity {
	pub(crate) element_id: Option<ElementId>,
	pub(crate) active_style: Option<Box<StyleRefinement>>,
	pub(crate) listeners: Listeners,
}

/// A trait for elements that want to use the standard GPUI event handlers that don't
/// require any state.
///
/// The mouse is the first finger of a touch. It presses [`MouseButton::Left`] when it goes down,
/// moves only while it is down, and releases the button when it lifts. A listener for another
/// button never runs.
///
/// A mouse event over an element runs the listeners of the innermost element under the finger
/// that has any for the mouse, then those of each element around it. Those of one element run
/// from the last added to the first. A listener that calls [`App::stop_propagation`] is the last
/// to run.
pub trait InteractiveElement: Sized {
	/// Retrieve the interactivity state associated with this element.
	fn interactivity(&mut self) -> &mut Interactivity;

	/// Assign this element an ID, which keeps its view when it moves among its siblings.
	fn id(mut self, id: impl Into<ElementId>) -> Stateful<Self> {
		self.interactivity().element_id = Some(id.into());
		Stateful { element: self }
	}

	/// Bind the given callback to the mouse down event for the given mouse button.
	///
	/// See [`Context::listener`](crate::Context::listener) to get access to the view state from
	/// this callback.
	#[must_use]
	fn on_mouse_down(
		mut self, button: MouseButton,
		listener: impl Fn(&MouseDownEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		let listener = ElementListener::new(move |event: &MouseDownEvent, window, cx| {
			if event.button == button {
				listener(event, window, cx);
			}
		});
		self.interactivity().listeners.mouse_down.push(listener);
		self
	}

	/// Bind the given callback to the mouse up event for the given button, when the mouse is
	/// over this element.
	///
	/// A finger whose touch Android gives to something else, such as a list that starts to
	/// scroll, never comes up over an element: see [`on_mouse_up_out`](Self::on_mouse_up_out).
	///
	/// See [`Context::listener`](crate::Context::listener) to get access to a view's state from
	/// this callback.
	#[must_use]
	fn on_mouse_up(
		mut self, button: MouseButton,
		listener: impl Fn(&MouseUpEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		let listener = ElementListener::new(move |event: &MouseUpEvent, window, cx| {
			if event.button == button {
				listener(event, window, cx);
			}
		});
		self.interactivity().listeners.mouse_up.push(listener);
		self
	}

	/// Bind the given callback to the mouse up event, for the given button, when the mouse is
	/// outside of the bounds of this element.
	///
	/// This is also how an element learns that a touch was cancelled: when Android gives the
	/// touch to something else, the finger comes up outside of every element, where it last
	/// was.
	///
	/// The callbacks for a mouse up outside run before those for a mouse up over an element, in
	/// the order their elements are painted: those of an element before those of the elements in
	/// it and after it.
	///
	/// See [`Context::listener`](crate::Context::listener) to get access to a view's state from
	/// this callback.
	#[must_use]
	fn on_mouse_up_out(
		mut self, button: MouseButton,
		listener: impl Fn(&MouseUpEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		let listener = ElementListener::new(move |event: &MouseUpEvent, window, cx| {
			if event.button == button {
				listener(event, window, cx);
			}
		});
		self.interactivity().listeners.mouse_up_out.push(listener);
		self
	}

	/// Bind the given callback to the mouse move event, while the mouse is over this element.
	///
	/// A move that the app is too busy to be told of in time is skipped for the latest one.
	///
	/// See [`Context::listener`](crate::Context::listener) to get access to a view's state from
	/// this callback.
	#[must_use]
	fn on_mouse_move(
		mut self, listener: impl Fn(&MouseMoveEvent, &mut Window, &mut App) + 'static,
	) -> Self {
		let listener = ElementListener::new(listener);
		self.interactivity().listeners.mouse_move.push(listener);
		self
	}
}

/// A trait for elements that want to use the standard GPUI interactivity features
/// that require state.
pub trait StatefulInteractiveElement: InteractiveElement {
	/// Set the given styles to be applied when this element is active.
	///
	/// The element is active while Android has its view pressed: from when a finger goes down
	/// on it, a little later inside something that scrolls, until the finger lifts or leaves. A
	/// finger on an element inside this one that is itself clickable or has an active style
	/// presses that element and not this one.
	///
	/// Of the given styles only the background is shown.
	#[must_use]
	fn active(mut self, f: impl FnOnce(StyleRefinement) -> StyleRefinement) -> Self {
		self.interactivity().active_style = Some(Box::new(f(StyleRefinement::default())));
		self
	}

	/// Bind the given callback to click events of this element.
	///
	/// A click on an element inside this one runs that element's listeners first and then
	/// these, unless one of them calls [`App::stop_propagation`].
	///
	/// See [`Context::listener`](crate::Context::listener) to get access to a view's state from
	/// this callback.
	#[must_use]
	fn on_click(mut self, listener: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static) -> Self {
		self.interactivity()
			.listeners
			.click
			.push(ElementListener::new(listener));
		self
	}
}

impl Styled for Div {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
	}
}

impl InteractiveElement for Div {
	fn interactivity(&mut self) -> &mut Interactivity {
		&mut self.interactivity
	}
}

impl ParentElement for Div {
	fn extend(&mut self, elements: impl IntoIterator<Item = AnyElement>) {
		self.children.extend(elements);
	}
}

impl Sealed for Div {}

impl Element for Div {
	fn into_any(self) -> AnyElement {
		AnyElement(ElementKind::Node(NodeElement::Div {
			interactivity: self.interactivity,
			style: self.style,
			children: self.children,
		}))
	}
}

impl IntoElement for Div {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}

/// A wrapper around an element, produced after assigning an `ElementId`.
#[derive(Debug)]
pub struct Stateful<E> {
	element: E,
}

impl<E: Styled> Styled for Stateful<E> {
	fn style(&mut self) -> &mut StyleRefinement {
		self.element.style()
	}
}

impl<E: InteractiveElement> InteractiveElement for Stateful<E> {
	fn interactivity(&mut self) -> &mut Interactivity {
		self.element.interactivity()
	}
}

impl<E> StatefulInteractiveElement for Stateful<E>
where
	E: Element,
	Self: InteractiveElement,
{
}

impl<E: ParentElement> ParentElement for Stateful<E> {
	fn extend(&mut self, elements: impl IntoIterator<Item = AnyElement>) {
		self.element.extend(elements);
	}
}

impl<E> Sealed for Stateful<E> {}

impl<E: Element> Element for Stateful<E> {
	fn into_any(self) -> AnyElement {
		self.element.into_any()
	}
}

impl<E: Element> IntoElement for Stateful<E> {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}
