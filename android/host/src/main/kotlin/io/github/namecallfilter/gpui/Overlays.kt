package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityEvent
import kotlin.math.max
import kotlin.math.min

/** A view that takes a touch only where [takes] says, and lets one elsewhere reach what is beneath it. */
internal interface PassesTouches {
	/** Whether a touch at ([x], [y]) in this view is this view's. */
	fun takes(x: Float, y: Float): Boolean
}

/**
 * The layer above the content of [gpui] that shows its overlays: the view of each overlay node, while the view of the
 * node that the overlay is declared in is shown, the one mounted last on top. A touch that none of them takes reaches
 * the content.
 *
 * While a modal overlay is shown, the topmost one and those above it take all input: no touch reaches what is beneath
 * them, and accessibility services and the keys that move focus see none of it.
 */
internal class Overlays(context: Context, private val gpui: GpuiView) :
	ViewGroup(context),
	PassesTouches,
	ViewTreeObserver.OnPreDrawListener {
	/** The view of every overlay node, shown or not, in the order the app mounted them in. */
	private val all = ArrayList<OverlayView>()

	/** The topmost modal overlay that is shown. */
	private var modal: OverlayView? = null

	/**
	 * The modal overlay that takes the touch under way, which went down where no overlay from it up is drawn to take it.
	 */
	private var outsideOf: OverlayView? = null

	private val point = FloatArray(2)
	private val anchor = RectF()
	private val content = RectF()
	private val area = RectF()
	private val areaX = AnchorArea()
	private val areaY = AnchorArea()

	init {
		clipChildren = false
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		viewTreeObserver.addOnPreDrawListener(this)
	}

	override fun onDetachedFromWindow() {
		viewTreeObserver.removeOnPreDrawListener(this)
		super.onDetachedFromWindow()
	}

	// Whether an overlay is shown, and where the view it is placed against is drawn, can change in any frame: a list
	// gives a row a view as it is laid out, and a transition moves a view as the frame starts.
	override fun onPreDraw(): Boolean {
		if (update()) gpui.backHandlersChanged()
		follow()
		return true
	}

	// `GpuiView.place` places every overlay.
	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit

	override fun takes(x: Float, y: Float): Boolean {
		if (topmostModal() != null) return true
		point[0] = x
		point[1] = y
		return gpui.childAt(this, point) != null
	}

	// Android gives a touch only to a child drawn where it goes down, and an entrance can draw a modal overlay smaller
	// than the window it takes every touch in.
	override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
		if (event.actionMasked == MotionEvent.ACTION_DOWN) outsideOf = modalOutside(event.x, event.y)
		return outsideOf != null
	}

	// A modal overlay that is hidden or deleted during the touch takes no more of it, as Android cancels the touch of a
	// child it removes.
	override fun onTouchEvent(event: MotionEvent): Boolean {
		val modal = outsideOf ?: return super.onTouchEvent(event)
		if (indexOfChild(modal) < 0) {
			outsideOf = null
			return super.onTouchEvent(event)
		}
		if (event.actionMasked == MotionEvent.ACTION_UP) modal.liftedOutside(event.x, event.y)
		return true
	}

	// Android gives a mouse's pointer and its wheel, as it gives a touch, only to a child drawn where they are.
	override fun dispatchGenericPointerEvent(event: MotionEvent): Boolean =
		modalOutside(event.x, event.y) != null || super.dispatchGenericPointerEvent(event) || topmostModal() != null

	override fun onInterceptHoverEvent(event: MotionEvent): Boolean =
		modalOutside(event.x, event.y) != null || super.onInterceptHoverEvent(event)

	override fun dispatchHoverEvent(event: MotionEvent): Boolean =
		super.dispatchHoverEvent(event) || topmostModal() != null

	/**
	 * The child that a touch at [point] in this view goes to, with [point] moved into its coordinates: the one that
	 * [GpuiView.childAt] finds, or the topmost modal overlay where no overlay from it up is drawn, as it takes the touch.
	 */
	fun childAt(point: FloatArray): View? {
		val modal = modalOutside(point[0], point[1]) ?: return gpui.childAt(this, point)
		return modal.takeIf { gpui.toChild(this, it, point) }
	}

	/**
	 * Reports a touch that goes down at ([x], [y]) in [gpui] outside each overlay shown that is not modal: on none of its
	 * children where they are drawn, or where an overlay above it takes the touch. The touch goes on to what it is on, as
	 * Android goes on with a touch outside a window that watches for one.
	 */
	fun wentDown(x: Float, y: Float) {
		point[0] = x
		point[1] = y
		val on = if (gpui.toChild(gpui, this, point)) childAt(point) else null
		for (index in 0 until childCount) {
			val overlay = getChildAt(index) as OverlayView
			if (!overlay.modal && overlay !== on && overlay.visibility == VISIBLE) gpui.outsideClick(overlay.node)
		}
	}

	/** The topmost modal overlay that is shown, if no overlay from it up is drawn at ([x], [y]) to take a touch there. */
	private fun modalOutside(x: Float, y: Float): OverlayView? {
		val modal = topmostModal() ?: return null
		point[0] = x
		point[1] = y
		val child = gpui.childAt(this, point)
		return if (child == null || indexOfChild(child) < indexOfChild(modal)) modal else null
	}

	private fun topmostModal(): OverlayView? {
		for (child in childCount - 1 downTo 0) {
			val overlay = getChildAt(child) as OverlayView
			if (overlay.modal && overlay.visibility == VISIBLE) return overlay
		}
		return null
	}

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
		drawShadows(canvas, child)
		return super.drawChild(canvas, child, drawingTime)
	}

	/** Puts [overlay] where [order] comes among the overlays, which is where it was mounted. */
	fun order(overlay: OverlayView, order: Int) {
		all.remove(overlay)
		overlay.order = order
		var index = all.size
		while (index > 0 && Integer.compareUnsigned(all[index - 1].order, order) > 0) index--
		all.add(index, overlay)
		// The next update shows it again where it now comes.
		if (overlay.parent === this) removeViewInLayout(overlay)
	}

	/** Forgets [overlay], whose node is deleted. */
	fun remove(overlay: OverlayView) {
		all.remove(overlay)
		overlay.declaredIn = null
		if (overlay.parent === this) {
			removeViewInLayout(overlay)
			invalidate()
		}
	}

	fun clear() {
		all.clear()
		removeAllViewsInLayout()
		modal = null
	}

	/**
	 * Shows each overlay whose declaring view is shown and hides the others, finds the topmost modal overlay, and returns
	 * whether it showed or hid any. An overlay in another overlay is mounted after it, so the outer one is shown or
	 * hidden first.
	 */
	fun update(): Boolean {
		var index = 0
		var changed = false
		for (overlay in all) {
			if (isDeclaredInShown(overlay)) {
				if (overlay.parent !== this) {
					addViewInLayout(overlay, index, generateDefaultLayoutParams(), true)
					changed = true
				}
				index++
			} else if (overlay.parent === this) {
				removeViewInLayout(overlay)
				changed = true
			}
		}
		if (changed) invalidate()
		val modal = topmostModal()
		if (modal !== this.modal) {
			this.modal = modal
			// Services see the content again, or no longer do.
			gpui.parent?.notifySubtreeAccessibilityStateChanged(gpui, gpui, AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE)
		}
		return changed
	}

	/**
	 * Whether the view of the node that [overlay] is declared in, and each view it is in up to [gpui], are visible. A
	 * view of a row that no slot of its list shows is in no view.
	 */
	private fun isDeclaredInShown(overlay: OverlayView): Boolean {
		var view: View = overlay.declaredIn ?: return false
		while (view !== gpui) {
			if (view.visibility != VISIBLE) return false
			view = view.parent as? View ?: return false
		}
		return true
	}

	/** Gives each overlay the frame of its node's last layout, and places those that are anchored. */
	fun place() {
		for (overlay in all) {
			gpui.place(overlay, width)
			// Android lays an overlay's content out only when the overlay's frame changes, and a view whose layout
			// request was never served passes on none from the views in it, so a layout prop that moves in the overlay
			// would be laid out on its first frame alone.
			overlay.content.layout(0, 0, overlay.width, overlay.height)
		}
		follow()
	}

	/**
	 * Moves what each anchored overlay that is shown shows against the view it is declared in, where that view is drawn,
	 * inside the safe area and above the keyboard as [AnchorPlacement] places it, and has the overlay and its children
	 * scale and turn about the point of it that faces that view.
	 */
	fun follow() {
		for (index in 0 until childCount) {
			val overlay = getChildAt(index) as OverlayView
			val shown = overlay.content
			val side = overlay.anchorSide
			if (side == null || !drawnBounds(overlay.declaredIn!!, anchor) || !childBounds(shown, content)) {
				shown.translationX = 0f
				shown.translationY = 0f
				overlay.resetPivot()
				for (child in 0 until shown.childCount) shown.getChildAt(child).resetPivot()
				continue
			}
			anchor.offset(-overlay.left.toFloat(), -overlay.top.toFloat())
			gpui.anchorArea(area)
			area.offset(-overlay.left.toFloat(), -overlay.top.toFloat())
			val density = resources.displayMetrics.density
			// The overlay is placed along the window from the edge that the app is shown from.
			val rtl = gpui.rtl
			if (rtl) {
				anchor.set(overlay.width - anchor.right, anchor.top, overlay.width - anchor.left, anchor.bottom)
				content.set(overlay.width - content.right, content.top, overlay.width - content.left, content.bottom)
			}
			areaX.set(area.left, area.right, overlay.edgeMarginX * density)
			areaY.set(area.top, area.bottom, overlay.edgeMarginY * density)
			val width = content.width()
			val height = content.height()
			val align = overlay.anchorAlign
			val x: Float
			val y: Float
			if (side == Wire.AnchorSide.TOP || side == Wire.AnchorSide.BOTTOM) {
				x = AnchorPlacement.along(align, anchor.left, anchor.right, width, areaX)
				y = AnchorPlacement.across(side, anchor.top, anchor.bottom, height, areaY)
			} else {
				x = AnchorPlacement.across(side, anchor.left, anchor.right, width, areaX)
				y = AnchorPlacement.along(align, anchor.top, anchor.bottom, height, areaY)
			}
			shown.translationX = if (rtl) content.left - x else x - content.left
			shown.translationY = y - content.top
			val pivotX = x + AnchorPlacement.pivot(x, x + width, anchor.left, anchor.right)
			overlay.pivotX = if (rtl) overlay.width - pivotX else pivotX
			overlay.pivotY = y + AnchorPlacement.pivot(y, y + height, anchor.top, anchor.bottom)
			for (child in 0 until shown.childCount) {
				val view = shown.getChildAt(child)
				view.pivotX = overlay.pivotX - shown.translationX - view.left
				view.pivotY = overlay.pivotY - shown.translationY - view.top
			}
		}
	}

	/**
	 * Sets [out] to the bounds of [view] where it is drawn in [gpui], through each scroll and transform, and returns
	 * whether it is in [gpui].
	 */
	private fun drawnBounds(view: View, out: RectF): Boolean {
		out.set(0f, 0f, view.width.toFloat(), view.height.toFloat())
		var child = view
		while (child !== gpui) {
			val matrix = child.matrix
			if (!matrix.isIdentity) matrix.mapRect(out)
			val parent = child.parent as? View ?: return false
			out.offset((child.left - parent.scrollX).toFloat(), (child.top - parent.scrollY).toFloat())
			child = parent
		}
		return true
	}

	/** Sets [out] to the bounds of the children of [group] that are not gone, and returns whether it has any. */
	private fun childBounds(group: ViewGroup, out: RectF): Boolean {
		out.setEmpty()
		var any = false
		for (index in 0 until group.childCount) {
			val child = group.getChildAt(index)
			if (child.visibility == GONE) continue
			val left = child.left.toFloat()
			val top = child.top.toFloat()
			val right = child.right.toFloat()
			val bottom = child.bottom.toFloat()
			if (any) out.union(left, top, right, bottom) else out.set(left, top, right, bottom)
			any = true
		}
		return any
	}

	/** Whether [view] is beneath the topmost modal overlay: in the content, or in an overlay below it. */
	fun isBeneathModal(view: View): Boolean {
		val modal = modal ?: return false
		var child = view
		while (child.parent !== this) child = child.parent as? View ?: return true
		return indexOfChild(child) < indexOfChild(modal)
	}

	override fun addChildrenForAccessibility(outChildren: ArrayList<View>) {
		val from = outChildren.size
		super.addChildrenForAccessibility(outChildren)
		dropBeneathModal(outChildren, from)
	}

	/** Drops from [views], from [from] on, each view that is beneath the topmost modal overlay. */
	fun dropBeneathModal(views: ArrayList<View>, from: Int) {
		for (index in views.size - 1 downTo from) {
			val view = views[index]
			if (view !== this && isBeneathModal(view)) views.removeAt(index)
		}
	}
}

