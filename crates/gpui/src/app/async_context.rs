// Adapted from gpui 0.2.2, `src/app/async_context.rs`.

use std::cell::RefCell;
use std::rc::Weak;

use anyhow::Context as _;

use super::Context;
use crate::{App, AppContext, BackgroundExecutor, Entity, ForegroundExecutor, Result, Task};

const APP_IN_USE: &str =
	"an `AsyncApp` cannot reach the app from inside a callback that was given the app";

/// An async-friendly version of [`App`] with a static lifetime so it can be held across `await`
/// points in async code. You're provided with an instance when calling [`App::spawn`], and you
/// can also create one with [`App::to_async`]. Internally, this holds a weak reference to an
/// `App`, so its methods are fallible to protect against cases where the [`App`] is dropped.
///
/// It reaches the app from a future of the foreground executor, which the app polls in a turn of
/// its own. The effects a method leaves are flushed and the window is rendered when that turn
/// ends, which is when the future next waits or returns, and not when the method returns.
///
/// The methods that reach the app return an error once the app is gone. They panic when the app
/// is in use already, which it is inside a callback that was given the app: a listener, an
/// observer, or the function of an [`update`](Self::update). Only a read inside a read is let
/// through.
///
/// It stays on the app's thread:
///
/// ```compile_fail,E0277
/// fn assert_send<T: Send>() {}
/// assert_send::<gpui::AsyncApp>();
/// ```
#[derive(Clone, Debug)]
pub struct AsyncApp {
	pub(super) app: Weak<RefCell<App>>,
	pub(super) background_executor: BackgroundExecutor,
	pub(super) foreground_executor: ForegroundExecutor,
}

impl AppContext for AsyncApp {
	type Result<T> = Result<T>;

	#[track_caller]
	fn new<T: 'static>(
		&mut self, build_entity: impl FnOnce(&mut Context<T>) -> T,
	) -> Result<Entity<T>> {
		self.update(|cx| cx.new(build_entity))
	}

	#[track_caller]
	fn update_entity<T: 'static, R>(
		&mut self, handle: &Entity<T>, update: impl FnOnce(&mut T, &mut Context<T>) -> R,
	) -> Result<R> {
		self.update(|cx| cx.update_entity(handle, update))
	}

	#[track_caller]
	fn read_entity<T, R>(&self, handle: &Entity<T>, read: impl FnOnce(&T, &App) -> R) -> Result<R>
	where
		T: 'static,
	{
		let app = self.app.upgrade().context("app was released")?;
		let app = app.try_borrow().expect(APP_IN_USE);
		Ok(app.read_entity(handle, read))
	}

	fn background_spawn<R>(&self, future: impl Future<Output = R> + Send + 'static) -> Task<R>
	where
		R: Send + 'static,
	{
		self.background_executor.spawn(future)
	}
}

impl AsyncApp {
	/// Get an executor which can be used to spawn futures in the background.
	#[must_use]
	pub fn background_executor(&self) -> &BackgroundExecutor {
		&self.background_executor
	}

	/// Get an executor which can be used to spawn futures in the foreground.
	#[must_use]
	pub fn foreground_executor(&self) -> &ForegroundExecutor {
		&self.foreground_executor
	}

	/// Invoke the given function in the context of the app.
	///
	/// The effects it leaves are flushed at the end of the turn, not when this returns.
	///
	/// # Errors
	///
	/// Fails if the app is gone.
	///
	/// # Panics
	///
	/// Panics if this is called from inside a callback that was given the app, such as a
	/// listener, an observer, or the function of another `update` or of a read.
	#[track_caller]
	pub fn update<R>(&self, f: impl FnOnce(&mut App) -> R) -> Result<R> {
		let app = self.app.upgrade().context("app was released")?;
		let mut app = app.try_borrow_mut().expect(APP_IN_USE);
		Ok(f(&mut app))
	}

	/// Schedule a future to be polled on the app thread.
	///
	/// A future that is spawned once the app is gone is never polled.
	pub fn spawn<AsyncFn, R>(&self, f: AsyncFn) -> Task<R>
	where
		AsyncFn: AsyncFnOnce(&mut AsyncApp) -> R + 'static,
		R: 'static,
	{
		let mut cx = self.clone();
		self.foreground_executor
			.spawn(async move { f(&mut cx).await })
	}
}
