use std::sync::mpsc::{self, Receiver, Sender};

use gpui_native_layout::LayoutTree;
use gpui_native_wire::Batch;

use crate::App;
use crate::native::{Engine, Host};

/// A headless app for tests: its host shows nothing and keeps each batch for the test to read.
///
/// The host checks every batch as a real one does, and panics on one a real host would refuse.
#[derive(Debug)]
pub struct TestApp {
	engine: Engine,
	batches: Receiver<Vec<u8>>,
}

struct ChannelHost {
	batches: Sender<Vec<u8>>,
	tree: LayoutTree,
}

impl Host for ChannelHost {
	fn submit(&mut self, batch: Vec<u8>) {
		let parsed = Batch::parse(&batch).expect("the engine writes well-formed batches");
		self.tree
			.apply(&parsed)
			.expect("the engine's batches leave a well-formed tree");
		self.batches
			.send(batch)
			.expect("the `TestApp` that owns this host also owns the receiver");
	}
}

impl TestApp {
	#[must_use]
	pub fn new() -> Self {
		let (sender, batches) = mpsc::channel();
		Self {
			engine: Engine::new(ChannelHost {
				batches: sender,
				tree: LayoutTree::new(1.),
			}),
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
