package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Rect
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * The view of a text input: Android's own editor, with no background of its own, inside the insets
 * that [GpuiView] gives it once the nodes are laid out.
 */
internal class TextInputView(context: Context, override val node: Int, private val host: GpuiView) :
	EditText(context),
	InteractiveView {
	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null

	/** How many times the user has edited the text since the app last set it, plus the revision the app based that on. */
	private var revision = 0

	/** Whether the text is being set by the app, or set again as it is by Android, which is not an edit of the user's. */
	private var setting = false

	private var weight = 400f
	private var italic = false
	private var family = ""
	private var lineScale = 0f
	private var multiLine = false
	private var password = false
	private var horizontalGravity = Gravity.START

	/** How far in from each edge the node's padding and border reach, in pixels. */
	private val insets = Rect()

	/** How much higher than the font each line is, in pixels. */
	private var leading = 0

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
				revision++
				host.textEdited(node, revision, text.toString())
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
				multiLine -> false
				// The Enter key in an input of one line does what the action key does. The listener is
				// asked again when it comes up if it takes the key when it goes down.
				else -> {
					if (event.action == KeyEvent.ACTION_DOWN) onEditorAction(imeOptions and EditorInfo.IME_MASK_ACTION)
					true
				}
			}
		}
	}

	/**
	 * Sets the text to [text] if [forced] or if the user has not edited it since the app heard of
	 * revision [base], and makes [base] the text's revision. A text that is the one the input has is
	 * left alone, with its selection and what the keyboard is composing in it.
	 */
	fun set(base: Int, forced: Boolean, text: String) {
		if (!forced && base != revision) return
		revision = base
		if (this.text.contentEquals(text)) return
		setting {
			setText(text)
			setSelection(text.length)
		}
	}

	fun color(argb: Int) = setTextColor(argb)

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

	fun multiLine(value: Boolean) {
		multiLine = value
		inputTypeChanged()
		gravityChanged()
	}

	fun inputType(value: Int) {
		password = when (value) {
			Wire.InputType.TEXT -> false
			Wire.InputType.PASSWORD -> true
			else -> throw IllegalArgumentException("unknown input type $value")
		}
		inputTypeChanged()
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
		val height = (measuredHeight - vertical).toFloat()
		return (width.toRawBits().toLong() shl 32) or (height.toRawBits().toLong() and 0xFFFF_FFFF)
	}

	/** Gives the view the frame of its node, whose size is the one it was measured to. */
	fun place(x: Int, y: Int, width: Int, height: Int) {
		measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
		layout(x, y, x + width, y + height)
	}

	private fun inputTypeChanged() {
		var type = InputType.TYPE_CLASS_TEXT
		if (multiLine) type = type or InputType.TYPE_TEXT_FLAG_MULTI_LINE
		if (password) type = type or InputType.TYPE_TEXT_VARIATION_PASSWORD
		if (type == inputType) return
		// Android sets the text again as it is to show it as the new type, and gives an input of
		// passwords a monospace font.
		setting { inputType = type }
		fontChanged()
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
		gravity = horizontalGravity or if (multiLine) Gravity.TOP else Gravity.CENTER_VERTICAL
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
		val extra = (lineScale * textSize).roundToInt() - (metrics.descent - metrics.ascent)
		setLineSpacing(extra.toFloat(), 1f)
		leading = max(extra, 0)
		paddingChanged()
	}

	private fun paddingChanged() {
		val above = leading / 2
		setPadding(insets.left, insets.top + above, insets.right, insets.bottom + leading - above)
	}
}
