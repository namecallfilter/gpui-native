package io.github.namecallfilter.gpui

import android.graphics.Canvas
import android.view.View

/** The view of a node that shows a drawing. */
internal interface DrawingView : InteractiveView {
	/** Whether the view shows the mirror image of its drawing. */
	var mirrored: Boolean
}

/** Draws with [draw], mirrored about the middle of this view if the view mirrors its drawing. */
internal inline fun <V> V.drawMirrored(canvas: Canvas, draw: (Canvas) -> Unit) where V : View, V : DrawingView {
	if (!mirrored) return draw(canvas)
	val saved = canvas.save()
	canvas.scale(-1f, 1f, width / 2f, 0f)
	draw(canvas)
	canvas.restoreToCount(saved)
}