/**
 * The view of an overlay node. It is not in the view of the node it is declared in but in [Overlays], and the views of
 * its children are in its [content], which an anchored overlay moves against the view it is declared in.
 *
 * A touch on one of its children, anywhere in the child's bounds where they are drawn, is the overlay's, whether the
 * child paints there or takes it or not. A touch on none of them is outside it: a modal overlay takes it and reports a
 * click outside if it ends on none of them too, and one that is not modal lets it reach what is beneath, and [Overlays]
 * reports it as it goes down. The pointer of a mouse, a stylus or explore-by-touch that points without touching is taken
 * where a touch is.
 */
internal class OverlayView(context: Context, override val node: Int, private val gpui: GpuiView) :
	ViewGroup(context),
	ParentView,
	OverflowView,
	PassesTouches {
	class InspectionCompanion : NodeInspection<OverlayView>()

	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false
	override val content = OverlayContent(context).also { addView(it) }
	override val overflow = Overflow(this)

	init {
		clipChildren = false
	}

	var modal = false

	/** The [Wire.AnchorSide] of the view it is declared in that it is placed against, or null if it is not anchored. */
	var anchorSide: Int? = null

	/** A [Wire.AnchorAlign]. */
	var anchorAlign = Wire.AnchorAlign.START

	/** How far in dp what it shows is kept inside the left and right of the area it is placed in. */
	var edgeMarginX = 0f

	/** How far in dp what it shows is kept inside the top and bottom of the area it is placed in. */
	var edgeMarginY = 0f

	/** Where it comes in the order the app mounted overlays in. */
	var order = 0

	/** The view of the node it is declared in, once it is in that node's children. */
	var declaredIn: View? = null

	/** Whether the touch under way went down on none of the children. */
	private var outside = false

	private val point = FloatArray(2)

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) =
		content.layout(0, 0, right - left, bottom - top)

	override fun shouldDelayChildPressedState(): Boolean = false

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun dispatchDraw(canvas: Canvas) = drawCut(canvas, overflow) { super.dispatchDraw(it) }

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	// The app moves focus to a modal overlay as it is shown, and a view takes focus while the window is in touch mode
	// only if it is focusable in touch mode.
	override fun setFocusable(focusable: Int) {
		super.setFocusable(focusable)
		isFocusableInTouchMode = focusable == FOCUSABLE
	}

	override fun takes(x: Float, y: Float): Boolean = modal || isOnChild(x, y)

	private fun isOnChild(x: Float, y: Float): Boolean {
		point[0] = x
		point[1] = y
		val content = gpui.childAt(this, point) as? ViewGroup ?: return false
		return gpui.childAt(content, point) != null
	}

	/**
	 * Ends a touch that went down where this modal overlay is not drawn, which [Overlays] takes for it, and that lifts
	 * at ([x], [y]) in [Overlays]: it is a click outside if the overlay is still modal and the touch lifts on none of the
	 * children where they are drawn now, as a touch that went down on the overlay is.
	 */
	fun liftedOutside(x: Float, y: Float) {
		if (!modal) return
		point[0] = x
		point[1] = y
		if (!gpui.toChild(parent as ViewGroup, this, point) || !isOnChild(point[0], point[1])) gpui.outsideClick(node)
	}

	override fun dispatchTouchEvent(event: MotionEvent): Boolean {
		if (event.actionMasked == MotionEvent.ACTION_DOWN) outside = !isOnChild(event.x, event.y)
		if (!outside) {
			super.dispatchTouchEvent(event)
			return true
		}
		if (modal && event.actionMasked == MotionEvent.ACTION_UP && !isOnChild(event.x, event.y)) gpui.outsideClick(node)
		return modal
	}

	override fun dispatchGenericPointerEvent(event: MotionEvent): Boolean =
		super.dispatchGenericPointerEvent(event) || takes(event.x, event.y)

	override fun dispatchHoverEvent(event: MotionEvent): Boolean = super.dispatchHoverEvent(event) || takes(event.x, event.y)
}

