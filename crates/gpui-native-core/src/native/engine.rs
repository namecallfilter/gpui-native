use std::cell::RefCell;
use std::ffi::CStr;
use std::fmt::{self, Debug, Formatter};
use std::rc::{Rc, Weak};
use std::sync::Arc;
use std::time::{Duration, Instant};

use async_task::Runnable;

use crate::element::index;
use crate::event_targets::EventTargets;
use crate::key_dispatch::OfferedKey;
use crate::native::attachment::Attachment;
use crate::native::{
	ActivityState, AttachmentId, BackEvent, BatchSeq, ClickSource, DoubleTapEvent, Host, HostEvent,
	LongPressEvent, NodeId, TextChange, TextReport, TraceSection, app_method,
};
use crate::tree::ListScrolled;
use crate::{App, AssetSource, Bounds, ForegroundExecutor, TextSystem, point, px, size};

/// How long a host that draws 60 frames a second waits for its next frame.
const FRAME: Duration = Duration::from_nanos(1_000_000_000 / 60);

/// An [`App`] and its [`Host`], driven one turn at a time.
///
/// App code only ever sees the [`App`] inside a turn, so the end of a turn is the one place where
/// what it changed is rendered and sent.
pub(crate) struct Engine {
	/// The handle that keeps the app alive. An [`AsyncApp`](crate::AsyncApp) holds a weak one,
	/// which it upgrades only for the length of a call, so the futures of the foreground executor
	/// find the app gone once the engine is dropped.
	app: Rc<RefCell<App>>,
	host: Box<dyn Host>,
	/// The host that is shown the window, if one is attached.
	attachment: Option<Attachment>,
}

impl Engine {
	/// `executor` gives its tasks to whoever calls [`run_task`](Self::run_task) with them.
	pub(crate) fn new(
		host: Box<dyn Host>, executor: ForegroundExecutor, asset_source: Arc<dyn AssetSource>,
	) -> Self {
		let text_system = Arc::new(TextSystem::new(host.fonts()));
		let clipboard = host.clipboard();
		let content_files = host.content_files();
		Self {
			app: Rc::new_cyclic(|this| {
				RefCell::new(App::new_app(
					Weak::clone(this),
					executor,
					asset_source,
					text_system,
					clipboard,
					content_files,
				))
			}),
			host,
			attachment: None,
		}
	}

	/// Runs `f` as one turn. When it returns, the effects it left are flushed, the window is
	/// rendered if anything invalidated it, and the host is sent one batch if that render changed
	/// the tree and the host is ready for it.
	pub(crate) fn turn<R>(&mut self, f: impl FnOnce(&mut App) -> R) -> R {
		let timer = TurnTimer::start(c"gpui:turn");
		let result = f(&mut self.app.borrow_mut());
		self.finish_turn(timer);
		result
	}

	/// Runs the turn in which `task`, a task of the app's foreground executor, makes progress.
	///
	/// The app is not borrowed while the task runs, which is what lets the task's future borrow
	/// it through an [`AsyncApp`](crate::AsyncApp).
	pub(crate) fn run_task(&mut self, task: Runnable) {
		let timer = TurnTimer::start(c"gpui:task");
		task.run();
		self.finish_turn(timer);
	}

	/// Whether the last turn left effects, which are flushed by the next turn whatever starts it.
	pub(crate) fn has_pending_effects(&self) -> bool {
		self.app.borrow().has_pending_effects()
	}

