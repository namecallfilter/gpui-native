use crate::App;
use crate::native::Host;

/// An [`App`] attached to a [`Host`], driven one turn at a time.
///
/// App code only ever sees the [`App`] inside a turn, so every change it makes is followed by the
/// render and the batch that show it.
///
/// # Examples
///
/// ```
/// use std::sync::mpsc::{self, Sender};
///
/// use gpui::native::{Engine, Host};
/// use gpui::prelude::*;
/// use gpui::{Window, WindowOptions, div};
///
/// struct Hello;
///
/// impl Render for Hello {
/// 	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
/// 		div().child("hello")
/// 	}
/// }
///
/// struct Batches(Sender<Vec<u8>>);
///
/// impl Host for Batches {
/// 	fn submit(&mut self, batch: Vec<u8>) {
/// 		self.0
/// 			.send(batch)
/// 			.expect("the receiver outlives the engine");
/// 	}
/// }
///
/// let (sender, batches) = mpsc::channel();
/// let mut engine = Engine::new(Batches(sender));
/// engine.turn(|cx| cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Hello)))?;
/// assert_eq!(
/// 	batches.try_iter().count(),
/// 	1,
/// 	"opening the window rendered its root view"
/// );
/// # Ok::<(), anyhow::Error>(())
/// ```
#[derive(Debug)]
pub struct Engine {
	app: App,
}

impl Engine {
	pub fn new(host: impl Host + 'static) -> Self {
		Self {
			app: App::new_app(Box::new(host)),
		}
	}

	/// Runs `f` as one turn. When it returns, the window is rendered if anything invalidated it,
	/// and the host is sent one batch if that render changed the tree.
	pub fn turn<R>(&mut self, f: impl FnOnce(&mut App) -> R) -> R {
		let result = f(&mut self.app);
		self.app.finish_turn();
		result
	}
}