/** What an overlay shows: the views of its children, which `GpuiView.place` places. */
internal class OverlayContent(context: Context) : NodeContent(context) {
	init {
		clipChildren = false
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit

	override fun shouldDelayChildPressedState(): Boolean = false

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
		drawShadows(canvas, child)
		return super.drawChild(canvas, child, drawingTime)
	}
}

/** The span along one axis from [start] to [end] that anchored content is kept [margin] inside of. */
internal class AnchorArea(var start: Float = 0f, var end: Float = 0f, var margin: Float = 0f) {
	fun set(start: Float, end: Float, margin: Float) {
		this.start = start
		this.end = end
		this.margin = margin
	}

	/** Whether content [size] long that starts at [at] is inside the margins. */
	fun fits(at: Float, size: Float): Boolean = at >= start + margin && at + size <= end - margin

	/**
	 * Where content [size] long starts that goes last to the edge nearer the middle of the anchor from [anchorStart] to
	 * [anchorEnd]: there if it fits, or else moved the least way inside the margins, or centered in the area if it is at
	 * least as long as the area less its margins.
	 */
	fun nearerEdge(anchorStart: Float, anchorEnd: Float, size: Float): Float = when {
		size >= end - start - 2 * margin -> start + (end - start - size) / 2
		anchorStart + anchorEnd < start + end -> start + margin
		else -> end - margin - size
	}
}

