use crate::{Edges, InteractiveElement, Pixels, Size, Window, WindowAppearance, px, size};

/// What a host tells the app of its view and the screen the view is on. The host tells it when it
/// attaches and whenever it changes, and every view is rendered again then.
#[derive(Debug, Clone, Copy, PartialEq)]
pub struct Environment {
	/// The size of the host's view.
	pub viewport_size: Size<Pixels>,
	/// The number of device pixels to a pixel, which is Android's density-independent pixel.
	pub scale_factor: f32,
	/// How many times its size the host draws text, as the user set in the system's settings.
	pub font_scale: f32,
	/// How far the system bars and the display cutout cover the host's view at each edge.
	pub safe_area: Edges<Pixels>,
	/// How far up from the bottom of the host's view the keyboard covers it.
	pub keyboard_inset: Pixels,
	/// Dark while the system is in dark mode, and light otherwise.
	pub appearance: WindowAppearance,
}

impl Default for Environment {
	/// The environment of a view that no host has told of: empty, at one device pixel to the pixel,
	/// with text at its size, nothing over it, and light.
	fn default() -> Self {
		Self {
			viewport_size: size(px(0.), px(0.)),
			scale_factor: 1.,
			font_scale: 1.,
			safe_area: Edges::default(),
			keyboard_inset: px(0.),
			appearance: WindowAppearance::Light,
		}
	}
}

/// What this engine adds to [`Window`]: what covers the host's view, and how large the system
/// draws text.
///
/// The host measures each against its own view. The view of the host's `GpuiActivity` is kept
/// clear of the system bars, the display cutout and the keyboard, so there they are 0. An app that
/// puts the view in its own activity and draws it under the system bars gets how far they reach
/// over it.
pub trait WindowExt {
	/// How far the system bars and the display cutout cover the host's view at each edge. A
	/// container that has [`safe_area_padding`](SafeAreaElement::safe_area_padding) is padded
	/// by them without waiting for a render.
	///
	/// Every view is rendered again when they change.
	fn safe_area_insets(&self) -> Edges<Pixels>;

	/// How far up from the bottom of the host's view the keyboard covers it, which is 0 while the
	/// keyboard is hidden.
	///
	/// Every view is rendered again when it changes.
	fn keyboard_inset(&self) -> Pixels;

	/// How many times its size the host draws text, as the user set in the system's settings.
	/// Text sizes follow it, and sizes in pixels and rems do not.
	///
	/// Every view is rendered again when it changes.
	fn font_scale(&self) -> f32;
}

impl WindowExt for Window {
	fn safe_area_insets(&self) -> Edges<Pixels> {
		self.environment().safe_area
	}

	fn keyboard_inset(&self) -> Pixels {
		self.environment().keyboard_inset
	}

	fn font_scale(&self) -> f32 {
		self.environment().font_scale
	}
}

/// What this engine adds to [`InteractiveElement`]: padding by the safe area.
pub trait SafeAreaElement: InteractiveElement {
	/// Pad the element by the safe area: at each edge, how far the system bars and the display
	/// cutout cover the host's view is added to the element's own padding.
	///
	/// The host pads it as soon as they move, without waiting for a render. It adds what covers
	/// the edges of its view, so the element is one that reaches those edges, such as the root.
	/// An edge padded by a fraction of the parent's width cannot be added to, and is padded by the
	/// safe area alone where that covers it.
	///
	/// See [`WindowExt::safe_area_insets`] for how far they reach.
	#[must_use]
	fn safe_area_padding(mut self) -> Self {
		self.interactivity().safe_area_padding = true;
		self
	}
}

impl<E: InteractiveElement> SafeAreaElement for E {}
