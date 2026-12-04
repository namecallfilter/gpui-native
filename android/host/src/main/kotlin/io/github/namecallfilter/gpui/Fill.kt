package io.github.namecallfilter.gpui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable

/** A node's fill: one color, and another while the node's view is pressed if the node has one. */
internal class Fill : Drawable() {
	private val paint = Paint()

	/** As `0xAARRGGBB`. */
	var color = Color.TRANSPARENT
		set(value) {
			field = value
			invalidateSelf()
		}

	/** What replaces [color] while the view is pressed, if anything does. */
	var pressedColor: Int? = null
		set(value) {
			field = value
			invalidateSelf()
		}

	/** Whether the fill draws nothing, pressed or not. */
	val isClear: Boolean get() = Color.alpha(color) == 0 && pressedColor == null

	// A view tells its background each change of its state only if the background is stateful, and
	// draws it again when `onStateChange` returns true.
	override fun isStateful(): Boolean = true

	override fun onStateChange(state: IntArray): Boolean = pressedColor != null

	override fun draw(canvas: Canvas) {
		paint.color = pressedColor?.takeIf { android.R.attr.state_pressed in state } ?: color
		if (paint.alpha != 0) canvas.drawRect(bounds, paint)
	}

	override fun setAlpha(alpha: Int) = Unit

	override fun setColorFilter(colorFilter: ColorFilter?) = Unit

	@Deprecated("Deprecated in Java")
	override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
