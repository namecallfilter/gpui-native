// Adapted from gpui 0.2.2, `src/app/context.rs`.

use std::fmt::{self, Debug, Formatter};
use std::marker::PhantomData;
use std::ops::{Deref, DerefMut};

use crate::{App, AppContext, Entity, EntityId, WeakEntity, Window};

/// The app context, with specialized behavior for the given entity.
pub struct Context<'app, T> {
	app: &'app mut App,
	entity_id: EntityId,
	entity_type: PhantomData<fn(T) -> T>,
}

impl<T> Deref for Context<'_, T> {
	type Target = App;

	fn deref(&self) -> &Self::Target {
		self.app
	}
}

impl<T> DerefMut for Context<'_, T> {
	fn deref_mut(&mut self) -> &mut Self::Target {
		self.app
	}
}

impl<'app, T: 'static> Context<'app, T> {
	pub(crate) fn new_context(app: &'app mut App, entity_id: EntityId) -> Self {
		Self {
			app,
			entity_id,
			entity_type: PhantomData,
		}
	}

	/// The entity id of the entity backing this context.
	#[must_use]
	pub fn entity_id(&self) -> EntityId {
		self.entity_id
	}

	/// Returns a handle to the entity belonging to this context.
	///
	/// # Panics
	///
	/// Panics if the entity was released, which cannot happen while a context for it exists.
	#[must_use]
	pub fn entity(&self) -> Entity<T> {
		self.weak_entity()
			.upgrade()
			.expect("The entity must be alive if we have a entity context")
	}

	/// Returns a weak handle to the entity belonging to this context.
	#[must_use]
	pub fn weak_entity(&self) -> WeakEntity<T> {
		self.app.entities.weak(self.entity_id)
	}

	/// Tell GPUI that this entity has changed and observers of it should be notified.
	///
	/// The window is rendered again at the end of the turn. As in GPUI, a call made while the
	/// window is rendering does not schedule another render.
	pub fn notify(&mut self) {
		self.app.invalidate_window();
	}

	/// Convenience method for accessing view state in an event callback.
	///
	/// Many GPUI callbacks take the form of `Fn(&E, &mut Window, &mut App)`,
	/// but it's often useful to be able to access view state in these
	/// callbacks. This method provides a convenient way to do so.
	///
	/// The callback does nothing once the entity is released.
	pub fn listener<E: ?Sized>(
		&self, f: impl Fn(&mut T, &E, &mut Window, &mut Context<T>) + 'static,
	) -> impl Fn(&E, &mut Window, &mut App) + 'static {
		let view = self.weak_entity();
		move |e: &E, window: &mut Window, cx: &mut App| {
			if let Some(view) = view.upgrade() {
				view.update(cx, |view, cx| f(view, e, window, cx));
			}
		}
	}
}

impl<T> AppContext for Context<'_, T> {
	type Result<U> = U;

	fn new<U: 'static>(&mut self, build_entity: impl FnOnce(&mut Context<U>) -> U) -> Entity<U> {
		self.app.new(build_entity)
	}

	fn update_entity<U: 'static, R>(
		&mut self, handle: &Entity<U>, update: impl FnOnce(&mut U, &mut Context<U>) -> R,
	) -> R {
		self.app.update_entity(handle, update)
	}

	fn read_entity<U: 'static, R>(
		&self, handle: &Entity<U>, read: impl FnOnce(&U, &App) -> R,
	) -> R {
		self.app.read_entity(handle, read)
	}
}

impl<T> Debug for Context<'_, T> {
	fn fmt(&self, f: &mut Formatter<'_>) -> fmt::Result {
		f.debug_struct("Context")
			.field("entity_id", &self.entity_id)
			.finish_non_exhaustive()
	}
}
