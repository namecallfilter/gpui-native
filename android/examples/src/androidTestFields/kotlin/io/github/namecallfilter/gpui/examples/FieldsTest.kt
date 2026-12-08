package io.github.namecallfilter.gpui.examples

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FieldsTest {
	@Test
	fun eachKindOfCodeGivesTheKeyboardItsType() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			status(scenario) { code(it).inputType == InputType.TYPE_CLASS_TEXT }
			for ((kind, type) in KINDS) {
				scenario.onActivity { click(it, "Kind") }
				status(scenario, "Kind: $kind, Editable, Enabled, Colored") { code(it).inputType == type }
			}
		}
	}

	@Test
	fun aReadOnlyCodeCanBeSelectedAndSetButNotEdited() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			type(scenario, "12")
			status(scenario, "Code: 12")

			scenario.onActivity { click(it, "Read only") }
			status(scenario, "Kind: Text, Read only, Enabled, Colored") { !code(it).onCheckIsTextEditor() && code(it).isTextSelectable }
			scenario.onActivity {
				val code = code(it)
				check(code.requestFocus()) { "the code took no focus" }
				press(it, KeyEvent.KEYCODE_3)
				check(code.text.toString() == "12") { "a key edited the code to ${code.text}" }
			}

			// The cursor stays where it was.
			scenario.onActivity { click(it, "Read only") }
			status(scenario, "Kind: Text, Editable, Enabled, Colored") { code(it).onCheckIsTextEditor() }
			type(scenario, "3")
			status(scenario, "Code: 123")

			scenario.onActivity {
				click(it, "Read only")
				click(it, "Set code")
			}
			status(scenario, "Code: 12345", "Kind: Text, Read only, Enabled, Colored") { code(it).text.toString() == "12345" }
		}
	}

	@Test
	fun aSetCodeHasTheCursorAtItsEndAndTheSameCodeSetAgainLeavesTheCursorWhereItIs() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			scenario.onActivity { click(it, "Set code") }
			status(scenario, "Code: 12345") { code(it).text.toString() == "12345" && code(it).selectionStart == "12345".length }

			scenario.onActivity {
				code(it).setSelection(2)
				click(it, "Set code")
				click(it, "Colors")
			}
			// The host has the second set by the time it has the change of colors after it.
			status(scenario, "Code: 12345", "Kind: Text, Editable, Enabled, Uncolored") { code(it).selectionStart == 2 }
		}
	}

	@Test
	fun aReadOnlyPasswordIsShownOnceItIsNoLongerOne() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			type(scenario, "12")
			scenario.onActivity { click(it, "Kind") }
			status(scenario, "Kind: Password, Editable, Enabled, Colored") { code(it).transformationMethod is PasswordTransformationMethod }

			scenario.onActivity {
				click(it, "Read only")
				click(it, "Kind")
			}
			status(scenario, "Kind: Email, Read only, Enabled, Colored") { code(it).transformationMethod !is PasswordTransformationMethod }
		}
	}

	@Test
	fun aReadOnlyCodeShowsNoKeyboard() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			scenario.onActivity {
				click(it, "Read only")
				click(it, "Focus")
			}
			status(scenario, "Kind: Text, Read only, Enabled, Colored", "Focused") { code(it).isFocused }
			val deadline = SystemClock.uptimeMillis() + 1_000
			while (SystemClock.uptimeMillis() < deadline) {
				check(!onActivity(scenario) { keyboardShown(code(it)) }) { "the keyboard showed for a read-only code" }
				SystemClock.sleep(16)
			}

			scenario.onActivity { click(it, "Read only") }
			status(scenario, "Kind: Text, Editable, Enabled, Colored") { code(it).onCheckIsTextEditor() }
			tap(Text("", bounds(scenario)))
			until(scenario, "the keyboard showed") { keyboardShown(code(it)) }
			scenario.onActivity { click(it, "Read only") }
			status(scenario, "Kind: Text, Read only, Enabled, Colored")
			awaitKeyboardGone(scenario)
		}
	}

	@Test
	fun aDisabledCodeGivesUpFocusAndTakesNone() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			focusedCodeGivesUpFocusToNone(scenario, "Disabled")
			tap(Text("", bounds(scenario)))
			check(!onActivity(scenario) { code(it).isFocused }) { "a disabled code took focus" }

			scenario.onActivity { click(it, "Disabled") }
			status(scenario, "Kind: Text, Editable, Enabled, Colored") { code(it).isEnabled }
			focus(scenario)
			status(scenario, "Focused")
		}
	}

	@Test
	fun aCodeDisabledAsTheAppFocusesItAgainGivesUpFocusAndTheOtherInputTakesNone() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			focusedCodeGivesUpFocusToNone(scenario, "Disable and refocus")
		}
	}

	@Test
	fun hidingAnElementThatTheFocusedCodeIsInTakesItsFocusAndTheKeyboard() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			focus(scenario)
			until(scenario, "the keyboard showed") { keyboardShown(code(it)) }
			scenario.onActivity { click(it, "Hide") }
			until(scenario, "the hidden code gave up focus") { activity ->
				val code = code(activity)
				!code.isShown && !code.isFocused
			}
			awaitKeyboardGone(scenario)
		}
	}

	@Test
	fun aValueThatHidesAnElementThatTheFocusedCodeIsInTakesItsFocusAndTheKeyboard() = ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
		withAnimators(scenario) {
			startOver(scenario)
			focus(scenario)
			until(scenario, "the keyboard showed") { keyboardShown(code(it)) }
			scenario.onActivity { click(it, "Hide by value") }
			until(scenario, "the hidden code gave up focus") { activity ->
				val code = code(activity)
				!code.isShown && !code.isFocused
			}
			awaitKeyboardGone(scenario)
		}
	}

	@Test
	fun aBatchThatChangesNoFocusAfterOneThatHidTheFocusedCodeLeavesTheKeyboardAsTheUserLeftIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			focus(scenario)
			until(scenario, "the keyboard showed") { keyboardShown(code(it)) }
			scenario.onActivity { click(it, "Hide") }
			until(scenario, "the hidden code gave up focus") { !code(it).isShown && !code(it).isFocused }
			awaitKeyboardGone(scenario)
			startOver(scenario)
			focus(scenario)
			until(scenario, "the keyboard showed again") { keyboardShown(code(it)) }
			// As back does, which leaves the code focused.
			scenario.onActivity { activity ->
				activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(code(activity).windowToken, 0)
			}
			awaitKeyboardGone(scenario)
			scenario.onActivity { click(it, "Colors") }
			status(scenario, "Kind: Text, Editable, Enabled, Uncolored")
			val deadline = SystemClock.uptimeMillis() + 1_000
			while (SystemClock.uptimeMillis() < deadline) {
				check(!onActivity(scenario) { keyboardShown(code(it)) }) { "a batch that changed no focus showed the keyboard" }
				SystemClock.sleep(16)
			}
		}
	}

	@Test
	fun aKeyboardShownWhileNothingHasFocusGoesWithoutTheApp() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			focus(scenario)
			until(scenario, "the keyboard showed") { keyboardShown(code(it)) }
			unfocus(scenario)
			var shown = false
			scenario.onActivity { activity ->
				// The insets reach the content before the app's view, which hides the keyboard as they do.
				activity.findViewById<View>(android.R.id.content).setOnApplyWindowInsetsListener { content, insets ->
					val compat = WindowInsetsCompat.toWindowInsetsCompat(insets, content)
					shown = shown || compat.isVisible(WindowInsetsCompat.Type.ime())
					content.onApplyWindowInsets(insets)
				}
				// Android shows the keyboard for the input that last had focus, as it does for a window that gains
				// focus where the keyboard was up before.
				val methods = activity.getSystemService(InputMethodManager::class.java)
				check(methods.showSoftInput(code(activity), 0)) { "Android took no request to show the keyboard" }
			}
			until(scenario, "the keyboard showed") { shown }
			awaitKeyboardGone(scenario)
		}
	}

	@Test
	fun theKeyboardGoesAsFocusLeavesTheCodeForNothingWithoutTheApp() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			focus(scenario)
			until(scenario, "the keyboard showed") { keyboardShown(code(it)) }
			// Android leaves the keyboard up as focus leaves an input for no view.
			scenario.onActivity { code(it).clearFocus() }
			awaitKeyboardGone(scenario)
		}
	}

	@Test
	fun hidingTheFocusedCodeAsTheOtherInputTakesFocusLeavesTheKeyboardUpForIt() =
		keyboardStaysUpAsTheOtherInputTakesFocus({ !code(it).isShown }) { click(it, "Hide and focus other") }

	@Test
	fun makingTheFocusedCodeReadOnlyAsTheOtherInputTakesFocusLeavesTheKeyboardUpForIt() =
		keyboardStaysUpAsTheOtherInputTakesFocus({ !code(it).onCheckIsTextEditor() }) {
			click(it, "Read only and focus other")
		}

	@Test
	fun disablingTheFocusedCodeAsTheOtherInputTakesFocusLeavesTheKeyboardUpForIt() =
		keyboardStaysUpAsTheOtherInputTakesFocus({ !code(it).isEnabled }) { click(it, "Disable and focus other") }

	@Test
	fun theKeyboardsNextActionMovingFocusToTheOtherInputWithoutTheAppLeavesTheKeyboardUpForIt() =
		keyboardStaysUpAsTheOtherInputTakesFocus({ !code(it).isFocused }) {
			code(it).onEditorAction(EditorInfo.IME_ACTION_NEXT)
		}

	@Test
	fun theCodeHasTheAppsLetterSpacing() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			status(scenario) { code(it).letterSpacing == LETTER_SPACING }
		}
	}

	@Test
	fun aCursorAndSelectionHaveTheAppsColorsAndWithoutThemTheTexts() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			status(scenario) { other(it).highlightColor == OTHER_TEXT_SELECTION && colored(code(it), CURSOR, SELECTION) }
			// The cursor shows only while the code has focus.
			focus(scenario)
			status(scenario) { CURSOR in drawn(code(it)) }

			scenario.onActivity { click(it, "Colors") }
			status(scenario, "Kind: Text, Editable, Enabled, Uncolored") { colored(code(it), TEXT, TEXT_SELECTION) && TEXT in drawn(code(it)) }

			scenario.onActivity { click(it, "Colors") }
			status(scenario, "Kind: Text, Editable, Enabled, Colored") { colored(code(it), CURSOR, SELECTION) }
		}
	}

	@Test
	fun aSelectionColorThatTheAppChangesAloneIsShown() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			status(scenario) { code(it).highlightColor == SELECTION }

			scenario.onActivity { click(it, "Mark") }
			status(scenario, "Kind: Text, Editable, Enabled, Colored, marked") { code(it).highlightColor == MARK }
		}
	}

	@Test
	fun aHintHasTheAppsColorAndWithoutOneTheTextsAtSevenTenthsOfItsOpacity() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			status(scenario) { code(it).currentHintTextColor == HINT && other(it).currentHintTextColor == FAINT_OTHER_TEXT }

			scenario.onActivity { click(it, "Colors") }
			status(scenario, "Kind: Text, Editable, Enabled, Uncolored") { code(it).currentHintTextColor == FAINT_TEXT }

			scenario.onActivity { click(it, "Colors") }
			status(scenario, "Kind: Text, Editable, Enabled, Colored") { code(it).currentHintTextColor == HINT }
		}
	}

	/**
	 * Starts the app over, which empties the code and shows it, takes focus from both inputs and gives
	 * the code back the kind, edits and colors it starts with, unless it is as it starts, and waits
	 * until it is. The app keeps all that from one test's activity to the next, and starting over an
	 * app that is as it starts changes nothing on the screen, so the wait would end before the host had
	 * its batch.
	 */
	private fun startOver(scenario: ActivityScenario<GpuiActivity>) {
		val shown = texts(scenario) { it.size == TEXTS }.take(STATUS).map { it.text }
		if (shown != START || !onActivity(scenario, ::cleared)) scenario.onActivity { click(it, "Start over") }
		status(scenario, *START.toTypedArray(), settled = ::cleared)
	}

	private fun cleared(activity: GpuiActivity): Boolean {
		val code = code(activity)
		return !code.isFocused && code.text.isEmpty() && code.isShown && !other(activity).isFocused
	}

	/** Taps the code and waits until it has input focus. */
	private fun focus(scenario: ActivityScenario<GpuiActivity>) {
		tap(Text("", bounds(scenario)))
		until(scenario, "the code took focus") { code(it).isFocused }
	}

	private fun bounds(scenario: ActivityScenario<GpuiActivity>): Rect = onActivity(scenario) { activity -> Rect().also { code(activity).getGlobalVisibleRect(it) } }

	/** Waits until [condition] holds of the activity, which is [what]. */
	private fun until(scenario: ActivityScenario<GpuiActivity>, what: String, condition: (GpuiActivity) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario, condition)) {
			check(SystemClock.uptimeMillis() < deadline) { "never $what" }
			SystemClock.sleep(16)
		}
	}

	/**
	 * Focuses the code, leaves touch mode, out of which Android gives the focus of a view that it disables to another, and clicks
	 * [button], which disables the code, and checks that the code gives up its focus and the keyboard and no input takes
	 * them.
	 */
	private fun focusedCodeGivesUpFocusToNone(scenario: ActivityScenario<GpuiActivity>, button: String) {
		focus(scenario)
		status(scenario, "Focused") { keyboardShown(code(it)) }
		leaveTouchMode(scenario)
		until(scenario, "the window left touch mode") { !code(it).isInTouchMode && code(it).isFocused }

		scenario.onActivity { click(it, button) }
		status(scenario, "Kind: Text, Editable, Disabled, Colored", "Not focused") {
			val code = code(it)
			!code.isEnabled && !code.isFocused
		}
		check(!onActivity(scenario) { other(it).isFocused }) { "the other input took focus" }
		awaitKeyboardGone(scenario)
	}

	/** Types [text] in the code as an on-screen keyboard does. */
	private fun type(scenario: ActivityScenario<GpuiActivity>, text: String) {
		scenario.onActivity { commit(code(it), text) }
	}

	/**
	 * Focuses the code and does [move], which changes the code so that [changed] accepts the activity and focuses the
	 * other input, and checks that the keyboard stays up throughout.
	 */
	private fun keyboardStaysUpAsTheOtherInputTakesFocus(
		changed: (GpuiActivity) -> Boolean,
		move: (GpuiActivity) -> Unit,
	) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startOver(scenario)
			focus(scenario)
			// The activity shows the keyboard for the code that the last test left focused, and starting over hides it.
			// Android's input method takes each of those up to a few hundred milliseconds late on CI's emulator, so the
			// keyboard is not up to stay until it has been up a while.
			var upSince = SystemClock.uptimeMillis()
			until(scenario, "the keyboard stayed up") {
				if (!keyboardShown(code(it))) upSince = SystemClock.uptimeMillis()
				SystemClock.uptimeMillis() - upSince >= 500
			}
			// Whether the window has the keyboard, in each frame drawn from the move on.
			val shown = ArrayList<Boolean>()
			scenario.onActivity { activity ->
				val window = activity.window.decorView
				window.viewTreeObserver.addOnPreDrawListener {
					shown.add(keyboardShown(window))
					true
				}
				move(activity)
			}
			until(scenario, "the other input took focus with the keyboard up") { activity ->
				val other = other(activity)
				changed(activity) && other.isFocused && keyboardShown(other)
			}
			SystemClock.sleep(1_000)
			scenario.onActivity {
				check(false !in shown) { "the keyboard went as the other input took focus: $shown" }
				check(keyboardShown(other(it))) { "the keyboard went after the other input took focus" }
			}
		}
	}

	/**
	 * Waits until the screen's lines of status include [lines] and [settled] accepts the activity.
	 */
	private fun status(scenario: ActivityScenario<GpuiActivity>, vararg lines: String, settled: (GpuiActivity) -> Boolean = { true }) {
		texts(scenario, settled) { texts ->
			texts.size == TEXTS && texts.take(STATUS).map { it.text }.containsAll(lines.asList())
		}
	}

	/**
	 * The colors of the pixels that [view] draws, with its cursor only while the cursor blinks on.
	 */
	private fun drawn(view: View): Set<Int> {
		val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
		view.draw(Canvas(bitmap))
		val pixels = IntArray(view.width * view.height)
		bitmap.getPixels(pixels, 0, view.width, 0, 0, view.width, view.height)
		return pixels.toSet()
	}

	/** Whether [input]'s cursor and each of its selection handles are in [cursor], and its selected text on [selection]. */
	private fun colored(input: EditText, cursor: Int, selection: Int): Boolean {
		val drawables = listOf(input.textCursorDrawable, input.textSelectHandle, input.textSelectHandleLeft, input.textSelectHandleRight)
		return input.highlightColor == selection && drawables.all { cursor in drawn(it!!) }
	}

	/** The colors of the pixels that [drawable], a view's cursor or selection handle, draws 64 pixels square. */
	private fun drawn(drawable: Drawable): Set<Int> {
		val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
		drawable.apply { setBounds(0, 0, 64, 64) }.draw(Canvas(bitmap))
		val pixels = IntArray(64 * 64)
		bitmap.getPixels(pixels, 0, 64, 0, 0, 64, 64)
		return pixels.toSet()
	}

	private fun code(activity: GpuiActivity): EditText = input(activity, "Code")

	/** The input under the code's. */
	private fun other(activity: GpuiActivity): EditText = input(activity, "Other")

	/** The input whose hint is [hint]. */
	private fun input(activity: GpuiActivity, hint: String): EditText =
		checkNotNull(find(activity.findViewById(android.R.id.content), hint)) { "the app shows no input with the hint $hint" }

	private fun find(view: View, hint: String): EditText? = when (view) {
		is EditText -> view.takeIf { it.hint?.toString() == hint }
		is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), hint) }
		else -> null
	}

	private companion object {
		/** Each kind that the "Kind" button gives the code, in turn, and the input type of each. */
		val KINDS = listOf(
			"Password" to (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD),
			"Email" to (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS),
			"Number" to InputType.TYPE_CLASS_NUMBER,
			"Phone" to InputType.TYPE_CLASS_PHONE,
			"Uri" to (InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI),
			"Text" to InputType.TYPE_CLASS_TEXT,
		)

		/** The colors of the app's cursor and selection, as `0xAARRGGBB`. */
		const val CURSOR = 0xff23a55a.toInt()
		const val SELECTION = 0x665865f2

		/** The selection color that "Mark" gives the code in place of [SELECTION]. */
		const val MARK = 0x66fee75c

		/** The app's hint color. */
		const val HINT = 0xff949ba4.toInt()

		/** The app's text color, which a cursor and selection handles without a color are in. */
		const val TEXT = 0xffdbdee1.toInt()

		/** The app's text color at 0xb3 of 0xff opacity, which a hint without a color has. */
		const val FAINT_TEXT = 0xb3dbdee1.toInt()

		/** The app's text color at 0x66 of 0xff opacity, which a selection without a color is on. */
		const val TEXT_SELECTION = 0x66dbdee1

		/** The other input's text color at 0x8f of 0xff opacity, 0.7 of its own 0xcc, which its hint has. */
		const val FAINT_OTHER_TEXT = 0x8fdbdee1.toInt()

		/** The other input's text color at 0x52 of 0xff opacity, 0.4 of its own 0xcc, which its selection is on. */
		const val OTHER_TEXT_SELECTION = 0x52dbdee1

		/** The space the app puts between the code's letters, in ems. */
		const val LETTER_SPACING = 0.1f

		/** The lines that say what the app has of the code. */
		const val STATUS = 3

		/** The lines of status of an app that is as it starts. */
		val START = listOf("Code: ", "Kind: Text, Editable, Enabled, Colored", "Not focused")

		/** The lines of status, the code and the other input, which show their text or their hint, and the buttons. */
		const val TEXTS = 19
	}
}
