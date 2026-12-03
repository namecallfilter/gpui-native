// The name and the signatures of `new` and `run` are GPUI 0.2.2's, from `src/app.rs`.

use std::sync::mpsc::{Receiver, TryRecvError};

use crate::App;
use crate::native::{Engine, HostEvent, connection};

/// A reference to a GPUI application, typically constructed in the `main` function of your app.
/// You won't interact with this type much outside of initial configuration and startup.
#[derive(Debug)]
pub struct Application {
	engine: Engine,
	events: Receiver<HostEvent>,
}

impl Application {
	/// Builds an app for the host the calling thread is connected to.
	///
	/// # Panics
	///
	/// Panics if no host is connected to the thread, or another `Application` already took the
	/// connection. On Android the host calls the app's entry point on a connected thread.
	#[expect(
		clippy::new_without_default,
		reason = "it takes the thread's host connection, which no default value has"
	)]
	#[must_use]
	pub fn new() -> Self {
		let connection = connection::take().expect(
			"`Application::new` needs a host connected to this thread, and takes the connection",
		);
		Self {
			engine: Engine::new(connection.host),
			events: connection.events,
		}
	}

	/// Start the application. The provided callback will be called once the
	/// app is fully launched.
	///
	/// This runs the app's turns on the calling thread until the host is gone, which on Android
	/// is the life of the process.
	pub fn run<F>(self, on_finish_launching: F)
	where
		F: 'static + FnOnce(&mut App),
	{
		let Self { mut engine, events } = self;
		engine.turn(on_finish_launching);
		loop {
			let event = if engine.has_pending_effects() {
				match events.try_recv() {
					Err(TryRecvError::Empty) => {
						engine.turn(|_| {});
						continue;
					}
					event => event.ok(),
				}
			} else {
				events.recv().ok()
			};
			let Some(event) = event else { break };
			engine.handle(event);
		}
	}
}
