//! A future spawned with `spawn` reaches the app through its `AsyncApp`, in the turns that poll
//! it. The background executor runs futures on threads of its own, and its timers wake the
//! futures of either executor.

use std::cell::Cell;
use std::pin::Pin;
use std::rc::Rc;
use std::task::{Context as TaskContext, Waker};
use std::thread;
use std::time::{Duration, Instant};

use futures_channel::oneshot;
use gpui::native::TestApp;
use gpui::prelude::*;
use gpui::{BackgroundExecutor, Window, WindowOptions, div};

struct Counter {
	count: u32,
	renders: Rc<Cell<u32>>,
}

impl Render for Counter {
	fn render(&mut self, _window: &mut Window, _cx: &mut Context<Self>) -> impl IntoElement {
		self.renders.set(self.renders.get() + 1);
		div().child(self.count.to_string())
	}
}

fn background_executor(app: &mut TestApp) -> BackgroundExecutor {
	app.update(|cx| cx.background_executor().clone())
}

#[test]
fn a_spawned_future_reaches_the_app_after_it_has_waited() {
	let mut app = TestApp::new();
	let (sender, receiver) = oneshot::channel::<u32>();
	let kept = app.update(|cx| cx.new(|_| 1_u32));

	let task = app.update(|cx| {
		cx.spawn(async move |cx| {
			let sent = receiver.await.expect("the test sends a value");
			let made = cx.new(|_| sent)?;
			let sum = made.read_with(cx, |made, _| *made)? + kept.read_with(cx, |kept, _| *kept)?;
			kept.update(cx, |kept, _| *kept = sum)?;
			let doubled = cx.spawn(async move |cx| cx.update(|cx| *kept.read(cx) * 2));
			doubled.await
		})
	});
	sender.send(2).expect("the future is waiting");

	assert_eq!(app.block_on(task).expect("the app is alive"), 6);
}

#[test]
fn what_a_future_changes_is_flushed_and_rendered_when_its_turn_ends() {
	let mut app = TestApp::new();
	let renders = Rc::new(Cell::new(0));
	let observed = Rc::new(Cell::new(0));
	let counter = app.update(|cx| {
		let counter = cx.new(|_| Counter {
			count: 0,
			renders: Rc::clone(&renders),
		});
		let root = counter.clone();
		cx.open_window(WindowOptions::default(), |_, _| root)
			.expect("the app has no window yet");
		let observed = Rc::clone(&observed);
		cx.observe(&counter, move |_, _| observed.set(observed.get() + 1))
			.detach();
		counter
	});
	let renders_before = renders.get();
	let (sender, woken) = oneshot::channel::<()>();

	let task = app.update(|cx| {
		let renders = Rc::clone(&renders);
		let observed = Rc::clone(&observed);
		cx.spawn(async move |cx| {
			woken.await?;
			for _ in 0..2 {
				counter.update(cx, |counter, cx| {
					counter.count += 1;
					cx.notify();
				})?;
			}
			anyhow::Ok((observed.get(), renders.get()))
		})
	});
	sender.send(()).expect("the future is waiting");
	let in_the_turn = app.block_on(task).expect("the app is alive");

	assert_eq!(
		in_the_turn,
		(0, renders_before),
		"an update made by a future neither runs the observers nor renders by itself"
	);
	assert_eq!(
		(observed.get(), renders.get()),
		(1, renders_before + 1),
		"the turn that polled the future ends as every turn does, with one flush and one render"
	);
}

#[test]
fn an_async_app_that_outlives_the_app_returns_errors() {
	let mut app = TestApp::new();
	let (mut cx, entity) = app.update(|cx| (cx.to_async(), cx.new(|_| 1_u32)));
	drop(app);

	let results = [
		("update", cx.update(|_| ()).is_err()),
		("new", cx.new(|_| ()).is_err()),
		("update_entity", entity.update(&mut cx, |_, _| ()).is_err()),
		("read_entity", entity.read_with(&cx, |_, _| ()).is_err()),
	];
	assert_eq!(
		results,
		[
			("update", true),
			("new", true),
			("update_entity", true),
			("read_entity", true)
		],
		"each method that reaches the app says whether it returned an error"
	);
}

#[test]
#[should_panic(expected = "an `AsyncApp` cannot reach the app from inside a callback")]
fn an_update_inside_an_update_panics() {
	let mut app = TestApp::new();

	app.update(|cx| {
		cx.spawn(async move |cx| {
			let clone = cx.clone();
			cx.update(|_| clone.update(|_| ()))
		})
		.detach();
	});
}