	/// Runs the turn that `event` starts. An event from a host that is no longer the one attached
	/// is dropped.
	#[expect(clippy::too_many_lines, reason = "one short arm for each host event")]
	pub(crate) fn handle(&mut self, event: HostEvent) {
		let timer = TurnTimer::start(c"gpui:event");
		match event {
			HostEvent::Attached {
				attachment,
				environment,
			} => {
				self.attachment = Some(Attachment::new(attachment));
				let mut app = self.app.borrow_mut();
				app.window_activated(false);
				app.environment_changed(environment);
				app.activity_changed(ActivityState::Stopped);
			}
			HostEvent::Environment {
				attachment,
				environment,
			} => self.told_by(attachment, |app| app.environment_changed(environment)),
			HostEvent::Detached { attachment } => {
				let detached = self
					.attachment
					.take_if(|current| current.id() == attachment);
				if detached.is_some() {
					let mut app = self.app.borrow_mut();
					app.window_activated(false);
					app.activity_changed(ActivityState::Stopped);
					app.host_detached();
				}
			}
			HostEvent::Applied { attachment, seq } => {
				if let Some(current) = &mut self.attachment
					&& current.id() == attachment
				{
					current.applied(seq);
				}
			}
			HostEvent::Click {
				attachment,
				seq,
				node,
				source,
			} => self.on_views(attachment, seq, |app, shown| app.click(node, source, shown)),
			HostEvent::LongPress {
				attachment,
				seq,
				node,
				source,
				x,
				y,
			} => {
				let event = LongPressEvent {
					source,
					position: (source == ClickSource::Touch).then(|| point(px(x), px(y))),
				};
				self.on_views(attachment, seq, |app, shown| {
					app.long_press(node, event, shown);
				});
			}
			HostEvent::DoubleTap {
				attachment,
				seq,
				node,
				x,
				y,
			} => {
				let event = DoubleTapEvent {
					position: point(px(x), px(y)),
				};
				self.on_views(attachment, seq, |app, shown| {
					app.double_tap(node, event, shown);
				});
			}
			HostEvent::TextClick {
				attachment,
				seq,
				node,
				range,
			} => self.on_views(attachment, seq, |app, shown| {
				app.text_click(node, index(range), shown);
			}),
			HostEvent::ListRefresh {
				attachment,
				seq,
				node,
			} => self.on_views(attachment, seq, |app, shown| app.list_refresh(node, shown)),
			HostEvent::ListReorder {
				attachment,
				seq,
				node,
				version,
				from,
				to,
			} => self.on_views(attachment, seq, |app, shown| {
				app.list_reorder(node, version, from, to, shown);
			}),
			HostEvent::Hover {
				attachment,
				seq,
				node,
				hovered,
			} => self.on_views(attachment, seq, |app, shown| {
				app.hover(node, hovered, shown);
			}),
			HostEvent::OutsideClick {
				attachment,
				seq,
				node,
			} => self.on_views(attachment, seq, |app, shown| app.outside_click(node, shown)),
			HostEvent::RangeAction {
				attachment,
				seq,
				node,
				action,
			} => self.on_views(attachment, seq, |app, shown| {
				app.range_action(node, action, shown);
			}),
			HostEvent::DismissAction {
				attachment,
				seq,
				node,
			} => self.on_views(attachment, seq, |app, shown| {
				app.dismiss_action(node, shown);
			}),
			HostEvent::Layout {
				attachment,
				seq,
				node,
				x,
				y,
				width,
				height,
			} => {
				let bounds = Bounds::new(point(px(x), px(y)), size(px(width), px(height)));
				self.on_views(attachment, seq, |app, shown| {
					app.laid_out(node, bounds, shown);
				});
			}
			HostEvent::Back {
				attachment,
				seq,
				node,
				gesture,
				settled,
			} => self.on_views(attachment, seq, |app, shown| {
				app.back(node, BackEvent { gesture, settled }, shown);
			}),
			HostEvent::Pointer {
				attachment,
				seq,
				node,
				phase,
				x,
				y,
			} => {
				let position = point(px(x), px(y));
				self.on_views(attachment, seq, |app, shown| {
					app.pointer(node, phase, position, shown);
				});
			}
			HostEvent::Scroll {
				attachment,
				node,
				x,
				y,
			} => {
				let scrolled = point(px(x), px(y));
				self.told_by(attachment, |app| {
					app.host_told(|tree| tree.scrolled(node, scrolled));
				});
			}
			HostEvent::CanvasSize {
				attachment,
				node,
				width,
				height,
			} => {
				let laid_out = size(px(width), px(height));
				self.told_by(attachment, |app| {
					app.host_told(|tree| tree.canvas_sized(node, laid_out));
				});
			}
			HostEvent::ImageLoad {
				attachment,
				node,
				source,
				load,
			} => self.told_by(attachment, |app| {
				app.host_told(|tree| tree.image_load(node, &source, load));
			}),
			HostEvent::ListRange {
				attachment,
				node,
				version,
				start,
				end,
			} => self.told_by(attachment, |app| {
				app.host_told(|tree| tree.list_range(node, version, start..end));
			}),
			HostEvent::ListScroll {
				attachment,
				node,
				version,
				first,
				end,
				offset,
				at_start,
			} => {
				let scrolled = ListScrolled {
					version,
					in_sight: first..end,
					offset: px(offset),
					at_start,
				};
				self.told_by(attachment, |app| app.list_scrolled(node, scrolled));
			}
			HostEvent::FocusChanged {
				attachment,
				seq,
				node,
			} => self.focus_changed(attachment, seq, node),
			HostEvent::KeyDown {
				attachment,
				key,
				event,
			} => self.told_by(attachment, |app| {
				app.key_down(OfferedKey { id: key, event });
			}),
			HostEvent::KeyUp { attachment, event } => {
				self.told_by(attachment, |app| app.key_up(&event));
			}
			HostEvent::WindowActive { attachment, active } => {
				self.told_by(attachment, |app| app.window_activated(active));
			}
			HostEvent::Started { attachment } | HostEvent::Paused { attachment } => {
				self.told_by(attachment, |app| {
					app.activity_changed(ActivityState::Started);
				});
			}
			HostEvent::Resumed { attachment } => {
				self.told_by(attachment, |app| {
					app.activity_changed(ActivityState::Resumed);
				});
			}
			HostEvent::Stopped { attachment } => {
				self.told_by(attachment, |app| {
					app.activity_changed(ActivityState::Stopped);
				});
			}
			HostEvent::Frame { attachment, time } => {
				self.told_by(attachment, |app| app.frame_drawn(time));
			}
			HostEvent::RowReleased {
				attachment,
				node,
				row,
			} => self.told_by(attachment, |app| {
				app.host_told(|tree| tree.row_released(node, row));
			}),
			HostEvent::TextChanged {
				attachment,
				seq,
				node,
				revision,
				text,
				selection,
			} => {
				let report = TextReport {
					seq,
					revision,
					change: TextChange::Edited {
						text,
						selection: selection.into(),
					},
				};
				self.told_by(attachment, |app| app.text_reported(node, report));
			}
			HostEvent::SelectionChanged {
				attachment,
				seq,
				node,
				revision,
				selection,
			} => {
				let report = TextReport {
					seq,
					revision,
					change: TextChange::Selected(selection.into()),
				};
				self.told_by(attachment, |app| app.text_reported(node, report));
			}
			HostEvent::Submit {
				attachment,
				seq,
				node,
				revision,
				text,
			} => {
				let report = TextReport {
					seq,
					revision,
					change: TextChange::Submitted(text),
				};
				self.told_by(attachment, |app| app.text_reported(node, report));
			}
			HostEvent::ValueChanged {
				attachment,
				seq,
				value,
				number,
			} => self.told_by(attachment, |app| app.value_changed(value, number, seq)),
			HostEvent::ValueSettled {
				attachment,
				value,
				token,
				settled,
			} => self.told_by(attachment, |app| app.value_settled(value, token, settled)),
			HostEvent::DragEnded {
				attachment,
				seq,
				value,
				ended,
			} => self.told_by(attachment, |app| app.drag_ended(value, ended, seq)),
			HostEvent::Reply { request, value } => {
				let app = self.app.borrow();
				app.host_requests.end(request, Some(Ok(value)));
			}
			HostEvent::StreamItem { request, value } => {
				self.app.borrow().host_requests.item(request, value);
			}
			HostEvent::StreamEnded { request } => {
				self.app.borrow().host_requests.end(request, None);
			}
			HostEvent::RequestFailed { request, error } => {
				let app = self.app.borrow();
				app.host_requests.end(request, Some(Err(error)));
			}
			HostEvent::MethodCalled {
				call,
				name,
				arguments,
			} => app_method::start(&mut self.app.borrow_mut(), call, &name, &arguments),
			HostEvent::CallCancelled { call } => self.app.borrow_mut().methods.cancel(call),
		}
		self.finish_turn(timer);
	}

