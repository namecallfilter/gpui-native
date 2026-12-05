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
 * holds the touch, as [GpuiView.childAt] finds it. Android asks a view's touch delegate in [View.onTouchEvent], which
 * a parent is given a touch in only once none of its children took it.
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
			// A child drawn where the touch went down did not take it, and keeps it from the others.
			gpui.childAt(parent, point)?.takeIf { !holds(it, point) }.also { target = it }
		} else {
			target?.takeIf { gpui.toChild(parent, it, point) }
		} ?: return false
		if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) target = null
		val passed = MotionEvent.obtain(event)
		// As Android's own touch delegate does, a touch in the box is passed to the child within its bounds, at the
		// nearest point of them, and one that strays out of the box past the slop outside them, which unpresses it.
		if (inside(child, point, slop)) {
			passed.setLocation(point[0].coerceIn(0f, child.width - 1f), point[1].coerceIn(0f, child.height - 1f))
		} else {
			passed.setLocation(-2 * slop, -2 * slop)
		}
		val taken = child.dispatchTouchEvent(passed)
		passed.recycle()
		if (action == MotionEvent.ACTION_DOWN && !taken) target = null
		return taken
	}

	@RequiresApi(Build.VERSION_CODES.Q)
	override fun getTouchDelegateInfo(): TouchDelegateInfo {
		val targets = ArrayMap<Region, View>()
		for (index in 0 until parent.childCount) {
			val child = parent.getChildAt(index)
			val box = touchBox(child) ?: continue
			box.offset(child.left - parent.scrollX, child.top - parent.scrollY)
			targets[Region(box)] = child
		}
		// Android takes no info that passes nothing on.
		if (targets.isEmpty()) targets[Region()] = parent
		return TouchDelegateInfo(targets)
	}

	/** Whether [point], in [child]'s coordinates, is in the child's own bounds. */
	private fun holds(child: View, point: FloatArray): Boolean =
		point[0] >= 0 && point[0] < child.width && point[1] >= 0 && point[1] < child.height

	/** Whether [point], in [child]'s coordinates, is in its box, or in its box for touches if it is larger, grown by [slop]. */
	private fun inside(child: View, point: FloatArray, slop: Float): Boolean {
		val box = touchBox(child) ?: Rect(0, 0, child.width, child.height)
		return point[0] >= box.left - slop && point[0] < box.right + slop && point[1] >= box.top - slop &&
			point[1] < box.bottom + slop
	}
}

/** The box, in [view]'s coordinates, that it takes touches in, if it is larger than the view. */
internal fun touchBox(view: View): Rect? {
	val target = (view as? InteractiveView)?.touchTarget ?: return null
	val x = max(0f, (target - view.width) / 2)
	val y = max(0f, (target - view.height) / 2)
	if (x == 0f && y == 0f) return null
	return Rect(floor(-x).toInt(), floor(-y).toInt(), ceil(view.width + x).toInt(), ceil(view.height + y).toInt())
}

/**
 * How far [point], in [view]'s coordinates and outside it, is from the view, if it is in the view's box for touches,
 * and infinity if it is not.
 */
internal fun touchDistance(view: View, point: FloatArray): Float {
	val box = touchBox(view) ?: return Float.POSITIVE_INFINITY
	if (point[0] < box.left || point[0] >= box.right || point[1] < box.top || point[1] >= box.bottom) {
		return Float.POSITIVE_INFINITY
	}
	return hypot(max(max(-point[0], point[0] - view.width), 0f), max(max(-point[1], point[1] - view.height), 0f))
}
