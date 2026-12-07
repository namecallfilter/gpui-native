use std::time::Duration;

use gpui_native_wire::Sides;

use crate::native::SystemPalette;
use crate::{Edges, InteractiveElement, Pixels, Size, WindowAppearance, px, size};

/// What a host tells the app of its view and the screen the view is on. The host tells it when it
/// attaches and whenever it changes, and every view is rendered again then.
#[derive(Debug, Clone, PartialEq)]
pub struct Environment {
	/// The size of the host's view.
	pub viewport_size: Size<Pixels>,
	/// The number of device pixels to a pixel, which is Android's density-independent pixel.
	pub scale_factor: f32,
	/// How many times its size the host draws text, as the user set in the system's settings.
	pub font_scale: f32,
	/// How many times as long as its own an animation takes, from 0 to 20, as Android's animator
	/// duration scale has it: the scale that developer options set, and 0 while the user has
	/// removed animations or battery saver is on.
	pub animator_duration_scale: f32,
	/// How long UI with controls that hides itself after a while stays at least: the timeout that
	/// the user set in Android's accessibility settings or, where they set none, the longest that an
	/// accessibility service asked for, and zero where none did.
	/// [`recommended_timeout`](super::WindowExt::recommended_timeout) follows it.
	pub interactive_ui_timeout: Duration,
	/// How long UI with text or icons that hides itself after a while stays at least, which the
	/// user or a service asks for as for UI with controls.
	pub non_interactive_ui_timeout: Duration,
	/// Whether a touch exploration service, such as a screen reader, is on, as Android's
	/// `AccessibilityManager.isTouchExplorationEnabled` says.
	/// [`is_touch_exploration_enabled`](super::WindowExt::is_touch_exploration_enabled) gives it.
	pub touch_exploration_enabled: bool,
	/// How far the system bars and the display cutout cover the host's view at each edge.
	pub safe_area: Edges<Pixels>,
	/// How far up from the bottom of the host's view the keyboard covers it.
	pub keyboard_inset: Pixels,
	/// The width that Android first measures a dialog window that wraps its content at, the
	/// platform's `config_prefDialogWidth` for the screen: 320 dp on a phone, and on a device that
	/// has no resource by that name, which is not a public one.
	pub preferred_dialog_width: Pixels,
	/// Dark while the system is in dark mode, and light otherwise.
	pub appearance: WindowAppearance,
	/// The system's color palette, which Android has from Android 12 on.
	pub system_palette: Option<Box<SystemPalette>>,
}

impl Default for Environment {
	/// The environment of a view that no host has told of: empty, at one device pixel to the pixel,
	/// with text at its size, animations at their own durations, UI that hides itself at its own
	/// timeout, touch exploration off, nothing over it, dialogs preferred 320 dp wide, as on a
	/// phone, light, and with no system palette.
	fn default() -> Self {
		Self {
			viewport_size: size(px(0.), px(0.)),
			scale_factor: 1.,
			font_scale: 1.,
			animator_duration_scale: 1.,
			interactive_ui_timeout: Duration::ZERO,
			non_interactive_ui_timeout: Duration::ZERO,
			touch_exploration_enabled: false,
			safe_area: Edges::default(),
			keyboard_inset: px(0.),
			preferred_dialog_width: px(320.),
			appearance: WindowAppearance::Light,
			system_palette: None,
		}
	}
}

/// What this engine adds to [`InteractiveElement`]: padding by the safe area.
pub trait SafeAreaElement: InteractiveElement {
	/// Pad the element by the safe area: at each edge, how far the system bars and the display
	/// cutout cover the host's view is added to the element's own padding. This is
	/// [`safe_area_padding_at`](Self::safe_area_padding_at)`(Sides::ALL)`.
	///
	/// The host pads it as soon as they move, without waiting for a render. It adds what covers
	/// the edges of its view, so the element is one that reaches those edges, such as the root.
	/// An edge padded by a fraction of the parent's width cannot be added to, and is padded by the
	/// safe area alone where that covers it.
	///
	/// See [`WindowExt::safe_area_insets`](super::WindowExt::safe_area_insets) for how far they reach.
	#[must_use]
	fn safe_area_padding(self) -> Self {
		self.safe_area_padding_at(Sides::ALL)
	}

	/// Pad the element by the safe area at `sides` alone, as
	/// [`safe_area_padding`](Self::safe_area_padding) pads it at all four. A bar at the bottom of
	/// the window is padded at its left, its right and its bottom, and not at its top. The sides
	/// replace any that an earlier call named, so `Sides::NONE` stops the padding.
	#[must_use]
	fn safe_area_padding_at(mut self, sides: Sides) -> Self {
		self.interactivity().safe_area_padding = sides;
		self
	}
}

impl<E: InteractiveElement> SafeAreaElement for E {}
