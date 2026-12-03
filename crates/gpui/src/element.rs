// Adapted from gpui 0.2.2, `src/element.rs`.

//! Elements describe what a view shows. They are built by [`Render::render`] on every render and
//! are only descriptions: the engine compares them with the tree of native views it keeps and
//! sends the host the difference.

use std::iter;

use crate::util::FluentBuilder;
use crate::{Context, SharedString, StyleRefinement, Window};

pub(crate) mod seal {
	/// Restricts implementations of [`Element`](super::Element) to this crate.
	pub trait Sealed {}
}

/// Implemented by the types that describe one node of a window's contents.
///
/// GPUI's elements lay themselves out and paint. Here the host does both with native views, so
/// this trait has no layout or paint methods and cannot be implemented outside this crate.
pub trait Element: 'static + IntoElement + seal::Sealed {
	/// Convert this element into a dynamically-typed [`AnyElement`].
	fn into_any(self) -> AnyElement;
}

/// Implemented by any type that can be converted into an element.
pub trait IntoElement: Sized {
	/// The specific type of element into which the implementing type is converted.
	/// Useful for converting other types into elements automatically, like Strings.
	type Element: Element;

	/// Convert self into a type that implements [`Element`].
	fn into_element(self) -> Self::Element;

	/// Convert self into a dynamically-typed [`AnyElement`].
	fn into_any_element(self) -> AnyElement {
		self.into_element().into_any()
	}
}

impl<T: IntoElement> FluentBuilder for T {}

/// An object that can be drawn to the screen. This is the trait that distinguishes "views" from
/// other entities. Views are `Entity`'s which `impl Render` and drawn to the screen.
pub trait Render: 'static + Sized {
	/// Render this view into an element tree.
	fn render(&mut self, window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement;
}

/// This is a helper trait to provide a uniform interface for constructing elements that
/// can accept any number of any kind of child elements.
pub trait ParentElement {
	/// Extend this element's children with the given child elements.
	fn extend(&mut self, elements: impl IntoIterator<Item = AnyElement>);

	/// Add a single child element to this element.
	#[must_use]
	fn child(mut self, child: impl IntoElement) -> Self
	where
		Self: Sized,
	{
		self.extend(iter::once(child.into_element().into_any()));
		self
	}

	/// Add multiple child elements to this element.
	#[must_use]
	fn children(mut self, children: impl IntoIterator<Item = impl IntoElement>) -> Self
	where
		Self: Sized,
	{
		self.extend(children.into_iter().map(IntoElement::into_any_element));
		self
	}
}

/// A dynamically typed element that can be used to store any element type.
#[derive(Debug)]
pub struct AnyElement(pub(crate) ElementKind);

#[derive(Debug)]
pub(crate) enum ElementKind {
	Div {
		style: Box<StyleRefinement>,
		children: Vec<AnyElement>,
	},
	Text(SharedString),
}

impl seal::Sealed for AnyElement {}

impl Element for AnyElement {
	fn into_any(self) -> AnyElement {
		self
	}
}

impl IntoElement for AnyElement {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}

	fn into_any_element(self) -> AnyElement {
		self
	}
}
