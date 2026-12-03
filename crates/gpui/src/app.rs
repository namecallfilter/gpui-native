// `AppContext` and the signature of `App::open_window` are adapted from gpui 0.2.2, `src/gpui.rs`
// and `src/app.rs`. The rest is written for this engine.

mod attachment;
mod context;
mod entity_map;

use std::fmt::{self, Debug, Formatter};
use std::mem;
use std::rc::Rc;

use anyhow::bail;
use attachment::Attachment;
pub(crate) use attachment::Base;
pub use context::Context;
use entity_map::EntityMap;
pub use entity_map::{AnyEntity, AnyWeakEntity, Entity, EntityId, WeakEntity};

use crate::native::{Host, HostEvent};
use crate::window::Presentation;
use crate::{ClickEvent, ClickListener, Render, Window, WindowHandle, WindowOptions};

/// The context trait, allows the different contexts in GPUI to be used
/// interchangeably for certain operations.
pub trait AppContext {
	/// The result type for this context, used for async contexts that
	/// can't hold a direct reference to the application context.
	type Result<T>;

	/// Create a new entity in the app context.
	#[expect(
		clippy::wrong_self_convention,
		reason = "`App::new` is an ubiquitous function for creating entities"
	)]
	fn new<T: 'static>(
		&mut self, build_entity: impl FnOnce(&mut Context<T>) -> T,
	) -> Self::Result<Entity<T>>;

	/// Update a entity in the app context.
	fn update_entity<T, R>(
		&mut self, handle: &Entity<T>, update: impl FnOnce(&mut T, &mut Context<T>) -> R,
	) -> Self::Result<R>
	where
		T: 'static;

	/// Read a entity from the app context.
	fn read_entity<T, R>(
		&self, handle: &Entity<T>, read: impl FnOnce(&T, &App) -> R,
	) -> Self::Result<R>
	where
		T: 'static;
}

/// Contains the state of the full application, and passed as a reference to a variety of
/// callbacks.
///
/// It lives on the app's thread and cannot be sent to another:
///
/// ```compile_fail,E0277
/// fn assert_send<T: Send>() {}
/// assert_send::<gpui::App>();
/// ```
pub struct App {
	entities: EntityMap,
	window: WindowSlot,
	/// Whether the window has to be rendered again. It is here and not in the window so that a
	/// `notify` reaches it while the window is with an event listener.
	pub(crate) window_invalidated: bool,
	host: Box<dyn Host>,
	/// The host that is shown the window, if one is attached.
	attachment: Option<Attachment>,
	/// Whether the event being dispatched goes on to the listeners of the next element out.
	propagate_event: bool,
}

enum WindowSlot {
	/// `open_window` has not been called.
	Closed,
	Open(Box<Presentation>),
	/// The window is with the code that is building its root view, rendering it or handling one
	/// of its events.
	Leased,
}

impl App {
	pub(crate) fn new_app(host: Box<dyn Host>) -> Self {
		Self {
			entities: EntityMap::new(),
			window: WindowSlot::Closed,
			window_invalidated: false,
			host,
			attachment: None,
			propagate_event: true,
		}
	}

