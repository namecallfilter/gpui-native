use std::collections::BTreeMap;
use std::collections::btree_map::Entry;

use gpui_native_wire::{BatchSeq, BatchWriter, ValueId};

use crate::native::DrivenValue;
use crate::{App, Entity, WeakEntity};

/// The driven values that a host has, as the batches sent to it left them.
///
/// The host is given a value in the batch that first binds a prop to it or shows a node whose
/// scrolls move it, and keeps it until a batch after the app drops its last handle to the value.
#[derive(Debug, Default)]
pub(crate) struct HostValues {
	values: BTreeMap<ValueId, HostValue>,
}

#[derive(Debug)]
struct HostValue {
	/// Weak, so that the value is deleted from the host once the app has no handle to it.
	value: WeakEntity<DrivenValue>,
	/// How many times the app had set the value when the host was last given its number.
	given: u64,
	/// The batch that last gave the host the value's number.
	given_in: BatchSeq,
	/// Whether the host was last told that the app observes the value.
	observed: bool,
}

/// What a host is to be told of a value it has.
enum Outdated {
	/// The app has dropped the value.
	Dropped,
	/// The app set the value since the host was given its number, to the number of the set that
	/// made `sets` of them, or began or ended observing it, or both.
	Changed {
		set: Option<Set>,
		observed: Option<bool>,
	},
}

struct Set {
	number: f32,
	sets: u64,
}

impl HostValues {
	/// Writes the op that creates each of `values` that the host does not have yet.
	pub(crate) fn create<'a>(
		&mut self, values: impl Iterator<Item = &'a Entity<DrivenValue>>, writer: &mut BatchWriter,
		cx: &App,
	) {
		for value in values {
			if let Entry::Vacant(entry) = self.values.entry(cx.read_untracked(value).id()) {
				entry.insert(HostValue::create(value, writer, cx));
			}
		}
	}

	/// Whether [`write_changes`](Self::write_changes) would write an op.
	pub(crate) fn has_changes(&self, cx: &App) -> bool {
		self.values.values().any(|host| host.outdated(cx).is_some())
	}

	/// Writes the ops that give the host what changed of its values since the last batch: the
	/// numbers the app set, whether the app observes them, and the values the app dropped.
	pub(crate) fn write_changes(&mut self, writer: &mut BatchWriter, cx: &App) {
		let seq = writer.header().seq;
		self.values.retain(|&id, host| match host.outdated(cx) {
			None => true,
			Some(Outdated::Dropped) => {
				writer.delete_value(id);
				false
			}
			Some(Outdated::Changed { set, observed }) => {
				if let Some(Set { number, sets }) = set {
					writer.set_value(id, number);
					host.given = sets;
					host.given_in = seq;
				}
				if let Some(observed) = observed {
					writer.observe_value(id, observed);
					host.observed = observed;
				}
				true
			}
		});
	}

	/// Writes the ops that create every value the host had and the app has not dropped, on a host
	/// that has none of them. They are created unobserved.
	pub(crate) fn snapshot(&mut self, writer: &mut BatchWriter, cx: &App) {
		self.values.retain(|_, host| match host.value.upgrade() {
			Some(value) => {
				*host = HostValue::create(&value, writer, cx);
				true
			}
			None => false,
		});
	}

	/// Tells `value` that the host moved it to `number` when `seq` was the last batch the host
	/// had applied, unless the host no longer has the value or the app has dropped it, or the host
	/// had not applied the app's last set of it then: the app set it since the last batch that gave
	/// the host its number, or that batch came after `seq`.
	pub(crate) fn changed(&self, value: ValueId, number: f32, seq: BatchSeq, cx: &mut App) {
		let Some(host) = self.values.get(&value) else {
			return;
		};
		let Some(value) = host.value.upgrade() else {
			return;
		};
		if seq < host.given_in || cx.read_untracked(&value).sets() != host.given {
			return;
		}
		value.update(cx, |value, cx| value.told(number, cx));
	}
}

impl HostValue {
	/// Writes the op that creates `value` at its number, moved as its source says.
	fn create(value: &Entity<DrivenValue>, writer: &mut BatchWriter, cx: &App) -> Self {
		let state = cx.read_untracked(value);
		writer.create_value(state.id(), state.number(), state.source());
		Self {
			value: value.downgrade(),
			given: state.sets(),
			given_in: writer.header().seq,
			observed: false,
		}
	}

	fn outdated(&self, cx: &App) -> Option<Outdated> {
		let Some(value) = self.value.upgrade() else {
			return Some(Outdated::Dropped);
		};
		let state = cx.read_untracked(&value);
		let set = (state.sets() != self.given).then(|| Set {
			number: state.number(),
			sets: state.sets(),
		});
		let observed = cx.is_observed(value.entity_id());
		let observed = (observed != self.observed).then_some(observed);
		(set.is_some() || observed.is_some()).then_some(Outdated::Changed { set, observed })
	}
}