#[test]
#[should_panic(expected = "an `AsyncApp` cannot reach the app from inside a callback")]
fn a_read_through_an_async_app_inside_a_callback_that_has_the_app_panics() {
	let mut app = TestApp::new();

	app.update(|cx| {
		let entity = cx.new(|_| 1_u32);
		let async_cx = cx.to_async();
		let _: gpui::Result<u32> = entity.read_with(&async_cx, |count, _| *count);
	});
}

#[test]
fn a_weak_handle_updates_and_reads_its_entity_until_it_is_released() {
	let mut app = TestApp::new();
	let entity = app.update(|cx| cx.new(|_| 1_u32));
	let weak = entity.downgrade();

	let while_alive = app.update(|cx| {
		let updated = weak.update(cx, |count, _| {
			*count += 1;
			*count
		});
		(updated.ok(), weak.read_with(cx, |count, _| *count).ok())
	});
	drop(entity);
	let after_release = app.update(|cx| {
		let updated = weak.update(cx, |count, _| *count);
		(updated.ok(), weak.read_with(cx, |count, _| *count).ok())
	});

	assert_eq!(while_alive, (Some(2), Some(2)));
	assert_eq!(after_release, (None, None));
}

#[test]
fn a_future_spawned_from_a_context_holds_its_entity_weakly() {
	let mut app = TestApp::new();
	let (sender, released) = oneshot::channel::<()>();
	let entity = app.update(|cx| cx.new(|_| 1_u32));

	let task = app.update(|cx| {
		entity.update(cx, |_, cx| {
			cx.spawn(async move |this, cx| {
				let updated = this.update(cx, |count, _| {
					*count += 1;
					*count
				});
				let read = this.read_with(cx, |count, _| *count);
				released.await.expect("the test sends a value");
				let after_release = this.update(cx, |count, _| *count);
				(updated.ok(), read.ok(), after_release.ok())
			})
		})
	});
	drop(entity);
	sender.send(()).expect("the future is waiting");

	assert_eq!(
		app.block_on(task),
		(Some(2), Some(2), None),
		"what the future's handle updated and read while the entity lived, and after its release"
	);
}

#[test]
fn a_background_future_runs_off_the_app_thread_and_its_value_comes_back() {
	let mut app = TestApp::new();

	let task = app.update(|cx| {
		cx.spawn(async move |cx| {
			let background = cx.background_spawn(async { thread::current().id() }).await;
			(background, thread::current().id())
		})
	});
	let (background, foreground) = app.block_on(task);

	assert_eq!(
		foreground,
		thread::current().id(),
		"the future that awaited the background task goes on where the app runs"
	);
	assert_ne!(
		background, foreground,
		"the background future ran on a thread of the pool"
	);
}

#[test]
fn a_timer_wakes_a_background_future_no_sooner_than_its_duration() {
	let mut app = TestApp::new();
	let duration = Duration::from_millis(20);

	let task = app.update(|cx| {
		let executor = cx.background_executor().clone();
		cx.background_spawn(async move {
			let started = Instant::now();
			executor.timer(duration).await;
			started.elapsed()
		})
	});
	let elapsed = app.block_on(task);

	assert!(
		elapsed >= duration,
		"a timer of {duration:?} was ready after {elapsed:?}"
	);
}

#[test]
fn a_timer_wakes_a_foreground_future_before_one_that_was_started_first_and_is_due_later() {
	let mut app = TestApp::new();
	let executor = background_executor(&mut app);
	let mut later = executor.timer(Duration::from_secs(3600));

	app.block_on(executor.timer(Duration::from_millis(10)));

	let mut cx = TaskContext::from_waker(Waker::noop());
	assert!(
		Pin::new(&mut later).poll(&mut cx).is_pending(),
		"the timer of an hour is not ready when the one of 10 ms is"
	);
}

#[test]
fn a_timer_of_no_duration_is_ready_at_once() {
	let mut app = TestApp::new();
	let mut timer = background_executor(&mut app).timer(Duration::ZERO);

	let mut cx = TaskContext::from_waker(Waker::noop());
	assert!(
		Pin::new(&mut timer).poll(&mut cx).is_ready(),
		"nothing has to run for a timer of no duration to be ready"
	);
}
