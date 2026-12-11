package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.os.Bundle
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.EdgeEffect
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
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
	class InspectionCompanion : NodeInspection<ListView>()

	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false

	init {
		clipChildren = false
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	// `RecyclerView` looks for the next view to focus in its own rows first.
	override fun addFocusables(views: ArrayList<View>, direction: Int, focusableMode: Int) {
		val from = views.size
		super.addFocusables(views, direction, focusableMode)
		host.tabOrder.arrange(views, from, direction)
	}

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun dispatchDraw(canvas: Canvas) = dispatchDrawInBounds(canvas) {
		super.dispatchDraw(it)
		refresh.draw(it)
	}

	// Android's list tells accessibility services of itself, so it is given no [NodeAccessibility]
	// delegate, and a click that a service makes on it is reported as one here.
	override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean =
		host.accessibilityAction { super.performAccessibilityAction(action, arguments) }

	/** What the last `ListSplice`, `ListMove`, `ListScrollTo`, `ListReveal` or `ListScrollToStart` op gave the list. */
	var version = 0
		private set
	private var count = 0

	/** The view of the node of each row that has one, by the index of the row. */
	private var rows = SparseArray<View>()

	/** The rows last asked for, as each splice since left them. */
	private var wantedStart = 0
	private var wantedEnd = 0

	private val target = ListTarget()

	/**
	 * What the app was last told of where the list is: as of which version, the rows in sight, and
	 * how far in pixels the top of the first of them is above the top of the list.
	 */
	private var toldVersion = 0
	private var toldFirst = 0
	private var toldEnd = 0
	private var toldOffset = 0
	private var toldAtStart = true

	/** The length along the list of a blank for a row without a node until the list has laid out a row with its node. */
	private var estimate = 1

	/** The length of the blank that was last shown for a row without a node, or 0 until a row had its node. */
	private var measured = 0

	/** The length along it that the list was last laid out at. */
	private var laidOutLength = 0

	/** Whether the list lays its rows out side by side, from where a line of text starts, and scrolls sideways. */
	var horizontal = false
		private set

	/** How many lanes the list lays its rows out in, side by side across it. */
	private var lanes = 1

	/** Whether the list puts each row in the lane that ends nearest its start, rather than fill a line of its lanes at a time. */
	private var staggered = false

	/** The pull that refreshes the list, and what the list shows at its top while it refreshes. */
	val refresh = ListRefresh(this) { host.pulledToRefresh(node) }

	/** The drag of a row that reorders the list. */
	val reorder = ListReorder(this) { version, from, to -> host.reordered(node, version, from, to) }

	/** The rows that head the list's sections, in ascending order. */
	private var headers = IntArray(0)

	/**
	 * The slot that shows the header of the section of the first row in sight at the start of the list, over the rows,
	 * while the header's own slot is not laid out there or past it. The layout manager lays the rows out without it.
	 */
	private var pinned: RowView? = null

	/** Settles a pager with one row filling it once it is let go of or flung. */
	private val pages = PagerSnapHelper()

	/** Whether the list is a pager, each of whose rows is as long as the list. */
	private var paged = false

	/** The length along the list of each of its rows if it is a pager, which is the list's own. */
	val pageLength: Int? get() = if (!paged) null else if (horizontal) width else height

	/** Gives a vertical list that the user can pull to refresh the edge effect of [refresh] at its top. */
	private val edges = object : EdgeEffectFactory() {
		override fun createEdgeEffect(view: RecyclerView, direction: Int): EdgeEffect =
			if (direction == DIRECTION_TOP && refresh.state.refreshable && !horizontal) {
				refresh.edge
			} else {
				super.createEdgeEffect(view, direction)
			}
	}

	/** Animates the rows while the list is [animated][animate]. */
	private val animator = DefaultItemAnimator().apply {
		// A row whose node comes in place of a blank or of another node shows it at once, and only its slot slides.
		supportsChangeAnimations = false
	}

	/** The views of the rows that `ListMove` ops moved since the list was last laid out, which [keepRowInSight] passes over. */
	private val moved = ArrayList<View>()

	/** Lays the rows out in one lane, from either end: `GridLayoutManager` lays them out only from the start. */
	private val line = object : LinearLayoutManager(context) {
		override fun onLayoutChildren(recycler: Recycler, state: State) = layOut(this, recycler) {
			super.onLayoutChildren(recycler, state)
		}

		// A predictive animation lays the rows out once more before a change, where they were, and [place] and [pin] lay
		// them out where they are to be. Without it, a row that comes into sight fades in, and one that leaves it fades out.
		override fun supportsPredictiveItemAnimations() = false

		override fun onLayoutCompleted(state: State) {
			super.onLayoutCompleted(state)
			laidOut()
		}

		override fun scrollVerticallyBy(dy: Int, recycler: Recycler, state: State) = scroll(this, recycler) {
			super.scrollVerticallyBy(dy, recycler, state)
		}

		override fun onFocusSearchFailed(focused: View, direction: Int, recycler: Recycler, state: State) =
			unpinned(this) { super.onFocusSearchFailed(focused, direction, recycler, state) }

		override fun computeVerticalScrollOffset(state: State) = unpinned(this) { super.computeVerticalScrollOffset(state) }

		override fun computeVerticalScrollExtent(state: State) = unpinned(this) { super.computeVerticalScrollExtent(state) }

		override fun computeVerticalScrollRange(state: State) = unpinned(this) { super.computeVerticalScrollRange(state) }

		override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) = unpinned(this) { super.onInitializeAccessibilityEvent(event) }
	}

	/** Lays the rows out in more than one lane, which the app gives only a list that starts at its first row. */
	private val grid = object : GridLayoutManager(context, 2) {
		override fun onLayoutChildren(recycler: Recycler, state: State) = layOut(this, recycler) {
			super.onLayoutChildren(recycler, state)
		}

		// As in [line].
		override fun supportsPredictiveItemAnimations() = false

		override fun onLayoutCompleted(state: State) {
			super.onLayoutCompleted(state)
			laidOut()
		}

		override fun scrollVerticallyBy(dy: Int, recycler: Recycler, state: State) = scroll(this, recycler) {
			super.scrollVerticallyBy(dy, recycler, state)
		}

		override fun onFocusSearchFailed(focused: View, direction: Int, recycler: Recycler, state: State) =
			unpinned(this) { super.onFocusSearchFailed(focused, direction, recycler, state) }

		override fun computeVerticalScrollOffset(state: State) = unpinned(this) { super.computeVerticalScrollOffset(state) }

		override fun computeVerticalScrollExtent(state: State) = unpinned(this) { super.computeVerticalScrollExtent(state) }

		override fun computeVerticalScrollRange(state: State) = unpinned(this) { super.computeVerticalScrollRange(state) }

		override fun onInitializeAccessibilityEvent(event: AccessibilityEvent) = unpinned(this) { super.onInitializeAccessibilityEvent(event) }
	}

	/** Lays the rows out in more than one lane, each in the lane that ends nearest the start of the list. */
	private val masonry = object : StaggeredGridLayoutManager(2, VERTICAL) {
		override fun onLayoutChildren(recycler: Recycler, state: State) {
			place()
			super.onLayoutChildren(recycler, state)
		}

		// As in [line].
		override fun supportsPredictiveItemAnimations() = false

		override fun onLayoutCompleted(state: State) {
			super.onLayoutCompleted(state)
			laidOut()
		}
	}

	private var rowLayout: LayoutManager = line

	private val slots = object : Adapter<Slot>() {
		override fun getItemCount(): Int = count

		override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Slot {
			val view = RowView(context, this@ListView, host)
			// A slot takes its length across the list from the size it is measured with, whichever way the list lays
			// its rows out.
			view.layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
			return Slot(view)
		}

		override fun onBindViewHolder(slot: Slot, position: Int) {
			val view = slot.itemView as RowView
			val row = rows[position]
			if (view.getChildAt(0) === row) return
			view.removeAllViews()
			if (row == null) return
			// A header's node moves between its own slot and [pinned].
			detach(row)
			view.addView(row)
		}

		override fun onViewRecycled(slot: Slot) {
			val view = slot.itemView as RowView
			if (view.leaving) return view.stopLeaving()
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
		itemAnimator = null
		// `RecyclerView` keeps a slot that has just left, and one it expects to come, bound to its
		// row and out of the list. Such a slot is not laid out with the rest, so it would come back
		// showing its row as it was laid out last.
		setItemViewCacheSize(0)
		line.isItemPrefetchEnabled = false
		grid.isItemPrefetchEnabled = false
		masonry.isItemPrefetchEnabled = false
		edgeEffectFactory = edges
		grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
			override fun getSpanSize(position: Int) = if (headers.binarySearch(position) >= 0) grid.spanCount else 1

			// `SpanSizeLookup` would add up the span of every row before.
			override fun getSpanIndex(position: Int, spanCount: Int): Int {
				val header = headerOf(position)
				return if (header == position) 0 else (position - header - 1) % spanCount
			}
		}
	}

	/**
	 * Lays the rows out from the end that [alignment], a `Wire.ListAlignment`, names. A list starts
	 * at its first row, or at its last if it is aligned to its bottom.
	 */
	fun align(alignment: Int) {
		line.stackFromEnd = alignment == Wire.ListAlignment.BOTTOM
	}

	/** Lays the rows out one after another along [axis], a `Wire.Axis`. */
	fun orient(axis: Int) {
		horizontal = axis == Wire.Axis.HORIZONTAL
		arrange()
		edgeEffectFactory = edges
	}

	/** Lets the user pull the list to refresh it if [refreshable]. */
	fun refreshable(refreshable: Boolean) {
		refresh.state.refreshable = refreshable
		// Setting the factory drops the edge effects that the list made with it before.
		edgeEffectFactory = edges
	}

	/** Lays the rows out in [lanes] lanes, side by side across the list. */
	fun lanes(lanes: Int) {
		this.lanes = lanes
		arrange()
	}

	/** Puts each row in the lane that ends nearest the start of the list if [staggered]. */
	fun stagger(staggered: Boolean) {
		this.staggered = staggered
		arrange()
	}

	/** Has [headers], rows in ascending order, head the list's sections. */
	fun stick(headers: IntArray) {
		this.headers = headers
		releaseUnwanted()
		requestLayout()
	}

	/** Has the list settle with one row filling it if [paged], each row as long as the list. */
	fun page(paged: Boolean) {
		if (this.paged == paged) return
		this.paged = paged
		pages.attachToRecyclerView(if (paged) this else null)
		requestLayout()
	}

	/**
	 * Has the list animate its rows if [animated]: a row that a splice inserts fades in, one that it removes fades out
	 * where it was, and the rows that a splice or a move moves slide to their places.
	 */
	fun animate(animated: Boolean) {
		itemAnimator = if (animated) animator else null
	}

	/**
	 * The ways along which the user can drag the row that [slot] shows, as `ItemTouchHelper` flags: along the list, or
	 * either way in more than one lane. A blank, a row that fades out and a header are not dragged.
	 */
	fun dragDirections(slot: ViewHolder): Int {
		val view = slot.itemView as RowView
		val header = headers.binarySearch(slot.bindingAdapterPosition) >= 0
		if (view === pinned || view.leaving || view.childCount == 0 || header) return 0
		val along = if (horizontal) ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT else ItemTouchHelper.UP or ItemTouchHelper.DOWN
		return if (lanes > 1) ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT else along
	}

	/**
	 * Whether the row dragged from [from] can take the place of the row that [target] shows: one that is dragged too, in
	 * the same section, so the headers keep their places.
	 */
	fun dropsOver(from: Int, target: ViewHolder) =
		dragDirections(target) != 0 && headerOf(from) == headerOf(target.bindingAdapterPosition)

	/** The last of [headers] up to [row], or -1 if none is. */
	private fun headerOf(row: Int): Int {
		val found = headers.binarySearch(row)
		val index = if (found >= 0) found else -found - 2
		return if (index >= 0) headers[index] else -1
	}

	/** Runs [layOut], the layout of the rows by [manager], where [place] says and without [pinned], and then pins. */
	private inline fun layOut(manager: LayoutManager, recycler: Recycler, layOut: () -> Unit) {
		unpinned(manager) {
			place()
			layOut()
		}
		pin(manager, recycler, laidOut = true)
	}

	/** Runs [scroll], a scroll of the rows by [manager], without [pinned], and then pins. */
	private inline fun scroll(manager: LayoutManager, recycler: Recycler, scroll: () -> Int): Int {
		val scrolled = unpinned(manager, scroll)
		pin(manager, recycler, laidOut = false)
		return scrolled
	}

	/** Runs [run] with [pinned] taken out of [manager]'s children, which are then only the slots that it lays out. */
	private inline fun <T> unpinned(manager: LayoutManager, run: () -> T): T {
		// What the layout manager runs here can call another of its methods that runs this.
		val slot = pinned?.takeIf { it.parent != null } ?: return run()
		manager.detachView(slot)
		val result = run()
		manager.attachView(slot)
		return result
	}

	/**
	 * Pins the header of the section of the first row in sight to the start of the list in [pinned], once [manager] has
	 * laid the rows out or scrolled them, while the header has its node and its own slot is not laid out at the start or
	 * past it. The header's node shows in [pinned] then, which is measured and laid out again if [laidOut] or if it shows
	 * another node, and which the next header's slot pushes out as it comes.
	 */
	private fun pin(manager: LayoutManager, recycler: Recycler, laidOut: Boolean) {
		var first: View? = null
		for (index in 0 until manager.childCount) {
			val slot = manager.getChildAt(index)!!
			if (slot !== pinned && endOf(slot) > 0) {
				first = slot
				break
			}
		}
		val header = first?.let { headerOf(manager.getPosition(it)) } ?: -1
		val node = rows[header]
		val own = slotOf(manager, header)
		if (node == null || own != null && startOf(own) >= 0) return unpin(manager, recycler)
		var slot = pinned
		val shown = slot != null && manager.getPosition(slot) == header && slot.getChildAt(0) === node
		if (slot == null) {
			slot = recycler.getViewForPosition(header) as RowView
			manager.addView(slot)
			manager.ignoreView(slot)
			pinned = slot
		} else if (!shown) {
			unpinRow(manager, slot)
			recycler.bindViewToPosition(slot, header)
		}
		if (!shown) releaseUnwanted()
		if (laidOut || !shown) {
			manager.measureChildWithMargins(slot, 0, 0)
			manager.layoutDecoratedWithMargins(slot, 0, 0, slot.measuredWidth, slot.measuredHeight)
		}
		val next = headers.getOrNull(headers.binarySearch(header) + 1)?.let { slotOf(manager, it) }
		slot.translationY = if (next == null) 0f else min(startOf(next) - slot.measuredHeight, 0).toFloat()
	}

	/** Takes [pinned] out of the list, and its node back to the header's own slot if [manager] has laid that out. */
	private fun unpin(manager: LayoutManager, recycler: Recycler) {
		val slot = pinned ?: return
		pinned = null
		unpinRow(manager, slot)
		// The slot goes back to the recycler, and a row laid out in it would be drawn where the next header pushed it.
		slot.translationY = 0f
		manager.stopIgnoringView(slot)
		manager.removeAndRecycleView(slot, recycler)
		releaseUnwanted()
	}

	/** Takes the node that [slot], the pinned one, shows back to its row's own slot if [manager] has laid that out. */
	private fun unpinRow(manager: LayoutManager, slot: RowView) {
		val node = slot.getChildAt(0) ?: return
		slot.removeView(node)
		(slotOf(manager, rows.keyAt(rows.indexOfValue(node))) as RowView?)?.addView(node)
	}

	/** The node that [pinned] shows, if [slot] is the own slot of its header: the slot is as long as the node lays out. */
	fun pinnedNodeOf(slot: RowView): View? {
		val node = pinned?.getChildAt(0) ?: return null
		return node.takeIf { slot !== pinned && rows[getChildLayoutPosition(slot)] === it }
	}

	/** The slot that [manager] has laid [row] out in, if it has. */
	private fun slotOf(manager: LayoutManager, row: Int): View? {
		for (index in 0 until manager.childCount) {
			val slot = manager.getChildAt(index)!!
			if (slot !== pinned && manager.getPosition(slot) == row) return slot
		}
		return null
	}

	/** Has the layout manager for the list's lanes lay its rows out along its axis. */
	private fun arrange() {
		val orientation = if (horizontal) HORIZONTAL else VERTICAL
		val manager = when {
			lanes == 1 -> line.also { it.orientation = orientation }
			staggered -> masonry.also {
				it.spanCount = lanes
				it.orientation = orientation
			}
			else -> grid.also {
				it.spanCount = lanes
				it.orientation = orientation
			}
		}
		if (manager !== rowLayout) {
			// A new layout manager takes every view out of the list, [pinned] too.
			pinned?.removeAllViews()
			pinned = null
			rowLayout = manager
			layoutManager = manager
		}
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
	 * Where a `ListScrollTo` op asked the list to be moves as [ListTarget.splice] says.
	 */
	fun splice(version: Int, start: Int, removed: Int, inserted: Int) {
		versioned(version)
		count += inserted - removed
		target.splice(start, removed, inserted)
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
				remove(rows.valueAt(index))
			}
		}
		rows = kept
		slots.notifyItemRangeRemoved(start, removed)
		slots.notifyItemRangeInserted(start, inserted)
	}

	/**
	 * Takes [row], the view of a row that a splice removes, out of the slot that shows it, or, if the list animates its
	 * rows, is in a window and lays that slot out, has the slot show it as it is while the list fades it out: its node
	 * goes.
	 */
	private fun remove(row: View) {
		val slot = row.parent as? RowView
		if (itemAnimator == null || !isAttachedToWindow || slot == null || slot === pinned) return detach(row)
		slot.leaving = true
		host.keepRemovedRow(row)
	}

	/**
	 * Runs a `ListMove` op, which gives the list [version]: the row at [from] goes to [to], with its node, and the rows
	 * between them one place toward [from]. The list wants the same rows by number, as the app takes it to:
	 * `wanted_after` in the engine's `tree/list.rs`. An op that answers the user's drag of the row finds it there already.
	 */
	fun move(version: Int, from: Int, to: Int) {
		if (reorder.answered(version, from, to)) {
			this.version = version
			return
		}
		versioned(version)
		rows[from]?.let(moved::add)
		moveRows(from, to)
	}

	/**
	 * Moves the row at [from] to [to], with its node, and the rows between them one place toward [from]. Where a
	 * `ListScrollTo` op asked the list to be moves as [ListTarget.moveRow] says.
	 */
	fun moveRows(from: Int, to: Int) {
		target.moveRow(from, to)
		val after = SparseArray<View>(rows.size())
		for (index in 0 until rows.size()) after.put(movedRow(rows.keyAt(index), from, to), rows.valueAt(index))
		rows = after
		slots.notifyItemMoved(from, to)
	}

	/** Gives the list [version], of an op that the app sent it with no answer to a drag in mind, which undoes the drag. */
	private fun versioned(version: Int) {
		reorder.undo()
		this.version = version
	}

	/**
	 * Runs a `ListScrollTo` op, which gives the list [version]: the list is laid out from here on
	 * with the start of [row] [offset] dp before its own, or as near that as its rows go, and at its end
	 * if [row] is the number of its rows, until it has been with the node of that row or is scrolled.
	 */
	fun scrollTo(version: Int, row: Int, offset: Float) {
		versioned(version)
		stopScroll()
		target.scrollTo(row, (offset * resources.displayMetrics.density).roundToInt())
	}

	/**
	 * Runs a `ListReveal` op, which gives the list [version]: the list is laid out from here on with [row], or its last
	 * row if [row] is past it, in full sight, where it is if it is in full sight and otherwise at the place [at], a
	 * `Wire.RevealAt`, along the list or as near there as its rows go, until it has been laid out with the node of that
	 * row or is scrolled.
	 */
	fun reveal(version: Int, row: Int, at: Int) {
		versioned(version)
		stopScroll()
		target.reveal(row, at)
	}

	/**
	 * Runs a `ListScrollToStart` op, which gives the list [version]: the list is laid out at its
	 * start from here on, until it is scrolled or asked to scroll elsewhere.
	 */
	fun scrollToStart(version: Int) {
		versioned(version)
		stopScroll()
		target.scrollToStart()
	}

	/**
	 * Runs a `ListWanted` op: the list wants the rows from [start] up to [end], as if it had asked for
	 * them, and lets go of the nodes of the other rows that no view shows. The app gives it their
	 * nodes in the batch of the op.
	 */
	fun want(start: Int, end: Int) {
		val drag = reorder.drag
		wantedStart = drag?.coverStart(start, end) ?: start
		wantedEnd = drag?.coverEnd(start, end) ?: end
		releaseUnwanted()
	}

	/**
	 * Says where the list is laid out next: where it was asked to be or, if it has been there or has
	 * been scrolled since, where it is. A list at its start stays there, so a row that comes before
	 * its first, or after its last if it is aligned to its bottom, comes in sight. Any other list
	 * keeps where it is the first row in sight that shows its node, or the first in sight if none
	 * does: a blank that gets its node, and the height of it, then moves no row that was shown. A row
	 * that a `ListMove` op moved is passed over, so the rows around it stay where they are.
	 * `LinearLayoutManager` on its own keeps the first row in sight where it is, or the last if it
	 * lays its rows out from the end, blank or not.
	 *
	 * A list whose height changes while one of its rows holds the focus, and that the app has not
	 * asked to be somewhere, is left to `LinearLayoutManager` if staying where it is or at its start
	 * would leave that row out of sight: a row out of sight would be taken out of the list, and the
	 * focus with it. `LinearLayoutManager` keeps the row in sight, and moves it only as far as it
	 * has to.
	 */
	private fun place() {
		val next = target.next(count)
		if (losesFocusedRow(next)) return
		when (next) {
			is ListTarget.Row -> scrollRowTo(next.row, -next.offset)
			is ListTarget.Reveal -> reveal(next)
			ListTarget.End -> if (count > 0) rowLayout.scrollToPosition(count - 1)
			ListTarget.Start -> if (count > 0) rowLayout.scrollToPosition(if (fromEnd) count - 1 else 0)
			// `ItemTouchHelper` has the layout manager keep the row that the finger drags where it is, as it lays the rows
			// out with the row in its new place.
			null -> if (!reorder.dragging) keepRowInSight()
		}
	}

	/**
	 * Has the list laid out next with [reveal]'s row in full sight: where it is if it is in full sight and the list is
	 * not yet [moving][ListTarget.Reveal.moving] it, and otherwise at its place along the list. A row is in full sight
	 * as long as it lays its node out, or as a blank is until it has one. Of a row that is not, `NEAREST` is the start
	 * if the row comes before the first in sight, starts before the list or is longer than the list, and the end
	 * otherwise.
	 */
	private fun reveal(reveal: ListTarget.Reveal) {
		val row = reveal.row
		val rowLength = lengthOf(row)
		var at = reveal.at
		if (!reveal.moving) {
			val start = rowLayout.findViewByPosition(row)?.let(::startOf)
			if (start != null && start >= 0 && start + rowLength <= length) return keepRowInSight()
			if (at == Wire.RevealAt.NEAREST) {
				val first = rowLayout.getChildAt(0)?.let(rowLayout::getPosition) ?: 0
				val before = if (start == null) row < first else start < 0
				at = if (before || rowLength > length) Wire.RevealAt.START else Wire.RevealAt.END
			}
			target.move(at)
		}
		scrollRowTo(
			row,
			when (at) {
				Wire.RevealAt.START -> 0
				Wire.RevealAt.CENTER -> (length - rowLength) / 2
				else -> length - rowLength
			},
		)
	}

	/** How long [row] is along the list: as long as its node lays out, or a blank is until it has one. */
	private fun lengthOf(row: Int): Int {
		pageLength?.let { return it }
		val node = rows[row] as NodeView? ?: return blankLength()
		return host.layoutRow(node.node, (if (horizontal) height else width) / lanes)
	}

	/** Has the list laid out next with the start of [row] [offset] pixels from its start. */
	private fun scrollRowTo(row: Int, offset: Int) {
		when (val manager = rowLayout) {
			is LinearLayoutManager -> manager.scrollToPositionWithOffset(row, offset)
			is StaggeredGridLayoutManager -> manager.scrollToPositionWithOffset(row, offset)
		}
	}

	/** Whether the list lays its rows out from its end, which only a list in one lane does. */
	private val fromEnd get() = line.stackFromEnd

	/**
	 * Whether laying the list out at its new length where [next] says would leave the row that holds
	 * the focus out of sight. Rows stay where they are from the start of the list, or from its end
	 * at the start of a list aligned to its bottom.
	 */
	private fun losesFocusedRow(next: ListTarget.Place?): Boolean {
		val row = rowLayout.focusedChild ?: return false
		if (length == laidOutLength || next != null && next != ListTarget.Start) return false
		val moved = if (next == ListTarget.Start && fromEnd) length - laidOutLength else 0
		return startOf(row) + moved < 0 || endOf(row) + moved > length
	}

	private fun keepRowInSight() {
		var held: View? = null
		for (index in 0 until rowLayout.childCount) {
			val slot = rowLayout.getChildAt(index) as RowView
			val row = slot.getChildAt(0)
			if (endOf(slot) <= 0 || startOf(slot) >= length || row in moved) continue
			if (row != null && !slot.leaving) {
				held = slot
				break
			}
			held = held ?: slot
		}
		held?.let { scrollRowTo(rowLayout.getPosition(it), startOf(it)) }
	}

	private fun laidOut() {
		moved.clear()
		laidOutLength = length
		target.laidOut(count) { rows[it] != null }
	}

	/** The length of the list along it. */
	private val length get() = if (horizontal) width else height

	/**
	 * How far in pixels [view] starts from the start of the list, along it, as the list was last laid out: from its top,
	 * or if it is horizontal from its left, or its right where a line of text starts at the right.
	 */
	private fun startOf(view: View) = when {
		!horizontal -> view.top
		host.rtl -> laidOutLength - view.right
		else -> view.left
	}

	private fun endOf(view: View) = startOf(view) + if (horizontal) view.width else view.height

	/**
	 * Takes [row], the view of the node that a `ListRows` op gives the row at [index]. A node for a
	 * row that the list no longer wants is let go of at once, unless it takes the place of one that
	 * the list has kept. The app has the rows that a drag it has yet to answer moved where they were.
	 */
	fun giveRow(ofApp: Int, row: View) {
		val index = reorder.drag?.shown(ofApp) ?: ofApp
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

	/** Makes a blank [height] dp long along the list until the list has laid out a row with its node. */
	fun estimateRowHeight(height: Float) {
		// A list of blanks of no height would show every row it has at once.
		estimate = max((height * resources.displayMetrics.density).roundToInt(), 1)
	}

	/**
	 * The length of a blank along the list: that of the rows the list shows, on average, or the estimate until it has
	 * shown one.
	 */
	fun blankLength(): Int {
		var shown = 0
		var length = 0
		for (index in 0 until childCount) {
			val slot = getChildAt(index) as RowView
			if (slot !== pinned && slot.childCount > 0 && !slot.leaving) {
				shown++
				length += if (horizontal) slot.measuredWidth else slot.measuredHeight
			}
		}
		if (shown > 0) measured = max(length / shown, 1)
		return if (measured > 0) measured else estimate
	}

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		super.onLayout(changed, left, top, right, bottom)
		rowsMoved()
		// A layout can move the first row and leave the same rows in sight, which `onScrolled` is not called for.
		host.scrolled(node, 0, 0)
	}

	/**
	 * How far in dp the rows have scrolled toward the start of the list from where the first of them is at its start,
	 * while the first row is laid out, and [Float.MAX_VALUE], past any number that a prop is bound through, while only
	 * later rows are. A list with no rows laid out, or whose first row is past its start, is at 0.
	 */
	fun offset(): Float {
		if (childCount == 0) return 0f
		val first = rowLayout.findViewByPosition(0) ?: return Float.MAX_VALUE
		return max(-startOf(first), 0) / resources.displayMetrics.density
	}

	override fun onDetachedFromWindow() {
		// Ends the fades that run, which recycles their slots.
		super.onDetachedFromWindow()
		// A row removed since the list was last laid out has yet to start its fade, which only a layout starts.
		for (index in 0 until childCount) (getChildAt(index) as RowView).takeIf { it.leaving }?.stopLeaving()
	}

	override fun stopScroll() {
		super.stopScroll()
		// A pager's `PagerSnapHelper` starts to settle it as `stopScroll` has it go idle, and `stopScroll` then cuts that
		// short and leaves it settling, so the next touch would only stop it. The helper has seen no scroll since, so it
		// leaves the pager idle the second time.
		if (scrollState != SCROLL_STATE_IDLE) super.stopScroll()
	}

	override fun onScrollStateChanged(state: Int) {
		super.onScrollStateChanged(state)
		when (state) {
			// `RecyclerView` asks the views around it to let it keep the touch only once it scrolls, so one that cannot
			// scroll the way the finger moves would leave the touch to a drag around it.
			SCROLL_STATE_DRAGGING -> parent?.requestDisallowInterceptTouchEvent(true)
			// `stopScroll` stops a fling without ending the nested scroll that the fling started.
			SCROLL_STATE_IDLE -> stopNestedScroll(ViewCompat.TYPE_NON_TOUCH)
		}
	}

	override fun onScrolled(dx: Int, dy: Int) {
		// A layout that changes the rows in sight calls this too, with no distance, and so does one
		// that a splice or a `ListScrollTo` op makes.
		val along = when {
			!horizontal -> dy
			host.rtl -> -dx
			else -> dx
		}
		if (along != 0) target.scrolled()
		rowsMoved()
		// The values that the app links to a list follow its scrolls up and down, which are those along a horizontal
		// list as well.
		host.scrolled(node, 0, along)
	}

	private fun rowsMoved() {
		// `StaggeredGridLayoutManager` keeps the views of its rows in no order of the rows.
		var first = Int.MAX_VALUE
		var end = 0
		for (index in 0 until rowLayout.childCount) {
			val slot = rowLayout.getChildAt(index) as RowView
			if (slot === pinned || endOf(slot) <= 0 || startOf(slot) >= length) continue
			val row = rowLayout.getPosition(slot)
			first = min(first, row)
			end = max(end, row + 1)
		}
		val start = if (end > 0) first else 0
		askForRows(start, end)
		tellOfScroll(start, end)
	}

	/**
	 * Asks the app for the rows from [first] up to [end], which the list shows, and as many again on
	 * either side, with the rows that a drag the app has yet to answer moved if any of those are
	 * among them, if those are other rows than it last asked for, and lets go of the nodes of the
	 * other rows that no view shows.
	 */
	private fun askForRows(first: Int, end: Int) {
		val around = end - first
		val near = max(first - around, 0)
		val nearEnd = min(end + around, count)
		val drag = reorder.drag
		val start = drag?.coverStart(near, nearEnd) ?: near
		val past = drag?.coverEnd(near, nearEnd) ?: nearEnd
		if (start == wantedStart && past == wantedEnd) return
		wantedStart = start
		wantedEnd = past
		// The app is told which rows the list wants before it is told of the nodes the list lets
		// go of: it gives another node to a row that it still takes the list to want.
		Bridge.nativeListRange(node, version, start, past)
		releaseUnwanted()
	}

	/** Lets go of the nodes of the rows that the list does not want and no view shows. */
	private fun releaseUnwanted() {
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
		val edge = rowLayout.findViewByPosition(if (fromEnd) count - 1 else 0)
		val atStart = when {
			edge == null -> count == 0
			fromEnd -> endOf(edge) <= length
			else -> startOf(edge) >= 0
		}
		target.atStart = atStart
		if (target.asking) return
		val offset = rowLayout.findViewByPosition(first)?.let { -startOf(it) } ?: 0
		if (version == toldVersion && first == toldFirst && end == toldEnd && offset == toldOffset && atStart == toldAtStart) {
			return
		}
		toldVersion = version
		toldFirst = first
		toldEnd = end
		toldOffset = offset
		toldAtStart = atStart
		val drag = reorder.drag
		val firstOfApp = drag?.ofApp(first) ?: first
		val endOfApp = drag?.coverEnd(first, end) ?: end
		Bridge.nativeListScroll(node, version, firstOfApp, endOfApp, offset / resources.displayMetrics.density, atStart)
	}

	/**
	 * Whether the list wants the row at [index]: one it asked for, or the header of the section that the first of those
	 * is in if it comes before them. The app makes the same of what the list wants: `header_before` in the engine's
	 * `tree/list.rs`.
	 */
	private fun wants(index: Int): Boolean =
		index >= wantedStart && index < wantedEnd || index < wantedStart && wantedStart < wantedEnd && index == headerOf(wantedStart)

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
}

