use crate::element::seal::Sealed;
use crate::element::{ElementKind, NodeElement};
use crate::{AnyElement, Element, IntoElement, SharedString};

impl Sealed for &'static str {}

impl Element for &'static str {
	fn into_any(self) -> AnyElement {
		SharedString::new_static(self).into_any()
	}
}

impl IntoElement for &'static str {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}

impl IntoElement for String {
	type Element = SharedString;

	fn into_element(self) -> Self::Element {
		self.into()
	}
}

impl Sealed for SharedString {}

impl Element for SharedString {
	fn into_any(self) -> AnyElement {
		AnyElement(ElementKind::Node(NodeElement::Text(self)))
	}
}

impl IntoElement for SharedString {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}
