//! The Activity that shows the window, which a desktop window has none of: hearing when it is
//! resumed and paused.

use crate::element::seal::Sealed;
use crate::{Context, Subscription, Window};

/// What this engine adds to [`Context`]: the Activity that shows the window.
pub trait ContextExt<T>: Sealed {
	/// Register a callback to be invoked when the Activity that shows the window is resumed or
	/// paused, which [`WindowExt::is_activity_resumed`](super::WindowExt::is_activity_resumed)
	/// then says. Returns a subscription and persists until the subscription is dropped.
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
