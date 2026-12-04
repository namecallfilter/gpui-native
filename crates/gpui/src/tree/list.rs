use std::ops::Range;

use gpui_native_wire::{BatchWriter, NodeId, Rows};

use crate::element::{RowCount, Splice, row_count};
use crate::elements::Splices;

/// What the tree keeps of a node that is a list.
#[derive(Debug, Default)]
pub(super) struct List {
	/// Counts the batches that spliced the list. A host that asks for rows says which of them
	/// its list is as of.
	version: u32,
	/// The splices of the last of those batches, in the order the host runs them. A host that
	/// has yet to apply that batch tells of the list as it was before them.
	spliced: Vec<Splice>,
	/// How many rows the list has.
	count: u32,
	/// The rows that the host wants: those it last asked for, as each splice since
	/// [left](wanted_after) them.
	pub(super) wanted: Range<u32>,
	/// The nodes of the rows that the host has one for, which are inside the list's node as
	/// children are inside theirs.
	pub(super) rows: Rows,
	/// The splices of the state that the list shows, if it shows one, that are yet to be made of
	/// the list.
	splices: Option<Splices>,
}

impl List {
	/// Records that the host wants the rows `wanted` of the list, which it has as of `version`.
	/// Returns whether they are other rows than it wanted.
	///
	/// Of a list that the last batch splices, a host that has yet to apply that batch wants the
	/// rows that those splices [leave](wanted_after) of the ones it asks for.
	///
	/// # Panics
	///
	/// Panics if the list has fewer rows than the host asks for, which is a bug in the host.
	pub(super) fn want(&mut self, version: u32, wanted: Range<u32>) -> bool {
		let wanted = if version == self.version {
			wanted
		} else {
			let spliced = self.spliced.iter();
			spliced.fold(wanted, |wanted, &splice| wanted_after(&wanted, splice))
		};
		assert!(
			wanted.end <= self.count,
			"the host asked for rows {wanted:?} of a list that has {} rows",
			self.count
		);
		let changed = self.wanted != wanted;
		self.wanted = wanted;
		changed
	}

	/// Whether the state that the list shows was spliced since the list was.
	pub(super) fn has_splices(&self) -> bool {
		let splices = self.splices.as_ref();
		splices.is_some_and(|splices| !splices.is_empty())
	}

	/// Gives the list `id` the rows that `rows` says it has: writes the op of each splice that
	/// brings it there, and adds the nodes of the rows that go to `removed`.
	pub(super) fn splice(
		&mut self, id: NodeId, rows: RowCount, removed: &mut Vec<NodeId>, writer: &mut BatchWriter,
	) {
		let replaces_rows = |splice: &Splice| splice.removed != 0 || splice.inserted != 0;
		let splices = match rows {
			RowCount::Fixed(count) => {
				let count = row_count(count);
				let kept = count.min(self.count);
				let last_rows = Splice {
					start: kept,
					removed: self.count - kept,
					inserted: count - kept,
				};
				Vec::from_iter(replaces_rows(&last_rows).then_some(last_rows))
			}
			RowCount::Tracked(state) => {
				let mut splices = if let Some(splices) = &self.splices {
					splices.take()
				} else {
					self.splices = Some(state.splices());
					vec![Splice {
						start: 0,
						removed: self.count,
						inserted: state.row_count(),
					}]
				};
				splices.retain(replaces_rows);
				splices
			}
		};
		if splices.is_empty() {
			return;
		}
		self.version = self.version.wrapping_add(1);
		for &splice in &splices {
			let Splice {
				start,
				removed: gone,
				inserted,
			} = splice;
			self.count = self.count - gone + inserted;
			self.wanted = wanted_after(&self.wanted, splice);
			removed.extend(self.rows.splice(start, gone, inserted));
			writer.list_splice(id, self.version, start, gone, inserted);
		}
		self.spliced = splices;
	}

	/// Writes the op that gives a host which has none of the list its rows, under the list's new
	/// id. That host has a node for no row, and asks for the rows it shows.
	pub(super) fn snapshot(&mut self, id: NodeId, writer: &mut BatchWriter) {
		self.wanted = 0..0;
		self.rows = Rows::default();
		writer.list_splice(id, self.version, 0, 0, self.count);
	}
}

/// The rows that a host which wanted the rows `wanted` wants once it has run `splice`: those
/// that come before the splice and, if the splice starts among them or right after them, as many
/// of the rows it inserts as there were wanted rows. A list that shows the rows around a splice
/// then has the nodes of the new ones in the batch that splices it, and shows no blank for them.
///
/// `ListView.splice` in the Android host makes the same of the rows it wants.
fn wanted_after(wanted: &Range<u32>, splice: Splice) -> Range<u32> {
	let Splice {
		start, inserted, ..
	} = splice;
	let new = if (wanted.start..=wanted.end).contains(&start) {
		inserted.min(wanted.end - wanted.start)
	} else {
		0
	};
	let end = wanted.end.min(start) + new;
	wanted.start.min(end)..end
}
