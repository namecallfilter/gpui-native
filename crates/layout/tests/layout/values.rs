use gpui_native_layout::{ApplyError, LayoutTree};
use gpui_native_wire::{
	BatchWriter, Binding, MappingBuf, NodeId, Prop, PropChange, PropId, StopsBuf, ValueId,
	ValueSource,
};

use crate::support::{apply, set, try_apply, two_children};

fn fade() -> MappingBuf {
	let mut stops = StopsBuf::new(0., Prop::Opacity(0.));
	stops.push(1., Prop::Opacity(1.));
	MappingBuf::Stops(stops)
}

/// Binds the opacity of `node` to `value`.
fn bind(writer: &mut BatchWriter, node: u32, value: u32) {
	let fade = fade();
	writer.set_props(NodeId(node), [PropChange::Bind(Binding {
		value: ValueId(value),
		mapping: fade.as_mapping(),
	})]);
}

/// The tree of [`two_children`] with value 1, which node 1's opacity is bound to.
fn bound() -> LayoutTree {
	let mut tree = two_children();
	apply(&mut tree, |writer| {
		writer.create_value(ValueId(1), 0., ValueSource::Free);
		bind(writer, 1, 1);
	});
	tree
}

#[test]
fn a_value_is_bound_set_and_deleted_once_nothing_is_bound_to_it() {
	let mut tree = bound();
	apply(&mut tree, |writer| {
		writer.set_value(ValueId(1), 0.5);
		writer.observe_value(ValueId(1), true);
		writer.set_props(NodeId(1), [PropChange::Reset(PropId::Opacity)]);
		writer.delete_value(ValueId(1));
	});
	assert_eq!(
		try_apply(&mut tree, |writer| writer.set_value(ValueId(1), 0.)),
		Err(ApplyError::ValueMissing { value: ValueId(1) })
	);
}

#[test]
fn a_value_is_free_to_delete_once_its_node_is_deleted_or_its_prop_set() {
	let mut tree = bound();
	apply(&mut tree, |writer| {
		writer.set_children(NodeId(0), &[NodeId(2)]);
		writer.delete(NodeId(1));
		writer.delete_value(ValueId(1));
	});
	let mut tree = bound();
	apply(&mut tree, |writer| {
		set(writer, 1, [Prop::Opacity(0.5)]);
		writer.delete_value(ValueId(1));
	});
}

#[test]
fn a_value_that_a_prop_is_still_bound_to_is_not_deleted() {
	let mut tree = bound();
	assert_eq!(
		try_apply(&mut tree, |writer| {
			writer.create_value(ValueId(2), 0., ValueSource::Free);
			// The binding to value 1 is replaced, and another prop is bound to it.
			bind(writer, 1, 2);
			writer.set_props(NodeId(2), [PropChange::Bind(Binding {
				value: ValueId(1),
				mapping: MappingBuf::HiddenAt(1.).as_mapping(),
			})]);
			writer.delete_value(ValueId(1));
		}),
		Err(ApplyError::ValueDeletedInUse { value: ValueId(1) })
	);
}

#[test]
fn a_batch_that_names_a_value_wrongly_is_refused() {
	let missing = Err(ApplyError::ValueMissing { value: ValueId(2) });
	assert_eq!(
		try_apply(&mut bound(), |writer| bind(writer, 2, 2)),
		missing
	);
	assert_eq!(
		try_apply(&mut bound(), |writer| writer
			.observe_value(ValueId(2), true)),
		missing
	);
	assert_eq!(
		try_apply(&mut bound(), |writer| writer.delete_value(ValueId(2))),
		missing
	);
	assert_eq!(
		try_apply(&mut bound(), |writer| {
			writer.create_value(ValueId(1), 0., ValueSource::Free);
		}),
		Err(ApplyError::ValueReused { value: ValueId(1) }),
		"an id is not used for a second value"
	);
	let mut tree = bound();
	apply(&mut tree, |writer| {
		writer.set_props(NodeId(1), [PropChange::Reset(PropId::Opacity)]);
		writer.delete_value(ValueId(1));
	});
	assert_eq!(
		try_apply(&mut tree, |writer| {
			writer.create_value(ValueId(1), 0., ValueSource::Free);
		}),
		Err(ApplyError::ValueReused { value: ValueId(1) }),
		"not even once the first is deleted"
	);
}
