package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.os.Bundle
import android.util.SparseArray
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The view of a list. Android scrolls it and decides which rows it shows. It asks the app for a
 * node for each of those rows and some around them, shows a blank for a row until its node comes,
 * and tells the app of each node it lets go of and of where it is scrolled to.
 *
 * It keeps the node of a row for as long as it wants the row or shows the node's view.
 */
internal class ListView(context: Context, override val node: Int, private val host: GpuiView) :
	RecyclerView(context),
	InteractiveView {
	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	// Android's list tells accessibility services of itself, so it is given no [NodeAccessibility]
	// delegate, and a click that a service makes on it is reported as one here.
	override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean =
		host.accessibilityAction { super.performAccessibilityAction(action, arguments) }

	/** What the last `ListSplice`, `ListScrollTo` or `ListScrollToStart` op gave the list. */
	private var version = 0
	private var count = 0

	/** The view of the node of each row that has one, by the index of the row. */
	private var rows = SparseArray<View>()

	/** The rows last asked for, as each splice since left them. */
	private var wantedStart = 0
	private var wantedEnd = 0

	/**
	 * Whether the list was last laid out at its start, or is to be laid out there as a
	 * `ListScrollToStart` op asked: with its first row at its top or, if it is aligned to its bottom,
	 * its last row at its bottom, or with no rows.
	 */
	private var atStart = true

	/**
	 * What the app was last told of where the list is: as of which version, the rows in sight, and
	 * how far in pixels the top of the first of them is above the top of the list.
	 */
	private var toldVersion = 0
	private var toldFirst = 0
	private var toldEnd = 0
	private var toldOffset = 0
	private var toldAtStart = true

	/**
	 * Where the last `ListScrollTo` op asked for, as each splice since moved it, until the list is
	 * laid out there with the node of that row, is scrolled or is asked for its start: a blank is not
	 * as high as the row, so the list is not where it was asked to be until the node has come.
	 */
	private var asked: Asked? = null

	/** The height of the blank that was last shown for a row without a node, or would be. */
	private var blank = (BLANK_HEIGHT_DP * resources.displayMetrics.density).toInt()

	private val rowLayout = object : LinearLayoutManager(context) {
		override fun onLayoutChildren(recycler: Recycler, state: State) {
			place()
			super.onLayoutChildren(recycler, state)
		}

		override fun onLayoutCompleted(state: State) {
			super.onLayoutCompleted(state)
			val row = min(asked?.row ?: return, count - 1)
			if (row < 0 || rows[row] != null) asked = null
		}
	}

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
	 * Lays the rows out from the end that [alignment], a `Wire.ListAlignment`, names. A list starts
	 * at its first row, or at its last if it is aligned to its bottom.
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
	 *
	 * Where a `ListScrollTo` op asked the list to be moves as that op says: to the top of [start] if
	 * the splice removes the row, and with the row otherwise, as `ScrollTop::after` in the engine's
	 * `elements/list.rs` does.
	 */
	fun splice(version: Int, start: Int, removed: Int, inserted: Int) {
		this.version = version
		count += inserted - removed
		asked = asked?.let {
			when {
				it.row < start -> it
				it.row - start < removed -> Asked(start, 0)
				else -> Asked(it.row - removed + inserted, it.offset)
			}
		}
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
	}

	/**
	 * Runs a `ListScrollTo` op, which gives the list [version]: the list is laid out from here on
	 * with the top of [row] [offset] dp above its own, or as near that as its rows go, and at its end
	 * if [row] is the number of its rows, until it has been with the node of that row or is scrolled.
	 */
	fun scrollTo(version: Int, row: Int, offset: Float) {
		this.version = version
		stopScroll()
		asked = Asked(row, (offset * resources.displayMetrics.density).roundToInt())
	}

	/**
	 * Runs a `ListScrollToStart` op, which gives the list [version]: the list is laid out at its
	 * start from here on, until it is scrolled or asked to scroll elsewhere.
	 */
	fun scrollToStart(version: Int) {
		this.version = version
		stopScroll()
		asked = null
		atStart = true
	}

	/**
	 * Says where the list is laid out next: where it was asked to be or, if it has been there or has
	 * been scrolled since, where it is. A list at its start stays there, so a row that comes before
	 * its first, or after its last if it is aligned to its bottom, comes in sight. Any other list
	 * keeps where it is the first row in sight that shows its node, or the first in sight if none
	 * does: a blank that gets its node, and the height of it, then moves no row that was shown.
	 * `LinearLayoutManager` on its own keeps the first row in sight where it is, or the last if it
	 * lays its rows out from the end, blank or not.
	 */
	private fun place() {
		asked?.let {
			if (it.row < count) {
				rowLayout.scrollToPositionWithOffset(it.row, -it.offset)
			} else if (count > 0) {
				rowLayout.scrollToPosition(count - 1)
			}
			return
		}
		if (atStart) {
			if (count > 0) rowLayout.scrollToPosition(if (rowLayout.stackFromEnd) count - 1 else 0)
			return
		}
		var held: View? = null
		for (index in 0 until rowLayout.childCount) {
			val slot = rowLayout.getChildAt(index) as RowView
			if (slot.bottom <= 0 || slot.top >= height) continue
			if (slot.childCount > 0) {
				held = slot
				break
			}
			held = held ?: slot
		}
		held?.let { rowLayout.scrollToPositionWithOffset(rowLayout.getPosition(it), it.top) }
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

	override fun onScrolled(dx: Int, dy: Int) {
		// A layout that changes the rows in sight calls this too, with no distance, and so does one
		// that a splice or a `ListScrollTo` op makes.
		if (dy != 0) asked = null
		rowsMoved()
		host.scrolled(node, dx, dy)
	}

	private fun rowsMoved() {
		val top = rowLayout.findFirstVisibleItemPosition()
		val first = if (top == NO_POSITION) 0 else top
		val end = if (top == NO_POSITION) 0 else rowLayout.findLastVisibleItemPosition() + 1
		askForRows(first, end)
		tellOfScroll(first, end)
	}

	/**
	 * Asks the app for the rows from [first] up to [end], which the list shows, and as many again on
	 * either side, if those are other rows than it last asked for, and lets go of the nodes of the
	 * other rows that no view shows.
	 */
	private fun askForRows(first: Int, end: Int) {
		val around = end - first
		val start = max(first - around, 0)
		val past = min(end + around, count)
		if (start == wantedStart && past == wantedEnd) return
		wantedStart = start
		wantedEnd = past
		// The app is told which rows the list wants before it is told of the nodes the list lets
		// go of: it gives another node to a row that it still takes the list to want.
		Bridge.nativeListRange(node, version, start, past)
		for (index in rows.size() - 1 downTo 0) {
			val row = rows.valueAt(index)
			if (!wants(rows.keyAt(index)) && row.parent == null) {
				rows.removeAt(index)
				release(row)
			}
		}
	}

	/**
	 * Tells the app that the list shows the rows from [first] up to [end], how far it is scrolled
	 * into the first of them and whether it is at its start, if any of that is other than it was
	 * last told or the list has been spliced or asked to scroll since: the app only reckons where
	 * a splice leaves the list, and takes the list to be where it asked for. A list that is yet to be
	 * there, and has not been scrolled since it was asked, tells nothing.
	 */
	private fun tellOfScroll(first: Int, end: Int) {
		val edge = rowLayout.findViewByPosition(if (rowLayout.stackFromEnd) count - 1 else 0)
		atStart = when {
			edge == null -> count == 0
			rowLayout.stackFromEnd -> edge.bottom <= height
			else -> edge.top >= 0
		}
		if (asked != null) return
		val offset = rowLayout.findViewByPosition(first)?.let { -it.top } ?: 0
		if (version == toldVersion && first == toldFirst && end == toldEnd && offset == toldOffset && atStart == toldAtStart) {
			return
		}
		toldVersion = version
		toldFirst = first
		toldEnd = end
		toldOffset = offset
		toldAtStart = atStart
		Bridge.nativeListScroll(node, version, first, end, offset / resources.displayMetrics.density, atStart)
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

	/** A row, and how far in pixels the top of it is to be above the top of the list. */
	private class Asked(val row: Int, val offset: Int)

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

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
		drawShadows(canvas, child)
		return super.drawChild(canvas, child, drawingTime)
	}
}