	/// Has `handle` handle an event on the views that the host `attachment` showed when `seq` was
	/// the last batch it applied, unless another host is the one attached by now. `handle` is
	/// given the event targets of those views, or `None` if they are the window's.
	fn on_views(
		&self, attachment: AttachmentId, seq: BatchSeq,
		handle: impl FnOnce(&mut App, Option<&EventTargets>),
	) {
		if let Some(current) = &self.attachment
			&& current.id() == attachment
		{
			handle(&mut self.app.borrow_mut(), current.shown(seq));
		}
	}

	/// Records that the host `attachment` has input focus on the view of `node`, or on none, unless
	/// another host is the one attached by now or the host was sent a batch after `seq` that moves
	/// focus.
	fn focus_changed(&self, attachment: AttachmentId, seq: BatchSeq, node: Option<NodeId>) {
		if let Some(current) = &self.attachment
			&& current.id() == attachment
			&& !current.moved_focus_after(seq)
		{
			self.app
				.borrow_mut()
				.focus_moved_on_host(node, current.shown(seq));
		}
	}

	/// Has `record` record in the app what the host `attachment` told of its views, unless
	/// another host is the one attached by now.
	fn told_by(&self, attachment: AttachmentId, record: impl FnOnce(&mut App)) {
		if let Some(current) = &self.attachment
			&& current.id() == attachment
		{
			record(&mut self.app.borrow_mut());
		}
	}

