package io.github.namecallfilter.gpui

import android.graphics.Canvas
import android.view.View

internal interface DrawingView : InteractiveView {
	var mirrored: Boolean
}

internal inline fun <V> V.drawMirrored(canvas: Canvas, draw: (Canvas) -> Unit) where V : View, V : DrawingView {
	if (!mirrored) return draw(canvas)
	val saved = canvas.save()
	canvas.scale(-1f, 1f, width / 2f, 0f)
	draw(canvas)
	canvas.restoreToCount(saved)
}
