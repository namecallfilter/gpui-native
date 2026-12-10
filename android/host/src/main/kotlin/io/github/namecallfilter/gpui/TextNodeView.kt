package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.ReplacementSpan
import android.util.TypedValue
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import coil3.size.Size
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class TextNodeView(context: Context, override val node: Int, private val animatedImages: AnimatedImages) :
	View(context), NodeView {
	/**
	 * Whether a paragraph with no letter that has a direction runs from right to left, as in Android's own text views. Any
	 * other runs the way its first such letter does.
	 */
	private val rtl get() = layoutDirection == LAYOUT_DIRECTION_RTL

	private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)

	private var text = ""
	private var runs = emptyList<Wire.TextRun>()
	private var background = 0

	/**
	 * The text with [lines] and its background over all of it and its style over each of its
	 * runs, or an image in the place of each run that has one. It is made when it is next measured
	 * or drawn: a batch sets the text and then its runs, which may be past the end of the text they
	 * are not of.
	 */
	private var content: SpannableString? = null

	/** The images in [content], or in the last one until it is made again, which load while this view is in a window. */
	private var images = emptyList<InlineImage>()
	private var weight = 400f
	private var italic = false
	private var family = ""
	private var lineHeight = 0f
	private var alignment = Layout.Alignment.ALIGN_NORMAL
	private var wrap = true
	private var ellipsis = false
	private var lineClamp: Int? = null

	/** [Layout.getDesiredWidth] of the text, rounded up to whole pixels. */
	private var desired: Int? = null

	/** The width of the widest line of the text when it is broken only where it has line breaks of its own. */
	private var unbroken: Int? = null

	/** The text broken into lines for one width, which is the layout's own. */
	private var layout: StaticLayout? = null

	private val linePixels: Int get() = (lineHeight * paint.textSize).roundToInt()

	private val maxLines: Int get() = if (ellipsis && (!wrap || lineClamp == null)) 1 else lineClamp ?: Int.MAX_VALUE

	/**
	 * Makes each line as high as [lineHeight] says, with half of what that is more than the height
	 * of the font above the font and the rest under it, as CSS has it. A layout does not ask this
	 * of a last line that is empty, which is why the height of the text is not taken from its
	 * layout.
	 */
	private val lines = LineHeightSpan { text, start, end, _, _, metrics ->
		val height = heightOfLine(text as Spanned, start, end)
		metrics.ascent -= (height - (metrics.descent - metrics.ascent)) / 2
		metrics.descent = metrics.ascent + height
		metrics.top = metrics.ascent
		metrics.bottom = metrics.descent
	}

	init {
		importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
	}

	fun text(value: String) {
		text = value
		textChanged()
		notifyAccessibilityChange(this, AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT)
	}

	fun runs(value: List<Wire.TextRun>) {
		runs = value
		textChanged()
	}

	val color: Int get() = paint.color

	fun color(argb: Int) {
		paint.color = argb
		invalidate()
	}

	fun background(argb: Int) {
		background = argb
		textChanged()
	}

	fun size(sp: Float) {
		paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)
		contentChanged()
	}

	fun weight(value: Float) {
		weight = value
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

	fun letterSpacing(em: Float) {
		paint.letterSpacing = em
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
		val most = floor(maxWidth).toInt()
		// Where [most] is no more than [desired], the text is laid out in [most] whatever [unbroken] is, which saves the
		// layout that [unbroken] builds.
		val width = if ((wrap || ellipsis) && most <= desired()) most else unbroken()
		val layout = layoutFor(width)
		val content = content()
		val height = (0 until min(layout.lineCount, maxLines)).sumOf { heightOfLine(content, layout.getLineStart(it), layout.getLineEnd(it)) }
		return (width.toFloat().toRawBits().toLong() shl 32) or (height.toFloat().toRawBits().toLong() and 0xFFFF_FFFF)
	}

	/** The height of the line from [start] to [end] of [content]: [linePixels], or that of the highest image on it if that is more. */
	private fun heightOfLine(content: Spanned, start: Int, end: Int): Int =
		content.getSpans(start, end, InlineImage::class.java).fold(linePixels) { height, image -> max(height, image.height) }

	override fun onDraw(canvas: Canvas) {
		val layout = layoutFor(width)
		// Text wider than the view goes past the edge it ends at.
		if (rtl) canvas.translate((width - layout.width).toFloat(), 0f)
		layout.draw(canvas)
	}

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		for (image in images) image.loaded?.attach()
	}

	override fun onDetachedFromWindow() {
		for (image in images) image.loaded?.detach()
		super.onDetachedFromWindow()
	}

	override fun verifyDrawable(who: Drawable): Boolean = super.verifyDrawable(who) || images.any { it.loaded?.drawable === who }

	// The text that an image takes the place of is what is read in its place.
	override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
		super.onInitializeAccessibilityNodeInfo(info)
		info.text = text
	}

	/**
	 * What draws [run] with what it has of another style than the text's own. Android shapes the
	 * letters on each side of a change of font apart, so that only a run in another font is one.
	 */
	private fun span(run: Wire.TextRun): CharacterStyle =
		if (run.fontFamily != null || run.fontWeight != null || run.fontItalic != null) RunFont(run) else RunPaint(run)

	private class RunPaint(private val run: Wire.TextRun) : CharacterStyle() {
		override fun updateDrawState(paint: TextPaint) = restyle(paint, run)
	}

	private inner class RunFont(private val run: Wire.TextRun) : MetricAffectingSpan() {
		override fun updateMeasureState(paint: TextPaint) {
			paint.typeface = typeface(run.fontFamily ?: family, run.fontWeight ?: weight, run.fontItalic ?: italic)
		}

		override fun updateDrawState(paint: TextPaint) {
			updateMeasureState(paint)
			restyle(paint, run)
		}
	}

	/** Has the text drawn again in [families], which gained fonts, if it is in one of them, and returns whether it is. */
	fun fontsAdded(families: Set<String>): Boolean {
		if (family !in families && runs.none { it.fontFamily in families }) return false
		fontChanged()
		return true
	}

	private fun fontChanged() {
		paint.typeface = typeface(family, weight, italic)
		contentChanged()
	}

	private fun textChanged() {
		content = null
		contentChanged()
	}

	private fun contentChanged() {
		desired = null
		unbroken = null
		layout = null
		invalidate()
	}

	private fun content(): SpannableString = content ?: run {
		// An image takes the place of its run as one character, which a layout neither breaks nor
		// cuts in two, where a span over several characters can be split across lines and drawn
		// once on each.
		val shown = StringBuilder(text)
		for (run in runs.asReversed()) if (run.image != null) shown.replace(run.start, run.end, OBJECT_REPLACEMENT)
		val spanned = SpannableString(shown)
		spanned.setSpan(lines, 0, spanned.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
		// A layout draws the background of its paint only behind text that a span styles.
		if (background != 0) spanned.setSpan(BackgroundColorSpan(background), 0, spanned.length, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
		val images = ArrayList<InlineImage>()
		// An image that the text still has is kept, as an animated one would be loaded and played from its start again.
		val before = this.images.toMutableList()
		var taken = 0
		for (run in runs) {
			val start = run.start - taken
			val image = run.image?.let { shown ->
				before.find { it.image == shown }?.also(before::remove)
					?: InlineImage(shown).also { if (isAttachedToWindow) it.loaded?.attach() }
			}
			if (image != null) {
				images.add(image)
				taken += run.end - run.start - OBJECT_REPLACEMENT.length
			}
			spanned.setSpan(image ?: span(run), start, run.end - taken, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
		}
		for (image in before) image.loaded?.detach()
		this.images = images
		content = spanned
		spanned
	}

	private fun desired(): Int = desired ?: ceil(Layout.getDesiredWidth(content(), paint)).toInt().also { desired = it }

	/**
	 * [desired], or a pixel more where a layout breaks the text in that width. Where text with letter spacing is a whole
	 * number of pixels wide, [Layout.getDesiredWidth] can come out a rounding error under that number and a layout's
	 * line breaker a rounding error over it (Android's b/173574230).
	 */
	private fun unbroken(): Int = unbroken ?: run {
		val content = content()
		val ownLines = content.count { it == '\n' } + 1
		val broken = StaticLayout.Builder.obtain(content, 0, content.length, paint, desired()).build().lineCount > ownLines
		if (broken) desired() + 1 else desired()
	}.also { unbroken = it }

	/** The layout of the text in a node [width] pixels wide. Text that is not cut to that width is as wide as it is. */
	private fun layoutFor(width: Int): StaticLayout {
		val lineWidth = if (wrap || ellipsis) width else max(width, unbroken())
		val content = content()
		return layout?.takeIf { it.width == lineWidth }
			?: StaticLayout.Builder.obtain(content, 0, content.length, paint, lineWidth)
				.setAlignment(alignment)
				.setTextDirection(if (rtl) TextDirectionHeuristics.FIRSTSTRONG_RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR)
				.setMaxLines(maxLines)
				.setEllipsize(if (ellipsis) TextUtils.TruncateAt.END else null)
				.build()
				.also { layout = it }
	}

	/**
	 * Draws [image] in the place of its run once it is loaded, and nothing until then: as large as
	 * fits in its size, keeping its ratio, with its middle at the middle of its line.
	 */
	private inner class InlineImage(val image: Wire.InlineImage) : ReplacementSpan() {
		private val width = pixels(image.width)
		val height = pixels(image.height)

		/** The image, unless it has nothing to load. Coil cannot load an image to a size with no area. */
		val loaded = if (image.source.isEmpty() || width <= 0 || height <= 0) {
			null
		} else {
			LoadedImage(this@TextNodeView, animatedImages, image.source, Size(width, height)) { _, drawable ->
				drawable.callback = this@TextNodeView
				invalidate()
			}
		}

		override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, metrics: Paint.FontMetricsInt?): Int = width

		override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
			val image = loaded?.drawable ?: return
			val scale = min(width.toFloat() / image.intrinsicWidth, height.toFloat() / image.intrinsicHeight)
			val drawnWidth = (image.intrinsicWidth * scale).roundToInt()
			val drawnHeight = (image.intrinsicHeight * scale).roundToInt()
			val left = x.roundToInt() + (width - drawnWidth) / 2
			val above = (top + bottom - drawnHeight) / 2
			image.setBounds(left, above, left + drawnWidth, above + drawnHeight)
			image.draw(canvas)
		}
	}

	private fun pixels(dp: Float): Int = (dp * resources.displayMetrics.density).roundToInt()

	private companion object {
		const val OBJECT_REPLACEMENT = "\uFFFC"
	}
}

/** The typeface of the font [family] in [weight], italic or not: the app's family of that name, else the device's. */
internal fun typeface(family: String, weight: Float, italic: Boolean): Typeface {
	val fontWeight = weight.toInt().coerceIn(1, 1000)
	return Fonts.typeface(family, fontWeight, italic)
		?: Typeface.create(Typeface.create(family, Typeface.NORMAL), fontWeight, italic)
}

/** Gives [paint] what [run] has of another color and of other lines than the text's own. */
private fun restyle(paint: TextPaint, run: Wire.TextRun) {
	run.textColor?.let { paint.color = argb(it) }
	run.textBackground?.let { paint.bgColor = argb(it) }
	run.underline?.let { paint.isUnderlineText = it }
	run.strikethrough?.let { paint.isStrikeThruText = it }
}
