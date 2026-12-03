// `Interactivity`, `InteractiveElement` and `Stateful` are adapted from gpui 0.2.2,
// `src/elements/div.rs`. The rest is written for this engine.

use crate::element::seal::Sealed;
use crate::element::{ElementKind, NodeElement};
use crate::{AnyElement, Element, ElementId, IntoElement, ParentElement, StyleRefinement, Styled};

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

/// The interactivity state of an element: what identifies it between renders.
#[derive(Debug, Default)]
pub struct Interactivity {
	element_id: Option<ElementId>,
}

/// A trait for elements that want to use the standard GPUI event handlers that don't
/// require any state.
pub trait InteractiveElement: Sized {
	/// Retrieve the interactivity state associated with this element.
	fn interactivity(&mut self) -> &mut Interactivity;

	/// Assign this element an ID, so that stateful interactivity can track it.
	///
	/// The id also keeps the element's view when the element moves among its siblings.
	fn id(mut self, id: impl Into<ElementId>) -> Stateful<Self> {
		self.interactivity().element_id = Some(id.into());
		Stateful { element: self }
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
			id: self.interactivity.element_id,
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

/// A wrapper around an element that can store state, produced after assigning an `ElementId`.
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
