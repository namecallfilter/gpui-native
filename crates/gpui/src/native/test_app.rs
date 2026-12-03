use std::sync::mpsc::{self, Receiver, Sender};

use crate::App;
use crate::native::{Engine, Host};

/// A headless app for tests: its host shows nothing and keeps each batch for the test to read.
#[derive(Debug)]
pub struct TestApp {
	engine: Engine,
	batches: Receiver<Vec<u8>>,
}

struct ChannelHost(Sender<Vec<u8>>);

impl Host for ChannelHost {
	fn submit(&mut self, batch: Vec<u8>) {
		self.0
			.send(batch)
			.expect("the `TestApp` that owns this host also owns the receiver");
	}
}

impl TestApp {
	#[must_use]
	pub fn new() -> Self {
		let (sender, batches) = mpsc::channel();
		Self {
			engine: Engine::new(ChannelHost(sender)),
			batches,
		}
	}

	/// Runs `f` and then finishes the turn, as [`Engine::turn`] does.
	pub fn update<R>(&mut self, f: impl FnOnce(&mut App) -> R) -> R {
		self.engine.turn(f)
	}

	/// Returns the batches submitted since the last call, oldest first.
	pub fn take_batches(&mut self) -> Vec<Vec<u8>> {
		self.batches.try_iter().collect()
	}
}

impl Default for TestApp {
	fn default() -> Self {
		Self::new()
	}
}
