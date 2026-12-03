use crate::App;
use crate::native::{Host, HostEvent};

/// An [`App`] and its [`Host`], driven one turn at a time.
///
/// App code only ever sees the [`App`] inside a turn, so the end of a turn is the one place where
/// what it changed is rendered and sent.
#[derive(Debug)]
pub(crate) struct Engine {
	app: App,
}

impl Engine {
	pub(crate) fn new(host: Box<dyn Host>) -> Self {
		Self {
			app: App::new_app(host),
		}
	}

	/// Runs `f` as one turn. When it returns, the window is rendered if anything invalidated it,
	/// and the host is sent one batch if that render changed the tree and the host is ready for
	/// it.
	pub(crate) fn turn<R>(&mut self, f: impl FnOnce(&mut App) -> R) -> R {
		let result = f(&mut self.app);
		self.app.finish_turn();
		result
	}

	/// Runs the turn that `event` starts.
	pub(crate) fn handle(&mut self, event: HostEvent) {
		self.turn(|cx| cx.handle_host_event(event));
	}
}
