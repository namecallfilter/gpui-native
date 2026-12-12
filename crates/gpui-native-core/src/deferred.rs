// Adapted from gpui_util 0.2.2, `src/util.rs`.

use std::fmt::{self, Debug, Formatter};

/// Runs its function when it is dropped, unless it is [aborted](Self::abort) first.
pub struct Deferred<F: FnOnce()>(Option<F>);

impl<F: FnOnce()> Deferred<F> {
	/// Drop without running the deferred function.
	pub fn abort(mut self) {
		self.0.take();
	}
}

impl<F: FnOnce()> Drop for Deferred<F> {
	fn drop(&mut self) {
		if let Some(f) = self.0.take() {
			f();
		}
	}
}

impl<F: FnOnce()> Debug for Deferred<F> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("Deferred").finish_non_exhaustive()
	}
}

/// Run the given function when the returned value is dropped (unless it's cancelled).
#[must_use]
pub(crate) fn defer<F: FnOnce()>(f: F) -> Deferred<F> {
	Deferred(Some(f))
}
