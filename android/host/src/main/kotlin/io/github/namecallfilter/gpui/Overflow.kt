package io.github.namecallfilter.gpui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View

/**
 * What the view of a node does with what is in it past its bounds, by the node's [Wire.Overflow] along each axis. A view
 * that cuts it along either axis cuts it along both, to a rectangle, as GPUI's `Style::overflow_mask` does: the view's
 * bounds, inset by its border where the border has a color, on every edge when both axes cut, and only on the edges of
 * the axis that does not when one does. The rectangle has no corners, and the view's own shadow, which its parent
 * draws, is not cut.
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

	val cuts: Boolean get() = x != Wire.Overflow.VISIBLE || y != Wire.Overflow.VISIBLE

	private val mask = RectF()

	/** Cuts what [canvas] draws next to the rectangle, which it does only while the view [cuts]. */
	fun clip(canvas: Canvas) {
		mask.set(0f, 0f, view.width.toFloat(), view.height.toFloat())
		val box = view.background as? Box
		if (box != null && Color.alpha(box.borderColor) != 0) {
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

/** Draws the children of this view with [dispatchDraw], cut as [overflow] says. */
internal inline fun View.dispatchDrawCut(canvas: Canvas, overflow: Overflow, dispatchDraw: (Canvas) -> Unit) {
	if (!overflow.cuts) return dispatchDraw(canvas)
	val saved = canvas.save()
	overflow.clip(canvas)
	dispatchDraw(canvas)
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
