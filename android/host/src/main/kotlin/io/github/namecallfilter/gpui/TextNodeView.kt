package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import java.text.BreakIterator
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

internal class TextNodeView(context: Context) : View(context) {
	private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
	private var text = ""

	/** The text broken into lines for one width, which is the layout's own. */
	private var layout: StaticLayout? = null
	private var longestWord: Float? = null

	init {
		importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
	}

	fun text(value: String) {
		text = value
		contentChanged()
	}

	fun color(argb: Int) {
		paint.color = argb
		invalidate()
	}

	fun size(sp: Float) {
		paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)
		contentChanged()
	}

	/**
	 * The width and height of the text when it may be [maxWidth] pixels wide, as two floats in a
	 * long. Text is never narrower than its longest word.
	 */
	fun measure(maxWidth: Float): Long {
		val unbroken = ceil(Layout.getDesiredWidth(text, paint))
		val width = if (unbroken <= maxWidth) unbroken else max(floor(maxWidth), longestWord())
		val height = layoutFor(width.toInt()).height.toFloat()
		return (width.toRawBits().toLong() shl 32) or (height.toRawBits().toLong() and 0xFFFF_FFFF)
	}

	override fun onDraw(canvas: Canvas) {
		layoutFor(width).draw(canvas)
	}

	override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
		super.onInitializeAccessibilityNodeInfo(info)
		info.text = text
	}

	private fun contentChanged() {
		layout = null
		longestWord = null
		invalidate()
	}

	private fun layoutFor(width: Int): StaticLayout =
		layout?.takeIf { it.width == width }
			?: StaticLayout.Builder.obtain(text, 0, text.length, paint, width).build().also { layout = it }

	private fun longestWord(): Float =
		longestWord ?: run {
			val breaks = BreakIterator.getLineInstance()
			breaks.setText(text)
			var longest = 0f
			var start = breaks.first()
			var end = breaks.next()
			while (end != BreakIterator.DONE) {
				longest = max(longest, paint.measureText(text.substring(start, end).trimEnd()))
				start = end
				end = breaks.next()
			}
			ceil(longest).also { longestWord = it }
		}
}
