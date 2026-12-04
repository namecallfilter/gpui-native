use std::sync::mpsc::{self, Receiver, Sender};

use async_task::Runnable;
use thiserror::Error;

use crate::ForegroundExecutor;
use crate::executor::send_task;
use crate::native::HostEvent;

/// What starts a turn on the app thread.
#[derive(Debug)]
pub(crate) enum Message {
	Host(HostEvent),
	/// A task of the foreground executor can make progress.
	Task(Runnable),
	/// The queue's [`EventSender`] was dropped.
	HostGone,
}

/// Makes the queue of an app thread. The host keeps the sender, and the thread that will run the
/// app gives the queue to [`connect`](crate::native::connect).
#[must_use]
pub fn event_queue() -> (EventSender, EventQueue) {
	let (sender, messages) = mpsc::channel();
	let host_end = EventSender {
		messages: sender.clone(),
	};
	(host_end, EventQueue { messages, sender })
}

/// The host's end of an app thread's queue. The app runs until it is dropped.
#[derive(Debug)]
pub struct EventSender {
	messages: Sender<Message>,
}

impl EventSender {
	/// Puts `event` on the queue. The app thread handles the queue's events in the order they
	/// were sent, each in a turn of its own.
	///
	/// # Errors
	///
	/// Returns an error if the app is gone.
	pub fn send(&self, event: HostEvent) -> Result<(), AppGone> {
		self.messages
			.send(Message::Host(event))
			.map_err(|_| AppGone)
	}
}

impl Drop for EventSender {
	fn drop(&mut self) {
		// If the app is gone already, there is nobody left to tell.
		let _: Result<(), _> = self.messages.send(Message::HostGone);
	}
}

/// The app that was to handle an event no longer runs.
#[derive(Debug, Clone, Copy, PartialEq, Eq, Error)]
#[error("the app that handles this queue's events is gone")]
pub struct AppGone;

/// An app thread's queue: the events of its host, and the tasks of its foreground executor that
/// can make progress.
#[derive(Debug)]
pub struct EventQueue {
	// A task's future can be dropped only on the app thread. The tasks still queued when the app
	// ends are: a `Receiver` drops the messages it holds when it is dropped.
	messages: Receiver<Message>,
	sender: Sender<Message>,
}

impl EventQueue {
	/// Waits for the next message.
	pub(crate) fn recv(&self) -> Message {
		self.messages
			.recv()
			.expect("the queue holds a sender of its own, so it is never disconnected")
	}

	/// The next message, if one is waiting.
	pub(crate) fn try_recv(&self) -> Option<Message> {
		self.messages.try_recv().ok()
	}

	/// An executor whose tasks are run by the thread that takes this queue's messages.
	pub(crate) fn executor(&self) -> ForegroundExecutor {
		let sender = self.sender.clone();
		ForegroundExecutor::new(move |runnable| send_task(&sender, Message::Task(runnable)))
	}
}
