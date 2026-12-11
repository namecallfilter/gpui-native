package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.TextView
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The view of a text input: Android's own editor, with no background of its own, inside the insets
 * that [GpuiView] gives it once the nodes are laid out.
 */
internal class TextInputView(context: Context, override val node: Int, private val host: GpuiView) :
	EditText(context),
	InteractiveView,
	TextFont {
	class InspectionCompanion : NodeInspection<TextInputView>()

	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false

	/** How many times the user has edited the text since the app last set it, plus the revision the app based that on. */
	private var revision = 0

	/** Whether the text is being set by the app, or set again as it is by Android, which is not an edit of the user's. */
	private var setting = false

	/** What the app last heard is selected, from a report of the user's or from a set of its own, its start no later than its end. */
	private var heardStart = 0
	private var heardEnd = 0

	/** Whether the view is made. [TextView]'s constructor selects in its text before this class has its fields. */
	private var made = false

	override var weight = 400f
		private set
	override var italic = false
		private set
	override var family = ""
		private set
	private var lineScale = 0f
	private var multiLine = false

	/** The most lines that an input of several lines grows to, or none. */
	private var lineClamp: Int? = null

	/** The pattern that [mask] formats the text to, or none if it is empty. */
	private var mask = ""

	/** Whether the input method is in a batch of edits, at whose end the text is formatted to the [mask]. */
	private var batching = false

	/** The runs of the text in another style than its own, of the text that the app last heard of. */
	private var runs = emptyList<Wire.TextRun>()

	/** The type of input of the input's kind, to which [inputTypeChanged] adds the rest. */
	private var kindType = InputType.TYPE_CLASS_TEXT
	private var readOnly = false
	private var horizontalGravity = Gravity.START

	/** The type that the view was last given, which it does not say while it is read only. */
	private var givenType = inputType

	/** Whether Enter starts a line, which it does only in an input of text of several lines. */
	private val startsLines: Boolean
		get() = multiLine && kindType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT

	/** The color the app gave the hint, without which it is in the text's color at [HINT_ALPHA] of its opacity. */
	private var givenHintColor: Int? = null

	/** The color the app gave the background of selected text, without which it is the text's color at [HIGHLIGHT_ALPHA] of its opacity. */
	private var givenSelectionColor: Int? = null

	/** The color the app gave the cursor and the selection handles, without which they are in the text's color. */
	private var givenCursorColor: Int? = null

	/** The theme's cursor and selection handles, drawn in the cursor's color. */
	private val cursor = Cursor(this)

	/** How far in from each edge the node's padding and border reach, in pixels. */
	private val insets = Rect()

	/** How much higher than the font each line is, in pixels, or lower where it is less than 0. */
	private var spacing = 0

	/** Whether the on-screen keyboard is to show once the input method has taken this view's input. */
	private var keyboardWanted = false

	init {
		background = null
		includeFontPadding = false
		addTextChangedListener(object : TextWatcher {
			override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit

			override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit

			override fun afterTextChanged(text: Editable) {
				if (setting) return
				// An input method puts the cursor where its edit ends once it has made the edit, so the text is formatted once
				// its batch of edits ends.
				if (!batching) formatted()
				edited()
			}
		})
		setOnEditorActionListener { _, action, event ->
			when {
				// The action key of the on-screen keyboard. Unless the listener takes the action,
				// Android moves focus for `NEXT` and `PREVIOUS` and hides the keyboard for `DONE`, and
				// for any other action sends an Enter key that does one or the other.
				event == null -> {
					host.textSubmitted(node, revision, text.toString())
					action != EditorInfo.IME_ACTION_NEXT &&
						action != EditorInfo.IME_ACTION_PREVIOUS &&
						action != EditorInfo.IME_ACTION_DONE
				}
				// The Enter key in an input of several lines, which starts a line.
				startsLines -> false
				// The Enter key in an input of one line does what the action key does. The listener is
				// asked again when it comes up if it takes the key when it goes down.
				else -> {
					if (event.action == KeyEvent.ACTION_DOWN) onEditorAction(imeOptions and EditorInfo.IME_MASK_ACTION)
					true
				}
			}
		}
		made = true
	}

	/**
	 * Sets the text to [text] and selects [selection] of it if [forced] or if the user has not edited
	 * it since the app heard of revision [base], and makes [base] the text's revision. A text that is
	 * the one the input has is left alone, with what the keyboard is composing in it.
	 */
	fun set(base: Int, forced: Boolean, text: String, selection: Wire.TextRange) {
		if (!forced && base != revision) return
		revision = base
		val changed = !this.text.contentEquals(text)
		setting {
			if (changed) setText(text)
			setSelection(selection.start, selection.end)
		}
		if (changed) restyle()
		heard()
		if (formatted()) edited()
	}

	/** Tells the app that the text is edited, as it is now. */
	private fun edited() {
		revision++
		heard()
		host.textEdited(node, revision, text.toString(), heardStart, heardEnd)
	}

	/** Formats the text to [value] from now on, and at once unless the keyboard is composing in it. */
	fun mask(value: String) {
		mask = value
		if (formatted()) edited()
	}

	override fun onBeginBatchEdit() {
		batching = true
	}

	override fun onEndBatchEdit() {
		batching = false
		if (formatted()) edited()
	}

	/** Formats the text to the [mask], unless the keyboard is composing in it, and returns whether that changed it. */
	private fun formatted(): Boolean {
		val text = text
		if (mask.isEmpty() || BaseInputConnection.getComposingSpanStart(text) != -1) return false
		val shown = masked(mask, text, selectionEnd)
		if (text.contentEquals(shown.text)) return false
		// The key listener filters what goes in the text, and one for numbers takes out the mask's own characters.
		val filters = text.filters
		text.filters = emptyArray()
		setting {
			text.replace(0, text.length, shown.text)
			setSelection(shown.cursor)
		}
		text.filters = filters
		restyle()
		return true
	}

	/** Draws [value], the runs of the text that the app last heard of, over as much of the text as there still is. */
	fun runs(value: List<Wire.TextRun>) {
		runs = value
		restyle()
	}

	/** Gives the text a span for each of its [runs], in the place of the ones it had. */
	private fun restyle() {
		val text = text
		for (span in text.getSpans(0, text.length, RunStyle::class.java)) text.removeSpan(span)
		for (run in runs) {
			val end = min(run.end, text.length)
			if (run.start < end) text.setSpan(runSpan(run, this), run.start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
		}
	}

	// TextView tells of each change of the selection: the user's own, and those of the user's edits and the app's sets,
	// which an edit's report and the set tell of.
	override fun onSelectionChanged(selStart: Int, selEnd: Int) {
		super.onSelectionChanged(selStart, selEnd)
		if (!made || setting || min(selStart, selEnd) == heardStart && max(selStart, selEnd) == heardEnd) return
		heard()
		host.textSelected(node, revision, heardStart, heardEnd)
	}

	/** Records the selection as what the app hears of, its start no later than its end. */
	private fun heard() {
		heardStart = min(selectionStart, selectionEnd)
		heardEnd = max(selectionStart, selectionEnd)
	}

	val color: Int get() = currentTextColor

	fun color(argb: Int) {
		setTextColor(argb)
		textColorsChanged()
	}

	fun hintColor(argb: Int?) {
		givenHintColor = argb
		textColorsChanged()
	}

	fun selectionColor(argb: Int?) {
		givenSelectionColor = argb
		textColorsChanged()
	}

	fun cursorColor(argb: Int?) {
		givenCursorColor = argb
		textColorsChanged()
	}

	/** Gives the hint, the background of selected text, the cursor and the handles the app's colors, or those of the text's color. */
	private fun textColorsChanged() {
		val text = currentTextColor
		setHintTextColor(givenHintColor ?: text.atOpacity(HINT_ALPHA))
		highlightColor = givenSelectionColor ?: text.atOpacity(HIGHLIGHT_ALPHA)
		cursor.give(this, givenCursorColor ?: text)
	}

	fun size(sp: Float) {
		setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
		lineHeightChanged()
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
		lineScale = value
		lineHeightChanged()
	}

	fun align(value: Int) {
		horizontalGravity = when (value) {
			Wire.TextAlign.START -> Gravity.START
			Wire.TextAlign.CENTER -> Gravity.CENTER_HORIZONTAL
			Wire.TextAlign.END -> Gravity.END
			else -> throw IllegalArgumentException("unknown text alignment $value")
		}
		gravityChanged()
	}

	fun hint(value: String) {
		hint = value
	}

	/** Gives the input the autofill hints that [value] names, each after a space but the first, or none if it is empty. */
	fun autofillHints(value: String) {
		setAutofillHints(*value.split(' ').filter(String::isNotEmpty).toTypedArray())
	}

	fun multiLine(value: Boolean) {
		multiLine = value
		inputTypeChanged()
		gravityChanged()
	}

	/** Has an input of several lines grow with its text to [value] lines, or to all of them with none, and scroll past them. */
	fun lineClamp(value: Int?) {
		lineClamp = value
	}

	fun inputType(value: Int) {
		kindType = when (value) {
			Wire.InputType.TEXT -> InputType.TYPE_CLASS_TEXT
			Wire.InputType.PASSWORD -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
			Wire.InputType.EMAIL -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
			Wire.InputType.NUMBER -> InputType.TYPE_CLASS_NUMBER
			Wire.InputType.PHONE -> InputType.TYPE_CLASS_PHONE
			Wire.InputType.URI -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
			else -> throw IllegalArgumentException("unknown input type $value")
		}
		inputTypeChanged()
		gravityChanged()
	}

	fun readOnly(value: Boolean) {
		readOnly = value
		inputTypeChanged()
	}

	/** Takes no touch, focus or edit if [value]. Android takes focus from a view that it disables. */
	fun disabled(value: Boolean) {
		isEnabled = !value
	}

	fun imeAction(value: Int) {
		imeOptions = when (value) {
			Wire.ImeAction.DONE -> EditorInfo.IME_ACTION_DONE
			Wire.ImeAction.GO -> EditorInfo.IME_ACTION_GO
			Wire.ImeAction.NEXT -> EditorInfo.IME_ACTION_NEXT
			Wire.ImeAction.PREVIOUS -> EditorInfo.IME_ACTION_PREVIOUS
			Wire.ImeAction.SEARCH -> EditorInfo.IME_ACTION_SEARCH
			Wire.ImeAction.SEND -> EditorInfo.IME_ACTION_SEND
			else -> throw IllegalArgumentException("unknown IME action $value")
		}
	}

	/**
	 * Shows the on-screen keyboard for this view, which has input focus, at once if the input method
	 * takes its input already and once it does if not.
	 */
	fun showKeyboard() {
		val methods = context.getSystemService(InputMethodManager::class.java)
		if (methods.isActive(this)) methods.showSoftInput(this, 0) else keyboardWanted = true
	}

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	// The input method asks a view for its connection once it takes the view's input, and refuses to
	// show the keyboard for a view whose input it has yet to take.
	override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
		val connection = super.onCreateInputConnection(outAttrs)
		if (keyboardWanted) {
			keyboardWanted = false
			post { context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) }
		}
		return connection
	}

	override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
		super.onFocusChanged(focused, direction, previouslyFocusedRect)
		if (!focused) keyboardWanted = false
	}

	/** Shows the text [left], [top], [right] and [bottom] pixels in from its edges. */
	fun inset(left: Int, top: Int, right: Int, bottom: Int) {
		insets.set(left, top, right, bottom)
		paddingChanged()
	}

	/** The width and height of the text and the hint inside the node's padding, as two floats in a long, in [maxWidth] pixels. */
	fun measure(maxWidth: Float): Long {
		val horizontal = insets.left + insets.right
		val vertical = insets.top + insets.bottom
		val widthSpec = if (maxWidth.isFinite()) {
			MeasureSpec.makeMeasureSpec(floor(maxWidth).toInt() + horizontal, MeasureSpec.AT_MOST)
		} else {
			MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
		}
		measure(widthSpec, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
		val width = (measuredWidth - horizontal).toFloat()
		val height = ((clampedHeight() ?: measuredHeight) - vertical).toFloat()
		return (width.toRawBits().toLong() shl 32) or (height.toRawBits().toLong() and 0xFFFF_FFFF)
	}

	/**
	 * The height of an input of several lines that has more of them than its [lineClamp]: as high as if the lines it shows
	 * were all it had, inside its padding. Android's own limit keeps the spacing under the last line it shows, which it
	 * adds only between lines.
	 */
	private fun clampedHeight(): Int? {
		val clamp = lineClamp?.takeIf { startsLines } ?: return null
		val layout = layout?.takeIf { it.lineCount > clamp } ?: return null
		return layout.getLineTop(clamp) - spacing + totalPaddingTop + totalPaddingBottom
	}

	/** Gives the view the frame of its node, whose size is the one it was measured to. */
	fun place(x: Int, y: Int, width: Int, height: Int) {
		measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
		layout(x, y, x + width, y + height)
	}

	private fun inputTypeChanged() {
		val type = if (startsLines) kindType or InputType.TYPE_TEXT_FLAG_MULTI_LINE else kindType
		if (type == givenType && readOnly == (keyListener == null)) return
		val start = selectionStart
		val end = selectionEnd
		// Android sets the text again as it is to show it as the new type, which moves the cursor to
		// its start, and gives an input of passwords a monospace font. It tells that the text was a
		// password from the type it had, which is none while it is read only. A view with no key
		// listener is a text that is not edited, which can still be selected once it is selectable.
		// The input keeps that once it is no longer read only: making the view not selectable would
		// also make it not focusable.
		setting {
			if (keyListener == null) inputType = givenType
			inputType = type
			if (readOnly) {
				keyListener = null
				setTextIsSelectable(true)
			}
		}
		setSelection(start, end)
		givenType = type
		fontChanged()
	}

	/**
	 * The cursor and the selection handles that a view was made with. Android
	 * draws the first cursor that a view is given, so the view is given one that shows another.
	 */
	private class Cursor(view: TextView) {
		private val cursor = view.textCursorDrawable
		private val shownCursor = cursor?.let { InsetDrawable(it, 0) }
		private val handle = view.textSelectHandle
		private val left = view.textSelectHandleLeft
		private val right = view.textSelectHandleRight

		/** The color the view's drawables are in, if it was given them. */
		private var color: Int? = null

		init {
			view.textCursorDrawable = shownCursor
		}

		/** Gives [view] these drawables in [argb], unless it has them in it. */
		fun give(view: TextView, argb: Int) {
			if (argb == color) return
			color = argb
			shownCursor?.drawable = cursor?.inColor(view, argb)
			handle?.let { view.setTextSelectHandle(it.inColor(view, argb)) }
			left?.let { view.setTextSelectHandleLeft(it.inColor(view, argb)) }
			right?.let { view.setTextSelectHandleRight(it.inColor(view, argb)) }
		}

		private fun Drawable.inColor(view: TextView, argb: Int): Drawable =
			constantState!!.newDrawable(view.resources).mutate().apply { setTint(argb) }
	}

	private inline fun setting(change: () -> Unit) {
		setting = true
		try {
			change()
		} finally {
			setting = false
		}
	}

	private fun gravityChanged() {
		gravity = horizontalGravity or if (startsLines) Gravity.TOP else Gravity.CENTER_VERTICAL
	}

	/** Has the input drawn again in [families], which gained fonts, if it or one of its runs is in one of them, and returns whether one is. */
	fun fontsAdded(families: Set<String>): Boolean {
		val own = family in families
		val ofRuns = runs.any { it.fontFamily in families }
		if (own) fontChanged()
		if (ofRuns) restyle()
		return own || ofRuns
	}

	private fun fontChanged() {
		typeface = typeface(family, weight, italic)
		lineHeightChanged()
	}

	/**
	 * Makes each line [lineScale] times as high as the text is large, with half of what that is more
	 * than the height of the font above the font and the rest under it, as CSS has it. Android adds
	 * that only between lines, so the view's padding has it above the first line and under the last.
	 */
	private fun lineHeightChanged() {
		val metrics = paint.fontMetricsInt
		spacing = (lineScale * textSize).roundToInt() - (metrics.descent - metrics.ascent)
		setLineSpacing(spacing.toFloat(), 1f)
		paddingChanged()
	}

	private fun paddingChanged() {
		val leading = max(spacing, 0)
		val above = leading / 2
		setPadding(insets.left, insets.top + above, insets.right, insets.bottom + leading - above)
	}
}

/**
 * How much of its text color's opacity a hint has that the app gave no color. Android's dark Material themes draw text
 * in their foreground at `primary_content_alpha_material_dark`, 1, and a hint at `secondary_content_alpha_material_dark`,
 * .7, on every release from Android 10. The light ones draw text at 0.87 and a hint at 0.54 on Android 10 and 0.60 since,
 * 0.62 to 0.69 of the text's.
 */
private const val HINT_ALPHA = 0.7f

/**
 * How much of its text color's opacity the background of selected text has that the app gave no color. Android's
 * Material themes and Compose's Material 3 draw it in their handles' color at 0.4 of its opacity: the accent, in
 * `highlighted_text_material` on every release from Android 10, and the primary, at `TextSelectionBackgroundOpacity`.
 */
private const val HIGHLIGHT_ALPHA = 0.4f

/** This color at [fraction] of its opacity. */
private fun Int.atOpacity(fraction: Float): Int = (Color.alpha(this) * fraction).roundToInt() shl 24 or (this and 0xffffff)
