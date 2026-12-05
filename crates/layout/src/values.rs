use std::collections::HashMap;

use gpui_native_wire::{NodeId, PropChange, PropId, ValueId};

use crate::apply_error::ApplyError;

/// The driven values that a host has, and the props of each node that are bound to one.
#[derive(Debug, Default)]
pub(crate) struct Values {
	/// How many props are bound to each value.
	bound: HashMap<ValueId, u32>,
	/// The value created last. Each value is created with a higher id than the one before.
	last: Option<ValueId>,
	/// The props of each node that are bound, with the value each is bound to.
	bindings: HashMap<NodeId, Vec<(PropId, ValueId)>>,
}

impl Values {
	pub(crate) fn create(&mut self, value: ValueId) -> Result<(), ApplyError> {
		if self.last.is_some_and(|last| value <= last) {
			return Err(ApplyError::ValueReused { value });
		}
		self.last = Some(value);
		self.bound.insert(value, 0);
		Ok(())
	}

	pub(crate) fn delete(&mut self, value: ValueId) -> Result<(), ApplyError> {
		match self.bound.remove(&value) {
			None => Err(ApplyError::ValueMissing { value }),
			Some(0) => Ok(()),
			Some(_) => Err(ApplyError::ValueDeletedInUse { value }),
		}
	}

	/// Checks that an op that names `value` names one that exists.
	pub(crate) fn get(&self, value: ValueId) -> Result<(), ApplyError> {
		if self.bound.contains_key(&value) {
			Ok(())
		} else {
			Err(ApplyError::ValueMissing { value })
		}
	}

	/// Records what `change` does to the props of `node` that are bound: a binding binds its prop
	/// to a value that exists, and a set or a reset leaves its prop bound to none.
	pub(crate) fn change(
		&mut self, node: NodeId, change: PropChange<'_>,
	) -> Result<(), ApplyError> {
		let (prop, value) = match change {
			PropChange::Set(prop) => (prop.id(), None),
			PropChange::Reset(prop) => (prop, None),
			PropChange::Bind(binding) => {
				self.get(binding.value)?;
				(binding.prop(), Some(binding.value))
			}
		};
		if value.is_none() && !self.bindings.contains_key(&node) {
			return Ok(());
		}
		let bindings = self.bindings.entry(node).or_default();
		let index = bindings.iter().position(|&(bound, _)| bound == prop);
		let unbound = index.map(|index| bindings.swap_remove(index).1);
		if let Some(value) = value {
			bindings.push((prop, value));
			*self
				.bound
				.get_mut(&value)
				.expect("the binding's value exists") += 1;
		}
		if bindings.is_empty() {
			self.bindings.remove(&node);
		}
		if let Some(unbound) = unbound {
			self.unbind(unbound);
		}
		Ok(())
	}

	/// Records that `node` is deleted, with its props that are bound.
	pub(crate) fn forget(&mut self, node: NodeId) {
		if let Some(bindings) = self.bindings.remove(&node) {
			for (_, value) in bindings {
				self.unbind(value);
			}
		}
	}

	fn unbind(&mut self, value: ValueId) {
		let bound = self.bound.get_mut(&value);
		*bound.expect("a value that a prop is bound to exists") -= 1;
	}
}
