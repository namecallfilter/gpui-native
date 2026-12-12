package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.view.View

// Offset by scrollX/scrollY so the focus foreground stays pinned to the viewport like Android's default highlight.
internal class FocusHighlight(context: Context) : DrawableWrapper(selectableItemBackground(context)) {
	override fun draw(canvas: Canvas) {
		val view = callback as? View
		val saved = canvas.save()
		if (view != null) canvas.translate(view.scrollX.toFloat(), view.scrollY.toFloat())
		super.draw(canvas)
		canvas.restoreToCount(saved)
	}
}

private fun selectableItemBackground(context: Context): Drawable? {
	val attributes = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
	try {
		return attributes.getDrawable(0)
	} finally {
		attributes.recycle()
	}
}