	/// Flushes the effects, renders the window if anything invalidated it, sends the host the
	/// batch of what changed, releases the entities whose last handle the render dropped, gives the
	/// host what the app asks and answers its Android code, the keys that the app could use and its
	/// answers for those it was offered, and tells the host how long the turn that `timer` times took.
	///
	/// With no host attached, or while the host has a batch it has not applied, nothing is
	/// rendered and the window stays invalidated, so the changes of every turn until then go out
	/// as one batch.
	fn finish_turn(&mut self, timer: TurnTimer) {
		let mut app = self.app.borrow_mut();
		app.flush_effects();
		if let Some(attachment) = &mut self.attachment
			&& let Some((header, base)) = attachment.next_batch()
			&& let Some(rendered) = app.render(header, base)
		{
			self.host.submit(rendered.batch);
			attachment.sent(rendered.shown, rendered.moves_focus);
		}
		app.release_dropped_entities();
		app.tell_fullscreen();
		for request in app.host_requests.take_unsent() {
			self.host.request(request);
		}
		if let Some(claims) = app.keys.take_changed_claims() {
			self.host.claim_keys(claims);
		}
		for (key, used) in app.keys.take_answers() {
			self.host.key_answered(key, used);
		}
		self.host.turn_took(timer.stop());
	}
}

impl Debug for Engine {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("Engine")
			.field("app", &self.app)
			.field("attachment", &self.attachment)
			.finish_non_exhaustive()
	}
}

/// Times a turn, from when it is started to when it is stopped, as a section of the system trace. A
/// debug build warns of one that took longer than a frame: the host's events wait that long for the
/// app.
struct TurnTimer {
	started: Instant,
	_section: TraceSection,
}

impl TurnTimer {
	fn start(name: &'static CStr) -> Self {
		Self {
			started: Instant::now(),
			_section: TraceSection::begin(name),
		}
	}

	/// Returns how long the turn took, and ends its section.
	fn stop(self) -> Duration {
		let took = self.started.elapsed();
		if cfg!(debug_assertions) && took > FRAME {
			log::warn!("a turn took {took:?}, which is longer than a frame");
		}
		took
	}
}
