package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Region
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
import android.text.style.ClickableSpan
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.ReplacementSpan
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import coil3.size.Size
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal class TextNodeView(
	context: Context,
	override val node: Int,
	private val animatedImages: AnimatedImages,
	/** Reports a tap on the range of [clickableRanges] at this index. */
	private val clicked: (range: Int) -> Unit,
) : View(context),
	NodeView {
	/**
	 * Whether a paragraph with no letter that has a direction runs from right to left, as in Android's own text views. Any
	 * other runs the way its first such letter does.
	 */
	private val rtl get() = layoutDirection == LAYOUT_DIRECTION_RTL

	private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)

	private var text = ""
	private var runs = emptyList<Wire.TextRun>()
	private var background = 0

	/** The parts of [text] that a tap clicks. */
	private var clickable = emptyList<Wire.TextRange>()

	/**
	 * [text] with a [ClickableSpan] over each of [clickable], which accessibility services click it by. An accessibility
	 * service finds the span it clicks by the span's id, so the spans are made again only when the text or the ranges
	 * change.
	 */
	private var accessibleText: CharSequence? = null

	/** The indexes in [clickable] of the ranges that the finger that is down came down on, until it strays past the slop. */
	private var pressed = emptyList<Int>()
	private val down = PointF()
	private val slop = ViewConfiguration.get(context).scaledTouchSlop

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
		accessibleText = null
		textChanged()
		notifyAccessibilityChange(this, AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT)
	}

	fun runs(value: List<Wire.TextRun>) {
		runs = value
		textChanged()
	}

	fun clickableRanges(value: List<Wire.TextRange>) {
		clickable = value
		accessibleText = null
		pressed = emptyList()
		notifyAccessibilityChange(this, AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT)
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
		info.text = accessibleText ?: run {
			if (clickable.isEmpty()) return@run text
			val spanned = SpannableString(text)
			clickable.forEachIndexed { index, range ->
				if (range.start < range.end) spanned.setSpan(RangeSpan(index), range.start, range.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
			}
			spanned
		}.also { accessibleText = it }
	}

	private inner class RangeSpan(private val index: Int) : ClickableSpan() {
		override fun onClick(widget: View) = clicked(index)
	}

	// A touch that comes down on no range is left to the views around this one, as a link's text leaves it.
	override fun onTouchEvent(event: MotionEvent): Boolean {
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				pressed = rangesAt(event.x, event.y)
				down.set(event.x, event.y)
				return pressed.isNotEmpty()
			}
			MotionEvent.ACTION_MOVE -> if (hypot(event.x - down.x, event.y - down.y) > slop) pressed = emptyList()
			MotionEvent.ACTION_UP -> {
				for (range in pressed) clicked(range)
				pressed = emptyList()
			}
			MotionEvent.ACTION_CANCEL -> pressed = emptyList()
		}
		return true
	}

	/**
	 * The indexes in [clickable] of the ranges that are drawn under ([x], [y]), on whichever lines and in whichever
	 * direction each runs. A range is not under a point where an ellipsis cuts it off.
	 */
	private fun rangesAt(x: Float, y: Float): List<Int> {
		if (clickable.isEmpty()) return emptyList()
		val layout = layoutFor(width)
		// As [onDraw] has it, text wider than the view goes past the edge it ends at.
		val left = if (rtl) x - (width - layout.width) else x
		val last = layout.lineCount - 1
		val shownEnd = if (layout.getEllipsisCount(last) > 0) {
			layout.getLineStart(last) + layout.getEllipsisStart(last)
		} else {
			layout.getLineEnd(last)
		}
		val path = Path()
		val region = Region()
		// The path of a range that is broken over lines runs on to the edges of the layout beside them, where nothing is
		// drawn, so a point is tested only against what is drawn of the line it is on.
		val line = layout.getLineForVertical(y.toInt())
		val bounds = Region(
			floor(layout.getLineLeft(line)).toInt(),
			layout.getLineTop(line),
			ceil(layout.getLineRight(line)).toInt(),
			layout.getLineBottom(line),
		)
		val under = ArrayList<Int>()
		clickable.forEachIndexed { index, range ->
			val start = shownOffset(runs, range.start, atStart = true)
			val end = min(shownOffset(runs, range.end, atStart = false), shownEnd)
			if (start >= end) return@forEachIndexed
			path.reset()
			layout.getSelectionPath(start, end, path)
			region.setPath(path, bounds)
			if (region.contains(left.toInt(), y.toInt())) under.add(index)
		}
		return under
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
}

private const val OBJECT_REPLACEMENT = "\uFFFC"

/**
 * Where [offset] of a text is in what a [TextNodeView] draws of it, in which each of [runs] that has an image takes the
 * place of its run as one character. An offset inside such a run is at the start of that character if [atStart], and at
 * its end if not.
 */
internal fun shownOffset(runs: List<Wire.TextRun>, offset: Int, atStart: Boolean): Int {
	var taken = 0
	for (run in runs) {
		if (run.image == null) continue
		if (run.start >= offset) break
		if (run.end > offset) return run.start - taken + if (atStart) 0 else OBJECT_REPLACEMENT.length
		taken += run.end - run.start - OBJECT_REPLACEMENT.length
	}
	return offset - taken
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
