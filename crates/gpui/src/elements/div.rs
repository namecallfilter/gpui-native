// `Interactivity`, `InteractiveElement`, `StatefulInteractiveElement` and `Stateful` are adapted from
// gpui 0.2.2, `src/elements/div.rs`. The rest is written for this engine.

use std::fmt::{self, Debug, Formatter};

use crate::element::seal::Sealed;
use crate::element::{ElementKind, NodeElement};
use crate::{
	AnyElement, App, ClickEvent, Element, ElementId, IntoElement, ParentElement, StyleRefinement,
	Styled, Window,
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

/// The interactivity state of an element: what identifies it between renders, and its event
/// listeners.
#[derive(Debug, Default)]
pub struct Interactivity {
	pub(crate) element_id: Option<ElementId>,
	pub(crate) click_listeners: Vec<ClickListener>,
}

pub(crate) struct ClickListener(Box<ClickFn>);

type ClickFn = dyn Fn(&ClickEvent, &mut Window, &mut App);

impl ClickListener {
	pub(crate) fn call(&self, event: &ClickEvent, window: &mut Window, cx: &mut App) {
		(self.0)(event, window, cx);
	}
}

impl Debug for ClickListener {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("ClickListener").finish_non_exhaustive()
	}
}

/// A trait for elements that can be given an id.
pub trait InteractiveElement: Sized {
	/// Retrieve the interactivity state associated with this element.
	fn interactivity(&mut self) -> &mut Interactivity;

	/// Assign this element an ID, which keeps its view when it moves among its siblings.
	fn id(mut self, id: impl Into<ElementId>) -> Stateful<Self> {
		self.interactivity().element_id = Some(id.into());
		Stateful { element: self }
	}
}

/// A trait for elements that want to use the standard GPUI interactivity features
/// that require state.
pub trait StatefulInteractiveElement: InteractiveElement {
	/// Bind the given callback to click events of this element.
	///
	/// A click on an element inside this one runs that element's listeners first and then
	/// these, unless one of them calls [`App::stop_propagation`].
	///
	/// See [`Context::listener`](crate::Context::listener) to get access to a view's state from
	/// this callback.
	#[must_use]
	fn on_click(mut self, listener: impl Fn(&ClickEvent, &mut Window, &mut App) + 'static) -> Self {
		let listener = ClickListener(Box::new(listener));
		self.interactivity().click_listeners.push(listener);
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
