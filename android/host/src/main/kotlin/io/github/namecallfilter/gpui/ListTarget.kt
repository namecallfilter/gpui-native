package io.github.namecallfilter.gpui

import kotlin.math.min

/**
 * Where a list is to be laid out next: where the app last asked for, as each splice since moved it,
 * until the list has been there or is scrolled, and otherwise at its start if it is there, or
 * wherever it is.
 */
internal class ListTarget {
	/**
	 * Where the last `ListScrollTo` op asked for, as each splice since moved it, until the list is
	 * laid out there with the node of that row, is scrolled or is asked for its start: a blank is not
	 * as high as the row, so the list is not where it was asked to be until the node has come.
	 */
	private var asked: Row? = null

	/**
	 * Whether the list was last laid out at its start, or is to be laid out there as a
	 * `ListScrollToStart` op asked: with its first row at its top or, if it is aligned to its bottom,
	 * its last row at its bottom, or with no rows.
	 */
	var atStart = true

	/** Whether the list is yet to be where the app last asked for, and has not been scrolled since. */
	val asking: Boolean get() = asked != null

	/**
	 * Moves where a `ListScrollTo` op asked the list to be as that op says, for a splice of [removed]
	 * rows from [start] on and [inserted] rows in their place: to the top of [start] if the splice
	 * removes the row, and with the row otherwise, as `ScrollTop::after` in the engine's
	 * `elements/list.rs` does.
	 */
	fun splice(start: Int, removed: Int, inserted: Int) {
		asked = asked?.let {
			when {
				it.row < start -> it
				it.row - start < removed -> Row(start, 0)
				else -> Row(it.row - removed + inserted, it.offset)
			}
		}
	}

	/**
	 * Runs a `ListScrollTo` op: the list is to be laid out with the top of [row] [offset] pixels above
	 * its own, or at its end if [row] is the number of its rows.
	 */
	fun scrollTo(row: Int, offset: Int) {
		asked = Row(row, offset)
	}

	/** Runs a `ListScrollToStart` op: the list is to be laid out at its start. */
	fun scrollToStart() {
		asked = null
		atStart = true
	}

	/** Drops where the list was asked to be, as the list is scrolled. */
	fun scrolled() {
		asked = null
	}

	/**
	 * Takes the list, of [count] rows, to be where it was asked to be once [hasNode] says the row it
	 * was asked for, or its last row for its end, shows its node.
	 */
	fun laidOut(count: Int, hasNode: (Int) -> Boolean) {
		val row = min(asked?.row ?: return, count - 1)
		if (row < 0 || hasNode(row)) asked = null
	}

	/** Where a list of [count] rows is laid out next, or `null` to keep it where it is. */
	fun next(count: Int): Place? = asked?.let { if (it.row < count) it else End } ?: Start.takeIf { atStart }

	sealed interface Place

	/** With the top of [row] [offset] pixels above the top of the list. */
	data class Row(val row: Int, val offset: Int) : Place

	/** With its last row at its bottom. */
	data object End : Place

	/** At its start. */
	data object Start : Place
}
