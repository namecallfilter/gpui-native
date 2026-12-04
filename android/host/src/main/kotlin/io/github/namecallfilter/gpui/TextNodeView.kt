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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min

internal class TextNodeView(context: Context, override val node: Int) : View(context), NodeView {
	private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
	private var text = ""

	/** The text broken into lines for one width, which is the layout's own. */
	private var layout: StaticLayout? = null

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

	/** The width and height of the text broken to fit [maxWidth] pixels, as two floats in a long. */
	fun measure(maxWidth: Float): Long {
		val width = min(ceil(Layout.getDesiredWidth(text, paint)), floor(maxWidth))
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
		invalidate()
	}

	private fun layoutFor(width: Int): StaticLayout =
		layout?.takeIf { it.width == width }
			?: StaticLayout.Builder.obtain(text, 0, text.length, paint, width).build().also { layout = it }
}