/** What a list shows for one row: the view of the row's node or, until the app gives one, a blank. */
internal class RowView(context: Context, private val list: ListView, private val host: GpuiView) :
	NodeContent(context),
	PassesTouches {
	init {
		clipChildren = false
	}

	/**
	 * Whether the slot shows the view of a row that a splice removed, while the list fades it out. The row's node is
	 * gone, so the slot is laid out no more, and takes no touch and is not shown to accessibility services.
	 */
	var leaving = false
		set(leaving) {
			field = leaving
			importantForAccessibility = if (leaving) IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else IMPORTANT_FOR_ACCESSIBILITY_AUTO
		}

	/** Stops showing the view of the row that the slot shows while it is [leaving], and lets the host drop it. */
	fun stopLeaving() {
		val row = getChildAt(0)
		removeAllViews()
		leaving = false
		host.endRemovedRow(row)
	}

	override fun takes(x: Float, y: Float) = !leaving

	override fun dispatchTouchEvent(event: MotionEvent) = !leaving && super.dispatchTouchEvent(event)

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		if (leaving) return setMeasuredDimension(measuredWidth, measuredHeight)
		val horizontal = list.horizontal
		val across = MeasureSpec.getSize(if (horizontal) heightMeasureSpec else widthMeasureSpec)
		val alongSpec = if (horizontal) widthMeasureSpec else heightMeasureSpec
		val row = getChildAt(0) ?: list.pinnedNodeOf(this)
		val laidOut = if (row == null) list.blankLength() else host.layoutRow((row as NodeView).node, across)
		// `GridLayoutManager` measures the slots of a line of lanes again, each as long as the longest of them, and the
		// row stays at the start of its slot.
		val along = list.pageLength ?: if (MeasureSpec.getMode(alongSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(alongSpec) else laidOut
		if (horizontal) setMeasuredDimension(along, across) else setMeasuredDimension(across, along)
	}

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		if (!leaving) getChildAt(0)?.let { host.place(it, width) }
	}

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
		drawShadows(canvas, child)
		return super.drawChild(canvas, child, drawingTime)
	}
}
