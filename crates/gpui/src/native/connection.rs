use std::cell::RefCell;
use std::sync::mpsc::Receiver;

use crate::native::{Host, HostEvent};

thread_local! {
	// GPUI's `Application::new()` takes no arguments, so the host cannot be passed to it.
	static CONNECTION: RefCell<Option<Connection>> = const { RefCell::new(None) };
}

pub(crate) struct Connection {
	pub(crate) host: Box<dyn Host>,
	pub(crate) events: Receiver<HostEvent>,
}

/// Makes the calling thread the app thread of `host`: the next [`Application`] created on it
/// sends its batches to `host` and takes its events from `events`.
///
/// [`Application::run`] returns when every sender of `events` is dropped. Connecting again before
/// an `Application` is created drops the host connected before.
///
/// [`Application`]: crate::Application
/// [`Application::run`]: crate::Application::run
///
/// # Examples
///
/// ```
/// use std::sync::mpsc::{self, Sender};
/// use std::thread;
///
/// use gpui::native::{self, AttachmentId, BatchSeq, Host, HostEvent};
/// use gpui::prelude::*;
/// use gpui::{Application, Window, WindowOptions, div};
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
/// 		self.0.send(batch).expect("the test outlives the app");
/// 	}
/// }
///
/// let (batch_sender, batches) = mpsc::channel();
/// let (event_sender, events) = mpsc::channel();
/// let app_thread = thread::spawn(move || {
/// 	native::connect(Batches(batch_sender), events);
/// 	Application::new().run(|cx| {
/// 		cx.open_window(WindowOptions::default(), |_, cx| cx.new(|_| Hello))
/// 			.expect("the app has no window yet");
/// 	});
/// });
///
/// let attachment = AttachmentId(1);
/// event_sender.send(HostEvent::Attached { attachment })?;
/// let _whole_screen = batches.recv()?;
/// event_sender.send(HostEvent::Applied {
/// 	attachment,
/// 	seq: BatchSeq(1),
/// })?;
///
/// drop(event_sender);
/// app_thread.join().expect("the app does not panic");
/// # Ok::<(), Box<dyn std::error::Error>>(())
/// ```
pub fn connect(host: impl Host + 'static, events: Receiver<HostEvent>) {
	let connection = Connection {
		host: Box::new(host),
		events,
	};
	CONNECTION.with_borrow_mut(|slot| *slot = Some(connection));
}

/// Takes what [`connect`] left on this thread.
pub(crate) fn take() -> Option<Connection> {
	CONNECTION.take()
}