	/// Opens the app's window with the root view returned by the given function.
	/// The function is invoked with a `Window`, which can be used to interact with window-specific
	/// functionality.
	///
	/// The window is the one the host shows the app in, so an app has only one.
	///
	/// # Errors
	///
	/// Fails if the app already has its window.
	pub fn open_window<V: Render>(
		&mut self,
		#[expect(
			clippy::needless_pass_by_value,
			reason = "GPUI's signature, and the options have no fields to consume yet"
		)]
		options: WindowOptions,
		build_root_view: impl FnOnce(&mut Window, &mut App) -> Entity<V>,
	) -> anyhow::Result<WindowHandle<V>> {
		let WindowOptions {} = options;
		if !matches!(self.window, WindowSlot::Closed) {
			bail!("the app already has its window, and the host shows only one");
		}
		// The slot is `Leased` while `build_root_view` runs, so an `open_window` call inside it
		// gets the error above.
		self.window = WindowSlot::Leased;
		let mut window = Window::new();
		let root_view = build_root_view(&mut window, self);
		self.entities.assert_valid_context(&root_view);
		window.set_root(root_view.into());
		self.window = WindowSlot::Open(Box::new(Presentation::new(window)));
		self.window_invalidated = true;
		Ok(WindowHandle::new())
	}

	/// Event handlers propagate events by default. Call this method to stop dispatching to
	/// event handlers higher in the tree. This is the opposite of [`Self::propagate`].
	///
	/// The other listeners of the element whose listener calls this still run.
	pub fn stop_propagation(&mut self) {
		self.propagate_event = false;
	}

	/// Lets the event being dispatched go on to event handlers higher in the tree, which is the
	/// default. This is the opposite of [`Self::stop_propagation`], and cancels a call to it made
	/// for the same event.
	pub fn propagate(&mut self) {
		self.propagate_event = true;
	}

	/// Starts a turn with what the host reported. An event from a host that is no longer the one
	/// attached is dropped.
	pub(crate) fn handle_host_event(&mut self, event: HostEvent) {
		match event {
			HostEvent::Attached { attachment } => {
				self.attachment = Some(Attachment::new(attachment));
			}
			HostEvent::Detached { attachment } => {
				self.attachment
					.take_if(|current| current.id() == attachment);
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
			} => {
				let Some(current) = &self.attachment else {
					return;
				};
				if current.id() != attachment {
					return;
				}
				// The click is on a view of the last batch the host applied. While a batch is
				// outstanding that is not the window as it was last rendered, and it is the
				// earlier listeners that the user saw and that run.
				let targets = match (current.shown(seq), &self.window) {
					(Some(shown), _) => shown,
					(None, WindowSlot::Open(presentation)) => presentation.click_targets(),
					(None, WindowSlot::Closed | WindowSlot::Leased) => {
						panic!("the host reported a click on an app that has no views")
					}
				};
				let path = targets.path(node);
				self.dispatch_click(&path);
			}
		}
	}

	/// Runs the listeners of each element on `path`, from the clicked one out, until one of them
	/// stops the click's propagation.
	fn dispatch_click(&mut self, path: &[Rc<[ClickListener]>]) {
		let event = ClickEvent::default();
		self.propagate_event = true;
		self.with_presentation(|presentation, cx| {
			for listeners in path {
				for listener in listeners.iter() {
					listener.call(&event, &mut presentation.window, cx);
				}
				if !cx.propagate_event {
					break;
				}
			}
		});
	}

	/// Ends a turn: sends the host what the turn changed, and releases the entities whose last
	/// handle was dropped.
	pub(crate) fn finish_turn(&mut self) {
		self.commit();
		self.entities.release_dropped();
	}

	/// Renders the window if anything invalidated it and sends the host the batch of what
	/// changed.
	///
	/// With no host attached, or while the host has a batch it has not applied, this does nothing
	/// and the window stays invalidated, so the changes of every turn until then go out as one
	/// batch.
	fn commit(&mut self) {
		let Some((header, base)) = self.attachment.as_ref().and_then(Attachment::next_batch) else {
			return;
		};
		let rendered =
			self.with_presentation(|presentation, cx| presentation.batch(cx, header, base));
		if let Some(rendered) = rendered.flatten() {
			self.host.submit(rendered.batch);
			self.attachment
				.as_mut()
				.expect("only a host event changes the attachment, and none ran since")
				.sent(rendered.shown);
		}
	}

	/// Runs `f` with the window and what the host shows for it, or returns `None` if the app has
	/// not opened its window.
	fn with_presentation<R>(
		&mut self, f: impl FnOnce(&mut Presentation, &mut App) -> R,
	) -> Option<R> {
		// `f` needs `&mut Window` and `&mut App` at once, so the window leaves the app while `f`
		// runs. Meanwhile the slot is `Leased`, and `open_window` returns its error.
		match mem::replace(&mut self.window, WindowSlot::Leased) {
			WindowSlot::Open(mut presentation) => {
				let result = f(&mut presentation, self);
				self.window = WindowSlot::Open(presentation);
				Some(result)
			}
			slot @ (WindowSlot::Closed | WindowSlot::Leased) => {
				self.window = slot;
				None
			}
		}
	}

	/// Runs `update` on the entity with `&mut App` available beside it.
	///
	/// # Panics
	///
	/// Panics if the entity is already being updated.
	#[track_caller]
	pub(crate) fn update_leased<T: 'static, R>(
		&mut self, entity_id: EntityId, update: impl FnOnce(&mut T, &mut Context<T>) -> R,
	) -> R {
		// `update` needs `&mut T` and `&mut App` at once, so the entity leaves the map while it
		// runs. Reading or updating the same entity from inside `update` finds it gone and panics
		// with a message that names its type.
		let mut entity: Box<T> = self.entities.lease(entity_id);
		let result = update(&mut entity, &mut Context::new_context(self, entity_id));
		self.entities.end_lease(entity_id, entity);
		result
	}

	fn invalidate_window(&mut self) {
		self.window_invalidated = true;
	}
}

impl AppContext for App {
	type Result<T> = T;

	/// Builds an entity that is owned by the application.
	///
	/// The given function will be invoked with a [`Context`] and must return an object
	/// representing the entity. An [`Entity`] handle will be returned, which can be used to access
	/// the entity in a context.
	fn new<T: 'static>(&mut self, build_entity: impl FnOnce(&mut Context<T>) -> T) -> Entity<T> {
		let handle = self.entities.reserve();
		let entity = build_entity(&mut Context::new_context(self, handle.entity_id()));
		self.entities.insert(&handle, entity);
		handle
	}

	/// Updates the entity referenced by the given handle. The function is passed a mutable
	/// reference to the entity along with a `Context` for the entity.
	fn update_entity<T: 'static, R>(
		&mut self, handle: &Entity<T>, update: impl FnOnce(&mut T, &mut Context<T>) -> R,
	) -> R {
		self.entities.assert_valid_context(handle);
		self.update_leased(handle.entity_id(), update)
	}

	fn read_entity<T: 'static, R>(
		&self, handle: &Entity<T>, read: impl FnOnce(&T, &App) -> R,
	) -> R {
		read(self.entities.read(handle), self)
	}
}

impl Debug for App {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("App").finish_non_exhaustive()
	}
}
