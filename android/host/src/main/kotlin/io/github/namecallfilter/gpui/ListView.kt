package io.github.namecallfilter.gpui

import android.content.Context
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.max
import kotlin.math.min

/**
 * The view of a list. Android scrolls it and decides which rows it shows. It asks the app for a
 * node for each of those rows and some around them, shows a blank for a row until its node comes,
 * and tells the app of each node it lets go of.
 *
 * It keeps the node of a row for as long as it wants the row or shows the node's view.
 */
internal class ListView(context: Context, override val node: Int, private val host: GpuiView) :
	RecyclerView(context),
	InteractiveView {
	override var pointerEvents = Wire.PointerEvents.NONE

	/** What the last `ListSplice` op gave the list. */
	private var version = 0
	private var count = 0

	/** The view of the node of each row that has one, by the index of the row. */
	private var rows = SparseArray<View>()

	/** The rows last asked for, as each splice since left them. */
	private var wantedStart = 0
	private var wantedEnd = 0

	/** Whether the list was last laid out with the bottom of its last row in sight, or with no rows. */
	private var atEnd = true

	/** The height of the blank that was last shown for a row without a node, or would be. */
	private var blank = (BLANK_HEIGHT_DP * resources.displayMetrics.density).toInt()

	private val rowLayout = LinearLayoutManager(context)

	private val slots = object : Adapter<Slot>() {
		override fun getItemCount(): Int = count

		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Slot {
			val view = RowView(context, this@ListView, host)
			view.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
			return Slot(view)
		}

		override fun onBindViewHolder(slot: Slot, position: Int) {
			val view = slot.itemView as RowView
			val row = rows[position]
			if (view.getChildAt(0) === row) return
			view.removeAllViews()
			if (row != null) view.addView(row)
		}

		override fun onViewRecycled(slot: Slot) {
			val view = slot.itemView as RowView
			val row = view.getChildAt(0) ?: return
			view.removeAllViews()
			val index = rows.indexOfValue(row)
			if (!wants(rows.keyAt(index))) {
				rows.removeAt(index)
				release(row)
			}
		}
	}

	init {
		layoutManager = rowLayout
		adapter = slots
		// An animator keeps the view of a row that has gone in the list to fade it out, and by then
		// the app has deleted the node.
		itemAnimator = null
		// `RecyclerView` keeps a slot that has just left, and one it expects to come, bound to its
		// row and out of the list. Such a slot is not laid out with the rest, so it would come back
		// showing its row as it was laid out last.
		setItemViewCacheSize(0)
		rowLayout.isItemPrefetchEnabled = false
	}

	/**
	 * Lays the rows out from the end that [alignment], a `Wire.ListAlignment`, names. A list that is
	 * aligned to its bottom starts at its last row and, while it is there, stays there as rows come.
	 */
	fun align(alignment: Int) {
		rowLayout.stackFromEnd = alignment == Wire.ListAlignment.BOTTOM
	}

	/**
	 * Runs a `ListSplice` op: [removed] rows from [start] on go, with the nodes that showed them, and
	 * [inserted] rows without a node take their place.
	 *
	 * Of the rows the list asked for, it still wants those before [start]. If the splice starts among
	 * them or right after them, it wants as many of the new rows as it wanted rows too, and the app
	 * gives it their nodes in the batch of the splice. The app makes the same of what the list asked
	 * for: `wanted_after` in the engine's `tree/list.rs`.
	 */
	fun splice(version: Int, start: Int, removed: Int, inserted: Int) {
		this.version = version
		count += inserted - removed
		val new = if (start in wantedStart..wantedEnd) min(inserted, wantedEnd - wantedStart) else 0
		wantedEnd = min(wantedEnd, start) + new
		wantedStart = min(wantedStart, wantedEnd)
		val kept = SparseArray<View>(rows.size())
		for (index in 0 until rows.size()) {
			val row = rows.keyAt(index)
			if (row < start) {
				kept.append(row, rows.valueAt(index))
			} else if (row >= start + removed) {
				kept.append(row - removed + inserted, rows.valueAt(index))
			} else {
				detach(rows.valueAt(index))
			}
		}
		rows = kept
		slots.notifyItemRangeRemoved(start, removed)
		slots.notifyItemRangeInserted(start, inserted)
		// `LinearLayoutManager` keeps the rows in sight where they are, so a row that comes after
		// the last comes below the list's bottom edge.
		if (rowLayout.stackFromEnd && atEnd && count > 0) scrollToPosition(count - 1)
	}

	/**
	 * Takes [row], the view of the node that a `ListRows` op gives the row at [index]. A node for a
	 * row that the list no longer wants is let go of at once, unless it takes the place of one that
	 * the list has kept.
	 */
	fun giveRow(index: Int, row: View) {
		val had = rows[index]
		if (had == null && !wants(index)) {
			release(row)
			return
		}
		had?.let(::detach)
		rows.put(index, row)
		slots.notifyItemChanged(index)
	}

	/**
	 * Gives the list its frame, and lays out again each row it shows: what a row shows changes with
	 * a batch, and nothing in the row asks for a layout then.
	 */
	fun layoutRows(left: Int, top: Int, width: Int, height: Int) {
		forceLayout()
		for (index in 0 until childCount) getChildAt(index).forceLayout()
		measure(
			MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
			MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
		)
		layout(left, top, left + width, top + height)
	}

	/** The height of a blank: that of the rows the list shows, on average. */
	fun blankHeight(): Int {
		var shown = 0
		var height = 0
		for (index in 0 until childCount) {
			val slot = getChildAt(index) as RowView
			if (slot.childCount > 0) {
				shown++
				height += slot.measuredHeight
			}
		}
		// A list of blanks of no height would show every row it has at once.
		if (shown > 0) blank = max(height / shown, 1)
		return blank
	}

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		super.onLayout(changed, left, top, right, bottom)
		rowsMoved()
	}

	override fun onScrolled(dx: Int, dy: Int) = rowsMoved()

	private fun rowsMoved() {
		val last = rowLayout.findViewByPosition(count - 1)
		atEnd = if (last == null) count == 0 else last.bottom <= height
		askForRows()
	}

	/**
	 * Asks the app for the rows that the list shows and as many again on either side, if those are
	 * other rows than it last asked for, and lets go of the nodes of the other rows that no view
	 * shows.
	 */
	private fun askForRows() {
		var start = 0
		var end = 0
		val first = rowLayout.findFirstVisibleItemPosition()
		if (first != NO_POSITION) {
			val last = rowLayout.findLastVisibleItemPosition()
			val around = last - first + 1
			start = max(first - around, 0)
			end = last + 1 + min(around, count - last - 1)
		}
		if (start == wantedStart && end == wantedEnd) return
		wantedStart = start
		wantedEnd = end
		// The app is told which rows the list wants before it is told of the nodes the list lets
		// go of: it gives another node to a row that it still takes the list to want.
		Bridge.nativeListRange(node, version, start, end)
		for (index in rows.size() - 1 downTo 0) {
			val row = rows.valueAt(index)
			if (!wants(rows.keyAt(index)) && row.parent == null) {
				rows.removeAt(index)
				release(row)
			}
		}
	}

	private fun wants(index: Int): Boolean = index >= wantedStart && index < wantedEnd

	private fun release(row: View) = Bridge.nativeRowReleased(node, (row as NodeView).node)

	/**
	 * Takes [row], which no longer shows a row of the list, out of the slot that shows it. The slot
	 * is bound again only when the list is next laid out, and until then a touch would reach a view
	 * whose node the app may have deleted.
	 */
	private fun detach(row: View) {
		(row.parent as ViewGroup?)?.removeView(row)
	}

	private class Slot(view: RowView) : ViewHolder(view)

	private companion object {
		const val BLANK_HEIGHT_DP = 48
	}
}

/** What a list shows for one row: the view of the row's node or, until the app gives one, a blank. */
internal class RowView(context: Context, private val list: ListView, private val host: GpuiView) : ViewGroup(context) {
	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val width = MeasureSpec.getSize(widthMeasureSpec)
		val row = getChildAt(0)
		val height = if (row == null) list.blankHeight() else host.layoutRow((row as NodeView).node, width)
		setMeasuredDimension(width, height)
	}

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		getChildAt(0)?.let { host.place(it) }
	}
}