/**
 * Where an anchored overlay's content goes along one axis, as Compose's `DropdownMenuPositionProvider` places a menu: at
 * the first of the places listed for it that is inside the margins of the area, or else at the last, the area's edge
 * nearer the anchor, as [AnchorArea.nearerEdge] places it.
 */
internal object AnchorPlacement {
	/**
	 * Where content [size] long starts across the [Wire.AnchorSide] [side] of the anchor from [anchorStart] to
	 * [anchorEnd]: against that side, against the opposite side, for the top and bottom centered on the anchor's top,
	 * and at the area's edge nearer the anchor, as Compose's `MenuAnchorPosition`s `Above`, `Below`, `Left` and
	 * `Right` list them.
	 */
	fun across(side: Int, anchorStart: Float, anchorEnd: Float, size: Float, area: AnchorArea): Float {
		val after = side == Wire.AnchorSide.RIGHT || side == Wire.AnchorSide.BOTTOM
		val beside = if (after) anchorEnd else anchorStart - size
		val opposite = if (after) anchorStart - size else anchorEnd
		val centered = anchorStart - size / 2
		val vertical = side == Wire.AnchorSide.TOP || side == Wire.AnchorSide.BOTTOM
		return when {
			area.fits(beside, size) -> beside
			area.fits(opposite, size) -> opposite
			vertical && area.fits(centered, size) -> centered
			else -> area.nearerEdge(anchorStart, anchorEnd, size)
		}
	}

