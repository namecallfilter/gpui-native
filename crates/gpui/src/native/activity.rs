//! The Activity that shows the window, which a desktop window has none of: whether it is resumed,
//! and finishing it.

use crate::element::seal::Sealed;
use crate::{Context, Subscription, Window};

/// What this engine adds to [`Window`]: the Activity that shows it.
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
	/// shows it observes it with [`ContextExt::observe_activity_resumption`].
	#[must_use]
	fn is_activity_resumed(&self) -> bool;
}

impl Sealed for Window {}

impl WindowExt for Window {
	fn finish_activity(&mut self) {
		self.finishing_activity = true;
	}

	fn is_activity_resumed(&self) -> bool {
		self.activity_resumed
	}
}

/// What this engine adds to [`Context`]: the Activity that shows the window.
pub trait ContextExt<T>: Sealed {
	/// Register a callback to be invoked when the Activity that shows the window is resumed or
	/// paused, which [`WindowExt::is_activity_resumed`] then says. Returns a subscription and
	/// persists until the subscription is dropped.
	///
	/// The window is paused when no Activity shows it, so an Activity that is destroyed while it
	/// is resumed pauses it as well.
	fn observe_activity_resumption(
		&self, window: &mut Window,
		callback: impl FnMut(&mut T, &mut Window, &mut Context<T>) + 'static,
	) -> Subscription;
}

impl<T> Sealed for Context<'_, T> {}

impl<T: 'static> ContextExt<T> for Context<'_, T> {
	fn observe_activity_resumption(
		&self, window: &mut Window,
		mut callback: impl FnMut(&mut T, &mut Window, &mut Context<T>) + 'static,
	) -> Subscription {
		let view = self.weak_entity();
		let (subscription, activate) = window.resumption_observers.insert(
			(),
			Box::new(move |window, cx| {
				view.update(cx, |view, cx| callback(view, window, cx))
					.is_ok()
			}),
		);
		activate();
		subscription
	}
}
