use std::time::Duration;

use crate::element::seal::Sealed;
use crate::native::SystemPalette;
use crate::{Edges, Pixels, Window};

/// What this engine adds to [`Window`]: the Activity that shows it, what covers the host's view,
/// how large the system draws text, how long animations take, how long UI that hides itself stays
/// and the system's color palette.
///
/// The host measures what covers its view against the view itself. The host's `GpuiActivity`
/// draws its view edge to edge, under the system bars, the display cutout and the keyboard.
pub trait WindowExt: Sealed {
	/// Finishes the Activity that shows the window at the end of the turn, as Android's back
	/// does when the app takes none. If that Activity is gone before its host is sent the batch
	/// that finishes it, no Activity is finished.
	///
	/// The app goes on, and a new Activity, such as one the launcher starts, shows the window as
	/// it is then.
	fn finish_activity(&mut self);

	/// Whether an Activity shows the window and is resumed, from Android's `onResume` to its
	/// `onPause`, as the host last said. A window that no Activity shows is not.
	///
	/// A view that asks this while it renders is not rendered again when it changes: one that
	/// shows it observes it with
	/// [`ContextExt::observe_activity_resumption`](super::ContextExt::observe_activity_resumption).
	#[must_use]
	fn is_activity_resumed(&self) -> bool;

	/// How far the system bars and the display cutout cover the host's view at each edge. A
	/// container that has [`safe_area_padding`](super::SafeAreaElement::safe_area_padding) is
	/// padded by them without waiting for a render.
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

	/// How many times as long as its own an animation takes, as Android's animator duration scale
	/// has it, or 0 while animations are off.
	/// [`with_animation`](crate::AnimationExt::with_animation) follows it, and so does all that the
	/// host animates. An app that times its own frames with
	/// [`request_animation_frame`](Window::request_animation_frame) reads it itself.
	///
	/// Every view is rendered again when it changes.
	fn animator_duration_scale(&self) -> f32;

	/// How long UI that hides itself after `timeout` and shows what `content` says stays instead,
	/// as Android's `AccessibilityManager.getRecommendedTimeoutMillis` has it: the longest of
	/// `timeout` and the timeouts that the user asked in Android's accessibility settings, or an
	/// accessibility service asked for them, for UI that shows that.
	///
	/// The host reads those timeouts as an Activity shows the window, and again each time the
	/// window gains focus, as when the user comes back from the system's settings. Every view is
	/// rendered again when they change.
	#[must_use]
	fn recommended_timeout(&self, timeout: Duration, content: TimedContent) -> Duration;

	/// The system's color palette, which Android has from Android 12 on. The host reads it again
	/// as an Activity shows the window and on each change of the configuration, as when the
	/// wallpaper or the user's colors change.
	///
	/// Every view is rendered again when it changes.
	#[must_use]
	fn system_palette(&self) -> Option<&SystemPalette>;
}

/// What UI that hides itself after a while shows, which decides the timeouts that the user asked
/// for that it stays for. See [`WindowExt::recommended_timeout`].
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum TimedContent {
	/// Text or icons alone, which the user reads, as Android's `FLAG_CONTENT_TEXT` and
	/// `FLAG_CONTENT_ICONS` say. It stays for the timeout of UI without controls.
	Text,
	/// Controls beside text or icons, which the user acts on, as `FLAG_CONTENT_CONTROLS` adds. It
	/// stays for the longer of the timeouts of UI with and without controls.
	TextAndControls,
}

impl Sealed for Window {}

impl WindowExt for Window {
	fn finish_activity(&mut self) {
		self.finishing_activity = true;
	}

	fn is_activity_resumed(&self) -> bool {
		self.activity_resumed
	}

	fn safe_area_insets(&self) -> Edges<Pixels> {
		self.environment().safe_area
	}

	fn keyboard_inset(&self) -> Pixels {
		self.environment().keyboard_inset
	}

	fn font_scale(&self) -> f32 {
		self.environment().font_scale
	}

	fn animator_duration_scale(&self) -> f32 {
		self.environment().animator_duration_scale
	}

	fn recommended_timeout(&self, timeout: Duration, content: TimedContent) -> Duration {
		let environment = self.environment();
		let timeout = timeout.max(environment.non_interactive_ui_timeout);
		match content {
			TimedContent::Text => timeout,
			TimedContent::TextAndControls => timeout.max(environment.interactive_ui_timeout),
		}
	}

	fn system_palette(&self) -> Option<&SystemPalette> {
		self.environment().system_palette.as_deref()
	}
}