	/**
	 * Where content [size] long starts along the side of the anchor from [anchorStart] to [anchorEnd]: lined up with the
	 * anchor as the [Wire.AnchorAlign] [align] says, lined up by its other end if that is its start or its end, and at
	 * the area's edge nearer the anchor.
	 */
	fun along(align: Int, anchorStart: Float, anchorEnd: Float, size: Float, area: AnchorArea): Float {
		val start = anchorStart
		val end = anchorEnd - size
		val lined = when (align) {
			Wire.AnchorAlign.START -> start
			Wire.AnchorAlign.CENTER -> (anchorStart + anchorEnd - size) / 2
			else -> end
		}
		val other = if (align == Wire.AnchorAlign.START) end else start
		return when {
			area.fits(lined, size) -> lined
			align != Wire.AnchorAlign.CENTER && area.fits(other, size) -> other
			else -> area.nearerEdge(anchorStart, anchorEnd, size)
		}
	}

	/**
	 * How far into content from [start] to [end] the point is that faces the anchor from [anchorStart] to [anchorEnd], as
	 * Compose's `calculateTransformOrigin` finds it: the content's start if it is after the anchor, its end if it is
	 * before it, and else the middle of where the two overlap.
	 */
	fun pivot(start: Float, end: Float, anchorStart: Float, anchorEnd: Float): Float = when {
		start >= anchorEnd -> 0f
		end <= anchorStart -> end - start
		else -> (max(anchorStart, start) + min(anchorEnd, end)) / 2 - start
	}
}
