use crate::element::ElementKind;
use crate::element::seal::Sealed;
use crate::{AnyElement, Element, IntoElement, ParentElement, StyleRefinement, Styled};

/// Construct a new [`Div`] element.
#[must_use]
pub fn div() -> Div {
	Div {
		style: Box::default(),
		children: Vec::new(),
	}
}

/// A [`Div`] element, the all-in-one element for building complex UIs in GPUI.
///
/// It becomes a container view on the host.
#[derive(Debug)]
pub struct Div {
	style: Box<StyleRefinement>,
	children: Vec<AnyElement>,
}

impl Styled for Div {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.style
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
		AnyElement(ElementKind::Div {
			style: self.style,
			children: self.children,
		})
	}
}

impl IntoElement for Div {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}
