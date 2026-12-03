use crate::{AnyElement, AnyEntity, App, Entity, EntityId, IntoElement, Render, Window};

/// A dynamically-typed handle to a view, which can be rendered without knowing its type.
#[derive(Debug)]
pub(crate) struct AnyView {
	entity: AnyEntity,
	render: fn(EntityId, &mut Window, &mut App) -> AnyElement,
}

impl AnyView {
	/// Returns the function that renders this view.
	///
	/// It does not borrow the view, so it can be passed the window that owns the view.
	pub(crate) fn renderer(&self) -> impl FnOnce(&mut Window, &mut App) -> AnyElement + use<> {
		let (render, entity_id) = (self.render, self.entity.entity_id());
		move |window, cx| render(entity_id, window, cx)
	}
}

impl<V: Render> From<Entity<V>> for AnyView {
	fn from(entity: Entity<V>) -> Self {
		Self {
			entity: entity.into_any(),
			render: render_view::<V>,
		}
	}
}

fn render_view<V: Render>(entity_id: EntityId, window: &mut Window, cx: &mut App) -> AnyElement {
	cx.update_leased(entity_id, |view: &mut V, cx| {
		view.render(window, cx).into_any_element()
	})
}
