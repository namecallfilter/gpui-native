//! The system's back, which a desktop window has none of, and leaving the app.

use crate::element::seal::Sealed;
use crate::listeners::ElementListener;
use crate::{App, InteractiveElement, Window};

/// What an [`on_back`](BackHandlingElement::on_back) listener is told of a back.
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[non_exhaustive]
pub struct BackEvent {
	/// Whether the back ends a predictive back gesture that Android showed the progress of, from
	/// Android 14 on, rather than coming at once: from the back button, or from a gesture that
	/// Android shows no progress of.
	pub gesture: bool,
}

/// What this engine adds to [`InteractiveElement`]: the system's back.
pub trait BackHandlingElement: InteractiveElement {
	/// Bind the given callback to the system's back.
	///
	/// While the element is shown, the host takes back from Android, which would otherwise leave
	/// the app, and the listener always handles it: to leave the app, it
	/// [finishes the Activity](WindowExt::finish_activity). An element that is hidden, or in a
	/// hidden one, does not take back. Of the elements that take it, back goes to the one that
	/// was given a listener last, and on a new Activity too, and only its own listeners run, from
	/// the first added to the last, unless one of them calls [`App::stop_propagation`].
	///
	/// The host says which element back goes to as Android asks, so that its predictive back
	/// gesture shows back leaving the app only when it does. Back goes to the elements as the host
	/// shows them, which a render that the host has yet to apply has not changed.
	///
	/// See [`Context::listener`](crate::Context::listener) to get access to a view's state from
	/// this callback.
	///
	/// # Examples
	///
	/// ```
	/// use gpui::native::BackHandlingElement;
	/// use gpui::prelude::*;
	/// use gpui::{Window, div};
	///
	/// struct Pages {
	/// 	open: usize,
	/// }
	///
	/// impl Render for Pages {
	/// 	fn render(&mut self, _window: &mut Window, cx: &mut Context<Self>) -> impl IntoElement {
	/// 		let page = div().child(format!("Page {}", self.open));
	/// 		if self.open == 0 {
	/// 			return page;
	/// 		}
	/// 		page.on_back(cx.listener(|pages: &mut Self, _, _, cx| {
	/// 			// Back reaches the listener again until the host applies the batch that removes it.
	/// 			pages.open = pages.open.saturating_sub(1);
	/// 			cx.notify();
	/// 		}))
	/// 	}
	/// }
	/// ```
	#[must_use]
	fn on_back(mut self, listener: impl Fn(&BackEvent, &mut Window, &mut App) + 'static) -> Self {
		self.interactivity()
			.listeners
			.back
			.push(ElementListener::new(listener));
		self
	}
}

impl<E: InteractiveElement> BackHandlingElement for E {}

/// What this engine adds to [`Window`]: the Activity that shows it.
pub trait WindowExt: Sealed {
	/// Finishes the Activity that shows the window at the end of the turn, as Android's back
	/// does when the app takes none. If that Activity is gone before its host is sent the batch
	/// that finishes it, no Activity is finished.
	///
	/// The app goes on, and a new Activity, such as one the launcher starts, shows the window as
	/// it is then.
	fn finish_activity(&mut self);
}

impl Sealed for Window {}

impl WindowExt for Window {
	fn finish_activity(&mut self) {
		self.finishing_activity = true;
	}
}
