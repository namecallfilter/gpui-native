// `AppContext`, `App::stop_propagation`, `App::propagate` and the signature of `App::open_window`
// are adapted from gpui 0.2.2, `src/gpui.rs` and `src/app.rs`. The rest is written for this engine.

mod context;
mod entity_map;

use std::fmt::{self, Debug, Formatter};
use std::mem;

use anyhow::bail;
pub use context::Context;
use entity_map::EntityMap;
pub use entity_map::{AnyEntity, AnyWeakEntity, Entity, EntityId, WeakEntity};
use gpui_native_wire::{Header, NodeId};

use crate::click_targets::ClickTargets;
use crate::native::Base;
use crate::window::{Presentation, Rendered};
use crate::{ClickEvent, Render, Window, WindowHandle, WindowOptions};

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
	pub(crate) fn new_app() -> Self {
		Self {
			entities: EntityMap::new(),
			window: WindowSlot::Closed,
			window_invalidated: false,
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

	/// Runs the listeners a click on `node` reaches: the node's own, then those of each element
	/// around it that has any, from the nearest out, until one of them stops the click's
	/// propagation.
	///
	/// `shown` is the click targets of what the host shows, or `None` if it shows the window as it
	/// was last rendered.
	///
	/// # Panics
	///
	/// Panics if `node` has no click listener there, which is a bug in the host: it reports
	/// clicks only on the nodes it was told are clickable.
	pub(crate) fn click(&mut self, node: NodeId, shown: Option<&ClickTargets>) {
		let event = ClickEvent::default();
		self.propagate_event = true;
		self.with_presentation(|presentation, cx| {
			let (window, rendered) = presentation.window_and_click_targets();
			for listeners in shown.unwrap_or(rendered).path(node) {
				for listener in listeners {
					listener.call(&event, window, cx);
				}
				if !cx.propagate_event {
					break;
				}
			}
		})
		.expect("a host has views to click only once the app has opened its window");
	}

	/// Renders the window if anything invalidated it, and returns the batch that takes a host
	/// from `base` to what was rendered. Returns `None` if the host already shows it, or the app
	/// has not opened its window.
	pub(crate) fn render(&mut self, header: Header, base: Base) -> Option<Rendered> {
		self.with_presentation(|presentation, cx| presentation.batch(cx, header, base))
			.flatten()
	}

	/// Releases the entities whose last handle was dropped.
	pub(crate) fn release_dropped_entities(&mut self) {
		self.entities.release_dropped();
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
