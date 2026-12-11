package io.github.namecallfilter.gpui

import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.max
import kotlin.math.min

/**
 * Where the row at [row] goes as the row at [from] moves to [to] and the rows between them one place toward [from], as a
 * `ListMove` op moves them.
 */
internal fun movedRow(row: Int, from: Int, to: Int): Int = when (row) {
	from -> to
	in from + 1..to -> row - 1
	in to until from -> row + 1
	else -> row
}

/**
 * A drag of a row that the app has yet to answer: the row at [from] of the list as of [version], which the drag has left
 * at [to]. The list shows the rows where the drag leaves them, and the app has them where they were.
 */
internal class Drag(val version: Int, val from: Int, var to: Int) {
	/** Where the list shows the row at [row] of the app's. */
	fun shown(row: Int) = movedRow(row, from, to)

	/** Where the app has the row that the list shows at [row]. */
	fun ofApp(row: Int) = movedRow(row, to, from)

	/**
	 * The start of the rows from [start] up to [end], with the rows between [from] and [to] if any of those are among
	 * them: the list and the app have the same rows there, in other places.
	 */
	fun coverStart(start: Int, end: Int) = if (overlaps(start, end)) min(start, min(from, to)) else start

	/** The end of the rows that [coverStart] starts. */
	fun coverEnd(start: Int, end: Int) = if (overlaps(start, end)) max(end, max(from, to) + 1) else end

	private fun overlaps(start: Int, end: Int) = start <= max(from, to) && end > min(from, to)

	/** Whether a `ListMove` op of [from] to [to] that gives the list [version] is the app's answer to this drag. */
	fun answeredBy(version: Int, from: Int, to: Int) = version == this.version + 1 && from == this.from && to == this.to
}

/**
 * Lets the user drag the rows of [list] to reorder it while it is [reorderable]: a row that is pressed and held lifts
 * and follows the finger, on Android's UI thread, and the rows it passes make way. When the user lets go of the row
 * away from where it was, [report] tells the app, which answers with a `ListMove` op of the same row at the next
 * version. Until then the list shows the row where the user left it, and no other row can be dragged. Any other op that
 * gives the list a version [undoes][undo] the drag first, as the app does not take a drag of a list that it has other
 * changes of to tell it of.
 */
internal class ListReorder(private val list: ListView, private val report: (version: Int, from: Int, to: Int) -> Unit) {
	/** The drag that the app has yet to answer, which the list shows. */
	var drag: Drag? = null
		private set

	/** The slot of the row that is lifted and follows the finger, if one is. */
	private var lifted: RecyclerView.ViewHolder? = null

	/** Whether a row is lifted and follows the finger. */
	val dragging get() = lifted != null

	/** The helper that drags the rows while the list is reorderable. */
	private var helper: ItemTouchHelper? = null

	private val callback = object : ItemTouchHelper.Callback() {
		override fun getMovementFlags(list: RecyclerView, slot: RecyclerView.ViewHolder): Int {
			val directions = if (drag != null && !dragging) 0 else this@ListReorder.list.dragDirections(slot)
			return makeMovementFlags(directions, 0)
		}

		override fun canDropOver(list: RecyclerView, slot: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) =
			this@ListReorder.list.dropsOver(slot.bindingAdapterPosition, target)

		override fun onMove(list: RecyclerView, slot: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
			val from = slot.bindingAdapterPosition
			val to = target.bindingAdapterPosition
			if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION) return false
			this@ListReorder.list.moveRows(from, to)
			drag = drag?.also { it.to = to } ?: Drag(this@ListReorder.list.version, from, to)
			return true
		}

		override fun onSwiped(slot: RecyclerView.ViewHolder, direction: Int) {}

		override fun onSelectedChanged(slot: RecyclerView.ViewHolder?, actionState: Int) {
			super.onSelectedChanged(slot, actionState)
			when {
				actionState == ItemTouchHelper.ACTION_STATE_DRAG -> lifted = slot
				actionState == ItemTouchHelper.ACTION_STATE_IDLE && dragging -> dropped()
			}
		}
	}

	private fun dropped() {
		lifted = null
		val drag = drag ?: return
		if (drag.from == drag.to) {
			this.drag = null
		} else {
			report(drag.version, drag.from, drag.to)
		}
	}

	/** Lets the user drag the rows of the list if [reorderable], and otherwise undoes the drag the app has yet to answer. */
	fun reorderable(reorderable: Boolean) {
		if (reorderable == (helper != null)) return
		if (reorderable) {
			helper = ItemTouchHelper(callback).also { it.attachToRecyclerView(list) }
			return
		}
		// A detached helper lets go of a row under the finger without putting it back down, and would drag it again
		// if attached again, so the next one is a new helper.
		helper?.attachToRecyclerView(null)
		helper = null
		lifted?.let { ItemTouchHelper.Callback.getDefaultUIUtil().clearView(it.itemView) }
		lifted = null
		undo()
	}

	/** Whether a `ListMove` op of [from] to [to] that gives the list [version] answers the drag, which the list then shows already. */
	fun answered(version: Int, from: Int, to: Int): Boolean {
		if (drag?.answeredBy(version, from, to) != true) return false
		drag = null
		return true
	}

	/** Puts back the rows that the drag the app has yet to answer moved, if there is one. A row that is lifted stays so. */
	fun undo() {
		val drag = drag ?: return
		this.drag = null
		list.moveRows(drag.to, drag.from)
	}
}
