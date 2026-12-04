package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.LineHeightSpan
import android.util.TypedValue
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class TextNodeView(context: Context, override val node: Int) : View(context), NodeView {
	private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)

	/** The text, with [lines] over all of it. */
	private var content = SpannableString("")
	private var weight = 400
	private var italic = false
	private var family = ""
	private var lineHeight = 0f
	private var alignment = Layout.Alignment.ALIGN_NORMAL
	private var wrap = true
	private var ellipsis = false
	private var lineClamp: Int? = null

	/** The width of the widest line of the text when it is broken only where it has line breaks of its own. */
	private var unbroken: Int? = null

	/** The text broken into lines for one width, which is the layout's own. */
	private var layout: StaticLayout? = null

	private val linePixels: Int get() = (lineHeight * paint.textSize).roundToInt()

	private val maxLines: Int get() = if (ellipsis && (!wrap || lineClamp == null)) 1 else lineClamp ?: Int.MAX_VALUE

	/**
	 * Makes each line [linePixels] high, with half of what that is more than the height of the font
	 * above the font and the rest under it, as CSS has it. A layout does not ask this of a last
	 * line that is empty, which is why the height of the text is not taken from its layout.
	 */
	private val lines = LineHeightSpan { _, _, _, _, _, metrics ->
		metrics.ascent -= (linePixels - (metrics.descent - metrics.ascent)) / 2
		metrics.descent = metrics.ascent + linePixels
		metrics.top = metrics.ascent
		metrics.bottom = metrics.descent
	}

	init {
		importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
	}

	fun text(value: String) {
		content = SpannableString(value)
		content.setSpan(lines, 0, value.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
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

	fun weight(value: Float) {
		weight = value.toInt().coerceIn(1, 1000)
		fontChanged()
	}

	fun italic(value: Boolean) {
		italic = value
		fontChanged()
	}

	fun family(value: String) {
		family = value
		fontChanged()
	}

	fun lineHeight(value: Float) {
		lineHeight = value
		contentChanged()
	}

	fun align(value: Int) {
		alignment = when (value) {
			Wire.TextAlign.START -> Layout.Alignment.ALIGN_NORMAL
			Wire.TextAlign.CENTER -> Layout.Alignment.ALIGN_CENTER
			Wire.TextAlign.END -> Layout.Alignment.ALIGN_OPPOSITE
			else -> throw IllegalArgumentException("unknown text alignment $value")
		}
		contentChanged()
	}

	fun wrap(value: Boolean) {
		wrap = value
		contentChanged()
	}

	fun ellipsis(value: Boolean) {
		ellipsis = value
		contentChanged()
	}

	fun lineClamp(value: Int?) {
		lineClamp = value
		contentChanged()
	}

	fun underline(value: Boolean) {
		paint.isUnderlineText = value
		invalidate()
	}

	fun strikethrough(value: Boolean) {
		paint.isStrikeThruText = value
		invalidate()
	}

	/** The width and height of the text broken to fit [maxWidth] pixels, as two floats in a long. */
	fun measure(maxWidth: Float): Long {
		val width = if (wrap || ellipsis) min(unbroken(), floor(maxWidth).toInt()) else unbroken()
		val height = min(layoutFor(width).lineCount, maxLines) * linePixels
		return (width.toFloat().toRawBits().toLong() shl 32) or (height.toFloat().toRawBits().toLong() and 0xFFFF_FFFF)
	}

	override fun onDraw(canvas: Canvas) {
		layoutFor(width).draw(canvas)
	}

	override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
		super.onInitializeAccessibilityNodeInfo(info)
		info.text = content.toString()
	}

	private fun fontChanged() {
		val regular = Typeface.create(family, Typeface.NORMAL)
		paint.typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
			Typeface.create(regular, weight, italic)
		} else {
			// Before API 28 a typeface can be asked for as bold or not, and in no other weight.
			val bold = if (weight >= 600) Typeface.BOLD else Typeface.NORMAL
			Typeface.create(regular, bold or if (italic) Typeface.ITALIC else Typeface.NORMAL)
		}
		contentChanged()
	}

	private fun contentChanged() {
		unbroken = null
		layout = null
		invalidate()
	}

	private fun unbroken(): Int = unbroken ?: ceil(Layout.getDesiredWidth(content, paint)).toInt().also { unbroken = it }

	/** The layout of the text in a node [width] pixels wide. Text that is not cut to that width is as wide as it is. */
	private fun layoutFor(width: Int): StaticLayout {
		val lineWidth = if (wrap || ellipsis) width else max(width, unbroken())
		return layout?.takeIf { it.width == lineWidth }
			?: StaticLayout.Builder.obtain(content, 0, content.length, paint, lineWidth)
				.setAlignment(alignment)
				.setIncludePad(false)
				.setMaxLines(maxLines)
				.setEllipsize(if (ellipsis) TextUtils.TruncateAt.END else null)
				.build()
				.also { layout = it }
	}
}
