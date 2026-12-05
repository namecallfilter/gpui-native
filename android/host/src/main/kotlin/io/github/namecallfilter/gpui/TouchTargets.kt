package io.github.namecallfilter.gpui

import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.util.ArrayMap
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo.TouchDelegateInfo
import androidx.annotation.RequiresApi
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max

/**
 * Passes a touch on [parent] that none of its children takes to the child whose box for touches, larger than it,
 * holds the touch, as [GpuiView.childAt] finds it, at the nearest point of the child's bounds. Android asks a view's
 * touch delegate in [View.onTouchEvent], which a parent is given a touch in only once none of its children took it.
 */
internal class TouchTargets(private val parent: ViewGroup, private val gpui: GpuiView) : TouchDelegate(Rect(), parent) {
	/** The child that the touch going on was passed to when it went down. */
	private var target: View? = null
	private val point = FloatArray(2)
	private val slop = ViewConfiguration.get(parent.context).scaledTouchSlop.toFloat()

	override fun onTouchEvent(event: MotionEvent): Boolean {
		point[0] = event.x
		point[1] = event.y
		val action = event.actionMasked
		val child = if (action == MotionEvent.ACTION_DOWN) {
			gpui.childAt(parent, point).also { target = it }
		} else {
			passedOn()
		} ?: return false
		if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) target = null
		val passed = MotionEvent.obtain(event)
		// As Android's own touch delegate does, a touch that strays out of the box past the slop is passed on outside
		// the child's bounds, which unpresses it.
		if (action == MotionEvent.ACTION_DOWN || inBox(child, point, slop)) {
			passed.setLocation(clamp(point[0], child.width), clamp(point[1], child.height))
		} else {
			passed.setLocation(-2 * slop, -2 * slop)
		}
		val taken = child.dispatchTouchEvent(passed)
		passed.recycle()
		if (action == MotionEvent.ACTION_DOWN && !taken) target = null
		return taken
	}

	/**
	 * The child that the touch going on is passed to, with [point] moved into its coordinates, or none once it has
	 * left [parent], which cancels the touch on it as removing a view does.
	 */
	private fun passedOn(): View? {
		val child = target ?: return null
		if (child.parent === parent && gpui.toChild(parent, child, point)) return child
		target = null
		val cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
		child.dispatchTouchEvent(cancel)
		cancel.recycle()
		return null
	}

	@RequiresApi(Build.VERSION_CODES.Q)
	override fun getTouchDelegateInfo(): TouchDelegateInfo {
		val targets = ArrayMap<Region, View>()
		val bounds = Rect(parent.scrollX, parent.scrollY, parent.scrollX + parent.width, parent.scrollY + parent.height)
		for (index in 0 until parent.childCount) {
			val child = parent.getChildAt(index)
			if (child.visibility != View.VISIBLE) continue
			val box = touchBox(child) ?: continue
			box.offset(child.left, child.top)
			if (!box.intersect(bounds)) continue
			box.offset(-parent.scrollX, -parent.scrollY)
			targets[Region(box)] = child
		}
		// Android takes no info that passes nothing on.
		if (targets.isEmpty()) targets[Region()] = parent
		return TouchDelegateInfo(targets)
	}
}

/** How far a view [size] across that takes touches across [target] takes them past each of its sides. */
private fun growth(target: Float, size: Int): Float = max(0f, (target - size) / 2)

/** [at], moved into a view [size] across, as a touch passed on to it is. */
internal fun clamp(at: Float, size: Int): Float = at.coerceIn(0f, size - 1f)

/** The box, in [view]'s coordinates, that it takes touches in, if it is larger than the view. A view of no size takes none. */
internal fun touchBox(view: View): Rect? {
	val target = (view as? InteractiveView)?.touchTarget ?: return null
	if (view.width == 0 || view.height == 0) return null
	val x = growth(target, view.width)
	val y = growth(target, view.height)
	if (x == 0f && y == 0f) return null
	return Rect(floor(-x).toInt(), floor(-y).toInt(), ceil(view.width + x).toInt(), ceil(view.height + y).toInt())
}

/** Whether [point], in [view]'s coordinates, is in the view's box for touches, grown by [slop]. */
private fun inBox(view: View, point: FloatArray, slop: Float): Boolean {
	val target = (view as? InteractiveView)?.touchTarget ?: 0f
	val x = growth(target, view.width) + slop
	val y = growth(target, view.height) + slop
	return point[0] >= -x && point[0] < view.width + x && point[1] >= -y && point[1] < view.height + y
}

/**
 * How far [point], in [view]'s coordinates and outside it, is from the view, if it is in the view's box for touches,
 * and infinity if it is not.
 */
internal fun touchDistance(view: View, point: FloatArray): Float {
	if (view !is InteractiveView || view.width == 0 || view.height == 0 || !inBox(view, point, 0f)) {
		return Float.POSITIVE_INFINITY
	}
	return hypot(max(max(-point[0], point[0] - view.width), 0f), max(max(-point[1], point[1] - view.height), 0f))
}
