package io.github.namecallfilter.gpui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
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
import android.view.ActionMode
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.ImageView
import android.widget.PopupWindow
import coil3.size.Size
import java.text.BreakIterator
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
	NodeView,
	TextFont {
	class InspectionCompanion : NodeInspection<TextNodeView>()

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

	/** Whether a long press selects the word under the finger. */
	private var selectable = false

	/** The part of the text that a long press selected, while one did. */
	private var selection: Selection? = null

	private val longPress = Runnable(::selectWord)

	/** Paints a selection behind its text in the theme's color for highlighted text, as a text view paints one. */
	private val highlight = Paint().apply {
		val attributes = context.obtainStyledAttributes(intArrayOf(android.R.attr.textColorHighlight))
		color = attributes.getColor(0, 0)
		attributes.recycle()
	}

	/**
	 * The text with [lines] and its background over all of it and its style over each of its
	 * runs, or an image in the place of each run that has one. It is made when it is next measured
	 * or drawn: a batch sets the text and then its runs, which may be past the end of the text they
	 * are not of.
	 */
	private var content: SpannableString? = null

	/** The images in [content], or in the last one until it is made again, which load while this view is in a window. */
	private var images = emptyList<InlineImage>()
	override var weight = 400f
		private set
	override var italic = false
		private set
	override var family = ""
		private set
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
		selection?.close()
		textChanged()
		notifyAccessibilityChange(this, AccessibilityEvent.CONTENT_CHANGE_TYPE_TEXT)
	}

	fun runs(value: List<Wire.TextRun>) {
		runs = value
		selection?.close()
		textChanged()
	}

	fun selectable(value: Boolean) {
		selectable = value
		if (!value) selection?.close()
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
		canvas.translate(drawnFrom(layout), 0f)
		val selection = selection
		if (selection == null) layout.draw(canvas) else layout.draw(canvas, selection.path(layout), highlight, 0)
	}

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		for (image in images) image.loaded?.attach()
	}

	override fun onDetachedFromWindow() {
		removeCallbacks(longPress)
		selection?.close()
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

	// A touch that comes down on no range is left to the views around this one, as a link's text leaves it, unless a long
	// press on the text selects it. A touch that comes down on the text ends its selection.
	override fun onTouchEvent(event: MotionEvent): Boolean {
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				selection?.close()
				pressed = rangesAt(event.x, event.y)
				down.set(event.x, event.y)
				if (selectable) postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
				return selectable || pressed.isNotEmpty()
			}
			MotionEvent.ACTION_MOVE -> if (hypot(event.x - down.x, event.y - down.y) > slop) {
				pressed = emptyList()
				removeCallbacks(longPress)
			}
			MotionEvent.ACTION_UP -> {
				removeCallbacks(longPress)
				for (range in pressed) clicked(range)
				pressed = emptyList()
			}
			MotionEvent.ACTION_CANCEL -> {
				removeCallbacks(longPress)
				pressed = emptyList()
			}
		}
		return true
	}

	/** Selects the word that the finger that is down came down on, which has pressed long. */
	private fun selectWord() {
		val layout = layoutFor(width)
		val end = shownEnd(layout)
		if (end == 0) return
		pressed = emptyList()
		val shown = content()
		// A finger on the second half of a word's last letter is nearest the offset after the word, and still on the word.
		var at = min(offsetAt(layout, down.x, down.y), end)
		if (at == end || at > 0 && !Character.isLetterOrDigit(shown[at]) && Character.isLetterOrDigit(shown[at - 1])) at--
		val words = BreakIterator.getWordInstance()
		words.setText(shown.toString())
		val wordEnd = min(words.following(at), end)
		performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
		Selection(words.previous(), wordEnd).show()
	}

	/** How far right of this view's left edge [layout] is drawn: text wider than the view goes past the edge it ends at. */
	private fun drawnFrom(layout: Layout): Float = if (rtl) (width - layout.width).toFloat() else 0f

	/**
	 * Where this view draws the inline image whose run starts at [offset] of the text, with the top and bottom of its line,
	 * or null if it does not draw it, as where its ellipsis or line clamp cuts the text before the image.
	 */
	fun imageBounds(offset: Int): RectF? {
		val layout = layoutFor(width)
		val shown = shownOffset(runs, offset, atStart = true)
		if (shown >= shownEnd(layout)) return null
		val image = content().getSpans(shown, shown + 1, InlineImage::class.java).firstOrNull() ?: return null
		val line = layout.getLineForOffset(shown)
		val edge = drawnFrom(layout) + layout.getPrimaryHorizontal(shown)
		val left = if (layout.isRtlCharAt(shown)) edge - image.width else edge
		return RectF(left, layout.getLineTop(line).toFloat(), left + image.width, layout.getLineBottom(line).toFloat())
	}

	/** Where the text that [layout] draws ends in [content]: where its ellipsis or line clamp cuts it, if it has one. */
	private fun shownEnd(layout: Layout): Int {
		val last = min(layout.lineCount, maxLines) - 1
		return if (layout.getEllipsisCount(last) > 0) layout.getLineStart(last) + layout.getEllipsisStart(last) else layout.getLineEnd(last)
	}

	/** The offset in [content] that is nearest to ([x], [y]) where [layout] is drawn. */
	private fun offsetAt(layout: Layout, x: Float, y: Float): Int =
		layout.getOffsetForHorizontal(layout.getLineForVertical(y.toInt()), x - drawnFrom(layout))

	/**
	 * The indexes in [clickable] of the ranges that are drawn under ([x], [y]), on whichever lines and in whichever
	 * direction each runs. A range is not under a point where an ellipsis cuts it off.
	 */
	private fun rangesAt(x: Float, y: Float): List<Int> {
		if (clickable.isEmpty()) return emptyList()
		val layout = layoutFor(width)
		val left = x - drawnFrom(layout)
		val shownEnd = shownEnd(layout)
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

	/** The theme's text selection handle for [attribute]. */
	private fun selectionHandle(attribute: Int): Drawable {
		val attributes = context.obtainStyledAttributes(intArrayOf(attribute))
		val drawable = checkNotNull(attributes.getDrawable(0)) { "the theme has no text selection handle" }
		attributes.recycle()
		return drawable
	}

	/**
	 * The part of [content] from [start] to [end] that a long press selected, drawn over [highlight], with a handle at each
	 * end that a finger drags to move that end, and Android's floating menu over it, which copies it, shares it or selects
	 * all of the text.
	 */
	private inner class Selection(var start: Int, var end: Int) :
		ActionMode.Callback2(),
		ViewTreeObserver.OnPreDrawListener {
		private val path = Path()
		private val bounds = RectF()
		private val starts = Handle(atStart = true)
		private val ends = Handle(atStart = false)
		private var mode: ActionMode? = null

		/** Where this view is in its window, as the handles were last placed. */
		private val origin = IntArray(2)

		/** The part of the window that this view is seen in. */
		private val seen = Rect()

		fun show() {
			selection = this
			viewTreeObserver.addOnPreDrawListener(this)
			mode = startActionMode(this, ActionMode.TYPE_FLOATING)
			invalidate()
		}

		/** Ends the selection and its menu. */
		fun close() {
			val mode = mode
			if (mode != null) mode.finish() else closed()
		}

		private fun closed() {
			mode = null
			selection = null
			viewTreeObserver.removeOnPreDrawListener(this)
			starts.hide()
			ends.hide()
			invalidate()
		}

		/** The outline of the selection where [layout] draws it. */
		fun path(layout: Layout): Path {
			path.reset()
			layout.getSelectionPath(start, end, path)
			return path
		}

		/** Moves the start of the selection if [atStart], or its end if not, to the offset nearest ([x], [y]), keeping a character selected. */
		fun moveTo(atStart: Boolean, x: Float, y: Float) {
			val layout = layoutFor(width)
			val offset = min(offsetAt(layout, x, y), shownEnd(layout))
			if (atStart) {
				start = min(offset, TextUtils.getOffsetBefore(content(), end))
			} else {
				end = max(offset, TextUtils.getOffsetAfter(content(), start))
			}
			mode?.invalidateContentRect()
			invalidate()
		}

		// The handles and the menu are in windows of their own, which follow this view as it moves.
		override fun onPreDraw(): Boolean {
			val layout = layoutFor(width)
			val x = origin[0]
			val y = origin[1]
			getLocationInWindow(origin)
			if (origin[0] != x || origin[1] != y) mode?.invalidateContentRect()
			val seen = seen.takeIf { getGlobalVisibleRect(it) }
			starts.place(layout, start, seen)
			ends.place(layout, end, seen)
			return true
		}

		override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
			menu.add(Menu.NONE, android.R.id.copy, 0, android.R.string.copy)
			// The platform keeps its own name for sharing out of its public resources, and a device may have none by it.
			val share = Resources.getSystem().getIdentifier("share", "string", "android")
			if (share != 0) menu.add(Menu.NONE, android.R.id.shareText, 1, share)
			menu.add(Menu.NONE, android.R.id.selectAll, 2, android.R.string.selectAll)
			return true
		}

		override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean {
			menu.findItem(android.R.id.selectAll).isVisible = start > 0 || end < shownEnd(layoutFor(width))
			return true
		}

		override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
			val selected = text.substring(textOffset(runs, start), textOffset(runs, end))
			when (item.itemId) {
				android.R.id.copy ->
					context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(null, selected))
				android.R.id.shareText -> {
					val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, selected)
					context.startActivity(Intent.createChooser(send, null))
				}
				android.R.id.selectAll -> {
					start = 0
					end = shownEnd(layoutFor(width))
					mode.invalidate()
					invalidate()
					return true
				}
				else -> return false
			}
			mode.finish()
			return true
		}

		override fun onDestroyActionMode(mode: ActionMode) = closed()

		override fun onGetContentRect(mode: ActionMode, view: View, outRect: Rect) {
			val layout = layoutFor(width)
			path(layout).computeBounds(bounds, true)
			bounds.offset(drawnFrom(layout), 0f)
			bounds.roundOut(outRect)
		}

		/** The handle at the start of the selection if [atStart], or at its end if not, which a finger drags to move that end. */
		private inner class Handle(private val atStart: Boolean) : View.OnTouchListener {
			private val left = selectionHandle(android.R.attr.textSelectHandleLeft)
			private val right = selectionHandle(android.R.attr.textSelectHandleRight)
			private val image = ImageView(context).apply { setOnTouchListener(this@Handle) }
			private val popup = PopupWindow(image, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
				isClippingEnabled = false
				windowLayoutType = WindowManager.LayoutParams.TYPE_APPLICATION_SUB_PANEL
			}

			/** How far right of the handle's left edge the point that it hangs from is. */
			private var hotspot = 0

			/** Where the finger that drags the handle is from the point that the handle hangs from. */
			private val grab = PointF()
			private val screen = IntArray(2)

			/** Hangs the handle from the bottom of the line of [offset] in [layout] where that is in [seen], and hides it where not. */
			fun place(layout: Layout, offset: Int, seen: Rect?) {
				var line = layout.getLineForOffset(offset)
				// The end of a selection that ends with a line is on that line, and not at the start of the next.
				val horizontal = if (!atStart && line > 0 && offset == layout.getLineStart(line)) {
					line--
					if (layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT) layout.getLineLeft(line) else layout.getLineRight(line)
				} else {
					layout.getPrimaryHorizontal(offset)
				}
				val x = origin[0] + (drawnFrom(layout) + horizontal).roundToInt()
				val y = origin[1] + layout.getLineBottom(line)
				if (seen == null || x !in seen.left..seen.right || y - 1 !in seen.top..seen.bottom) {
					popup.dismiss()
					return
				}
				// A handle points away from the selection, as the start of one that runs from left to right points left.
				val drawable = if (atStart == (layout.getParagraphDirection(line) == Layout.DIR_LEFT_TO_RIGHT)) left else right
				if (image.drawable !== drawable) image.setImageDrawable(drawable)
				hotspot = if (drawable === left) drawable.intrinsicWidth * 3 / 4 else drawable.intrinsicWidth / 4
				if (popup.isShowing) {
					popup.update(x - hotspot, y, -1, -1)
				} else {
					popup.showAtLocation(this@TextNodeView, Gravity.NO_GRAVITY, x - hotspot, y)
				}
			}

			fun hide() = popup.dismiss()

			override fun onTouch(view: View, event: MotionEvent): Boolean {
				when (event.actionMasked) {
					MotionEvent.ACTION_DOWN -> {
						grab.set(event.x - hotspot, event.y)
						mode?.hide(ActionMode.DEFAULT_HIDE_DURATION.toLong())
					}
					MotionEvent.ACTION_MOVE -> {
						getLocationOnScreen(screen)
						// The handle hangs from the bottom of a line, and the finger moves the middle of the line above.
						moveTo(atStart, event.rawX - grab.x - screen[0], event.rawY - grab.y - screen[1] - linePixels / 2f)
						mode?.hide(ActionMode.DEFAULT_HIDE_DURATION.toLong())
					}
					MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> mode?.hide(0)
				}
				return true
			}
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
			spanned.setSpan(image ?: runSpan(run, this), start, run.end - taken, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
		val width = pixels(image.width)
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

/** Where [shown], an offset in what a [TextNodeView] draws of a text with [runs], is in the text: [shownOffset] turned around. */
internal fun textOffset(runs: List<Wire.TextRun>, shown: Int): Int {
	var taken = 0
	for (run in runs) {
		if (run.image == null) continue
		if (run.start - taken >= shown) break
		taken += run.end - run.start - OBJECT_REPLACEMENT.length
	}
	return shown + taken
}

/** The typeface of the font [family] in [weight], italic or not: the app's family of that name, else the device's. */
internal fun typeface(family: String, weight: Float, italic: Boolean): Typeface {
	val fontWeight = weight.toInt().coerceIn(1, 1000)
	return Fonts.typeface(family, fontWeight, italic)
		?: Typeface.create(Typeface.create(family, Typeface.NORMAL), fontWeight, italic)
}

/** The font of a text, which a run in another font keeps what it does not change of. */
internal interface TextFont {
	val family: String
	val weight: Float
	val italic: Boolean
}

/** A span that draws a run of a text in another style than the text's own. */
internal interface RunStyle

/**
 * What draws [run] of a text in [font] with what it has of another style than the text's own. Android shapes the
 * letters on each side of a change of font apart, so that only a run in another font is one.
 */
internal fun runSpan(run: Wire.TextRun, font: TextFont): CharacterStyle =
	if (run.fontFamily != null || run.fontWeight != null || run.fontItalic != null) RunFont(run, font) else RunPaint(run)

private class RunPaint(private val run: Wire.TextRun) :
	CharacterStyle(),
	RunStyle {
	override fun updateDrawState(paint: TextPaint) = restyle(paint, run)
}

private class RunFont(private val run: Wire.TextRun, private val font: TextFont) :
	MetricAffectingSpan(),
	RunStyle {
	override fun updateMeasureState(paint: TextPaint) {
		paint.typeface = typeface(run.fontFamily ?: font.family, run.fontWeight ?: font.weight, run.fontItalic ?: font.italic)
	}

	override fun updateDrawState(paint: TextPaint) {
		updateMeasureState(paint)
		restyle(paint, run)
	}
}

/** Gives [paint] what [run] has of another color and of other lines than the text's own. */
private fun restyle(paint: TextPaint, run: Wire.TextRun) {
	run.textColor?.let { paint.color = argb(it) }
	run.textBackground?.let { paint.bgColor = argb(it) }
	run.underline?.let { paint.isUnderlineText = it }
	run.strikethrough?.let { paint.isStrikeThruText = it }
}
