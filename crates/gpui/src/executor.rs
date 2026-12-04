// `ForegroundExecutor` and `Task` have the names, signatures and doc comments of gpui 0.2.2's, from
// `src/executor.rs`. How a task reaches the app thread is written for this engine.

use std::fmt::{self, Debug, Formatter};
use std::marker::PhantomData;
use std::mem;
use std::panic::Location;
use std::pin::Pin;
use std::rc::Rc;
use std::sync::Arc;
use std::sync::mpsc::Sender;
use std::task::{Context, Poll};

use async_task::Runnable;

use crate::App;

/// A pointer to the executor that is currently running, for spawning tasks on the app thread.
///
/// This is intentionally `!Send` via the `not_send` marker field. This is because
/// `ForegroundExecutor::spawn` does not require `Send` but checks at runtime that the future is
/// only polled from the same thread it was spawned from. These checks would fail when spawning
/// foreground tasks from background threads.
#[derive(Clone)]
pub struct ForegroundExecutor {
	schedule: Arc<dyn Fn(Runnable) + Send + Sync>,
	not_send: PhantomData<Rc<()>>,
}

impl ForegroundExecutor {
	/// Creates an executor that gives each task to `schedule` whenever the task can make
	/// progress. `schedule` is called on whichever thread woke the task, and whoever it gives the
	/// task to runs it on the thread the executor is used on.
	pub(crate) fn new(schedule: impl Fn(Runnable) + Send + Sync + 'static) -> Self {
		Self {
			schedule: Arc::new(schedule),
			not_send: PhantomData,
		}
	}

	/// Enqueues the given Task to run on the app thread at some point in the future.
	pub fn spawn<R>(&self, future: impl Future<Output = R> + 'static) -> Task<R>
	where
		R: 'static,
	{
		let schedule = Arc::clone(&self.schedule);
		let (runnable, task) = async_task::spawn_local(future, move |runnable| schedule(runnable));
		runnable.schedule();
		Task(TaskState::Spawned(task))
	}
}

impl Debug for ForegroundExecutor {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("ForegroundExecutor").finish_non_exhaustive()
	}
}

/// Puts `message`, which holds a task, on the queue of the thread that runs the task.
pub(crate) fn send_task<M>(queue: &Sender<M>, message: M) {
	if let Err(unsent) = queue.send(message) {
		// The thread that runs the task has dropped its queue. The task is leaked: its future
		// can be dropped only on that thread, and this can be any other.
		mem::forget(unsent);
	}
}

/// Task is a primitive that allows work to happen in the background.
///
/// It implements [`Future`] so you can `.await` on it.
///
/// If you drop a task it will be cancelled immediately. Calling [`Task::detach`] allows
/// the task to continue running, but with no way to return a value.
#[must_use]
#[derive(Debug)]
pub struct Task<T>(TaskState<T>);

#[derive(Debug)]
enum TaskState<T> {
	/// A task that is ready to return a value.
	Ready(Option<T>),

	/// A task that is currently running.
	Spawned(async_task::Task<T>),
}

impl<T> Task<T> {
	/// Creates a new task that will resolve with the value.
	pub fn ready(val: T) -> Self {
		Self(TaskState::Ready(Some(val)))
	}

	/// Detaching a task runs it to completion in the background.
	pub fn detach(self) {
		match self {
			Self(TaskState::Ready(_)) => {}
			Self(TaskState::Spawned(task)) => task.detach(),
		}
	}
}

impl<E, T> Task<Result<T, E>>
where
	T: 'static,
	E: 'static + Debug,
{
	/// Run the task to completion in the background and log any
	/// errors that occur.
	#[track_caller]
	pub fn detach_and_log_err(self, cx: &App) {
		let location = Location::caller();
		cx.foreground_executor()
			.spawn(async move {
				if let Err(error) = self.await {
					log::error!("{location}: {error:?}");
				}
			})
			.detach();
	}
}

// The value of a ready task is only ever moved out, never pinned.
impl<T> Unpin for Task<T> {}

impl<T> Future for Task<T> {
	type Output = T;

	/// # Panics
	///
	/// Panics if the task is polled again after it returned its value.
	fn poll(self: Pin<&mut Self>, cx: &mut Context) -> Poll<Self::Output> {
		match &mut self.get_mut().0 {
			TaskState::Ready(val) => {
				Poll::Ready(val.take().expect("a task is not polled after it is ready"))
			}
			TaskState::Spawned(task) => Pin::new(task).poll(cx),
		}
	}
}
