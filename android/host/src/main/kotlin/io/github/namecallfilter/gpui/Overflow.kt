package io.github.namecallfilter.gpui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup

/**
 * What the view of a node does with what it draws past its bounds, by the node's [Wire.Overflow] along each axis. A view
 * that cuts it along either axis cuts it along both, to a rectangle, as GPUI's `Style::overflow_mask` does: the view's
 * bounds, inset by its border where the border has a color and is not an overlay, on every edge when both axes cut, and
 * only on the edges of the axis that does not when one does. The rectangle has no corners, and the view's own shadow,
 * which its parent draws, is not cut.
 */
internal class Overflow(private val view: View) {
	var x = Wire.Overflow.VISIBLE
		set(value) {
			field = value
			view.invalidate()
		}

	var y = Wire.Overflow.VISIBLE
		set(value) {
			field = value
			view.invalidate()
		}

	/** Whether the view's border is an overlay, which takes no room and so does not inset the cut. */
	var borderOverlay = false
		set(value) {
			field = value
			view.invalidate()
		}

	val cuts: Boolean get() = x != Wire.Overflow.VISIBLE || y != Wire.Overflow.VISIBLE

	private val mask = RectF()

	/** Cuts what [canvas] draws next to the rectangle, which it does only while the view [cuts]. */
	fun clip(canvas: Canvas) {
		mask.set(0f, 0f, view.width.toFloat(), view.height.toFloat())
		val box = view.background as? Box
		if (box != null && !borderOverlay && Color.alpha(box.borderColor) != 0) {
			if (x == Wire.Overflow.VISIBLE || y != Wire.Overflow.VISIBLE) {
				mask.left += box.borderWidth(Box.LEFT)
				mask.right -= box.borderWidth(Box.RIGHT)
			}
			if (y == Wire.Overflow.VISIBLE || x != Wire.Overflow.VISIBLE) {
				mask.top += box.borderWidth(Box.TOP)
				mask.bottom -= box.borderWidth(Box.BOTTOM)
			}
		}
		canvas.clipRect(mask)
	}
}

/** The view of a node whose [Overflow] cuts what the view draws: what is in it, or the image it shows. */
internal interface OverflowView {
	val overflow: Overflow
}

/** Draws what this view shows with [draw], cut as [overflow] says. */
internal inline fun View.drawCut(canvas: Canvas, overflow: Overflow, draw: (Canvas) -> Unit) {
	if (!overflow.cuts) return draw(canvas)
	val saved = canvas.save()
	overflow.clip(canvas)
	draw(canvas)
	canvas.restoreToCount(saved)
}

/**
 * Draws the children of this view, which scrolls them, with [dispatchDraw], cut to where the view is, as a node that
 * scrolls and a list cut what is in them.
 */
internal inline fun View.dispatchDrawInBounds(canvas: Canvas, dispatchDraw: (Canvas) -> Unit) {
	val saved = canvas.save()
	canvas.clipRect(scrollX, scrollY, scrollX + width, scrollY + height)
	dispatchDraw(canvas)
	canvas.restoreToCount(saved)
}

/**
 * Whether a child of this view is in sight, given whether `ViewGroup.getChildVisibleRect` found it [visible] at [rect]
 * in the window, once [rect] is also cut where the nearest view at or above this one that cuts what is in it ends.
 * Android cuts a view's visible rect where an ancestor ends only if the ancestor's parent clips its children, and no
 * view here does, so without this, accessibility services would take what a list or a scroll view has moved out of
 * sight to be shown.
 */
internal fun ViewGroup.inSight(visible: Boolean, rect: Rect): Boolean {
	if (!visible) return false
	var view: View = this
	while (!view.cutsChildren) view = view.parent as? View ?: return true
	val sight = Rect()
	return view.getGlobalVisibleRect(sight) && rect.intersect(sight)
}

private val View.cutsChildren: Boolean
	get() = when (this) {
		is ScrollYView, is ScrollXView, is ListView -> true
		is OverflowView -> overflow.cuts
		else -> false
	}
