package io.github.namecallfilter.gpui

import kotlin.math.min

/**
 * Where a list is to be laid out next: where the app last asked for, as each splice since moved it,
 * until the list has been there or is scrolled, and otherwise at its start if it is there, or
 * wherever it is.
 */
internal class ListTarget {
	/**
	 * Where the last `ListScrollTo` or `ListReveal` op asked for, as each splice since moved it, until
	 * the list is laid out there with the node of that row, is scrolled or is asked for its start: a
	 * blank is not as long as the row, so the list is not where it was asked to be until the node has
	 * come.
	 */
	private var asked: Asked? = null

	/**
	 * Whether the list was last laid out at its start, or is to be laid out there as a
	 * `ListScrollToStart` op asked: with its first row at its top or, if it is aligned to its bottom,
	 * its last row at its bottom, or with no rows.
	 */
	var atStart = true

	/** Whether the list is yet to be where the app last asked for, and has not been scrolled since. */
	val asking: Boolean get() = asked != null

	/**
	 * Moves where a `ListScrollTo` or `ListReveal` op asked the list to be as that op says, for a
	 * splice of [removed] rows from [start] on and [inserted] rows in their place: to the top of
	 * [start] if the splice removes the row, and with the row otherwise, as `ScrollTop::after` in the
	 * engine's `elements/list.rs` does.
	 */
	fun splice(start: Int, removed: Int, inserted: Int) {
		val asked = asked ?: return
		if (asked.row < start) return
		val gone = asked.row - start < removed
		val row = if (gone) start else asked.row - removed + inserted
		this.asked = when (asked) {
			is Row -> Row(row, if (gone) 0 else asked.offset)
			is Reveal -> asked.copy(row = row)
		}
	}

	/**
	 * Moves where a `ListScrollTo` or `ListReveal` op asked the list to be as a `ListMove` op of the
	 * row at [from] to [to] says: as a [splice] that removes the row at [from] and then one that
	 * inserts a row at [to] would.
	 */
	fun moveRow(from: Int, to: Int) {
		splice(from, 1, 0)
		splice(to, 0, 1)
	}

	/**
	 * Runs a `ListScrollTo` op: the list is to be laid out with the top of [row] [offset] pixels above
	 * its own, or at its end if [row] is the number of its rows.
	 */
	fun scrollTo(row: Int, offset: Int) {
		asked = Row(row, offset)
	}

	/**
	 * Runs a `ListReveal` op: the list is to be laid out with [row], or its last row if [row] is past
	 * it, in full sight, where it is if it is in full sight already and otherwise at the place [at], a
	 * `Wire.RevealAt`, along the list.
	 */
	fun reveal(row: Int, at: Int) {
		asked = Reveal(row, at, moving = false)
	}

	/** Has the row that the list is to reveal laid out at [at], a `Wire.RevealAt` other than `NEAREST`, from here on. */
	fun move(at: Int) {
		asked = (asked as? Reveal)?.copy(at = at, moving = true)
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
	fun next(count: Int): Place? = when (val asked = asked) {
		is Row -> if (asked.row < count) asked else End
		is Reveal -> asked.copy(row = min(asked.row, count - 1)).takeIf { count > 0 }
		null -> null
	} ?: Start.takeIf { atStart }

	sealed interface Place

	/** Where the app asked for a list to be, at a row of it, which a splice moves. */
	sealed interface Asked : Place {
		val row: Int
	}

	/** With the top of [row] [offset] pixels above the top of the list. */
	data class Row(override val row: Int, val offset: Int) : Asked

	/**
	 * With [row] in full sight: at [at], a `Wire.RevealAt`, along the list if it is [moving], and
	 * otherwise where it is if it is in full sight there.
	 */
	data class Reveal(override val row: Int, val at: Int, val moving: Boolean) : Asked

	/** With its last row at its bottom. */
	data object End : Place

	/** At its start. */
	data object Start : Place
}
