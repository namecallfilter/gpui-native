use crate::element::seal::Sealed;
use crate::element::{ElementKind, NodeElement};
use crate::{
	AnyElement, Element, InteractiveElement, Interactivity, IntoElement, SharedString,
	StyleRefinement, Styled,
};

/// An element that shows a view which the app's own Android code makes, such as a video player.
///
/// The view comes from the factory that the app registered under the element's name with
/// `GpuiView.registerNativeView` before the host showed the element. The host calls the factory
/// with the Activity's `Context` when it makes the element's view, which is again for each new
/// Activity and for a list row that comes back after the list let go of it, and the view belongs
/// to the host from then on. What the app wants to keep across views, such as the player, it keeps
/// outside of them.
#[derive(Debug)]
pub struct NativeView {
	interactivity: Interactivity,
	name: SharedString,
}

/// Creates an element that shows the view of the factory registered as `name`. An empty name
/// shows no view.
///
/// The element is as large as its style makes it. Along a length that its style and its parent
/// leave open, it is as long as the view measures with `View.measure`.
///
/// The host fails with an error that names `name` if no factory is registered as it.
///
/// # Examples
///
/// ```
/// use gpui::native::native_view;
/// use gpui::{Styled, px};
///
/// let mut player = native_view("player").w(px(320.));
/// player.style().aspect_ratio = Some(16. / 9.);
/// ```
#[must_use]
pub fn native_view(name: impl Into<SharedString>) -> NativeView {
	NativeView {
		interactivity: Interactivity::default(),
		name: name.into(),
	}
}

impl Styled for NativeView {
	fn style(&mut self) -> &mut StyleRefinement {
		&mut self.interactivity.base_style
	}
}

impl InteractiveElement for NativeView {
	fn interactivity(&mut self) -> &mut Interactivity {
		&mut self.interactivity
	}
}

impl Sealed for NativeView {}

impl Element for NativeView {
	fn into_any(self) -> AnyElement {
		AnyElement(ElementKind::Node(NodeElement::NativeView {
			interactivity: self.interactivity,
			name: self.name,
		}))
	}
}

impl IntoElement for NativeView {
	type Element = Self;

	fn into_element(self) -> Self::Element {
		self
	}
}
