package io.github.namecallfilter.gpui.examples

import android.app.AlertDialog
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FocusTest {
	// Tab and the arrows move focus in Android's routing of a key, so they are sent through Android.
	private val keyboard = InstrumentationRegistry.getInstrumentation()

	@Test
	fun theAppsFocusLandsOnTheViewOfTheFieldThatTracksIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			// The first key leaves touch mode, which only a keyboard's focus is shown in, and gives
			// the focus to the first field.
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Name")

			scenario.onActivity { click(it, "Focus email") }
			focused(scenario, "Email")
		}
	}

	@Test
	fun theKeyboardMovesFocusAndClicksAndTheAppHearsOfIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Name")
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Email")
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_DOWN)
			focused(scenario, "Notes")

			// No handle tracks the button, so the app has nothing focused while it has focus.
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Focus email", status = "none")
			scenario.onActivity { press(it, KeyEvent.KEYCODE_ENTER) }
			focused(scenario, "Email")
		}
	}

	@Test
	fun theKeyboardPassesOverLockedNotes() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			// The notes are locked in this activity, so that its view has their focusable prop reset.
			lock(scenario, "Lock notes", "Unlock notes")
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Email")
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Focus email", status = "none")
		}
	}

	@Test
	fun clearingFocusLeavesNoViewFocused() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Email")

			// With a keyboard in use, Android gives focus to the first view that can take it when
			// the view that has it lets go of it. The app's blur leaves no view focused.
			scenario.onActivity { click(it, "Clear focus") }
			focused(scenario, null, status = "none")
		}
	}

	@Test
	fun inTouchModeAndroidRefusesTheAppsFocusAndTheAppHearsOfIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Name")
			val texts = inTouchMode(scenario)
			heard(scenario, "Last focused: Name, last blurred: Name")

			tap(texts.first { it.text == "Focus email" })
			heard(scenario, "Last focused: Email, last blurred: Email")
			focused(scenario, null, status = "none")
		}
	}

	@Test
	fun aButtonAndItsMarkShowTheFocusOfAKeyboardInPlaceOfAndroidsHighlight() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			repeat(4) { keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
			focused(scenario, "Focus email", status = "none")
			shows(scenario, "Focus email", FOCUSED_BUTTON, lit = true)
			check(onActivity(scenario) { !element(it, "Focus email").defaultFocusHighlightEnabled }) {
				"Android draws its highlight over the button's own"
			}

			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Clear focus", status = "none")
			shows(scenario, "Focus email", BUTTON, lit = false)
			shows(scenario, "Clear focus", FOCUSED_BUTTON, lit = true)

			inTouchMode(scenario)
			shows(scenario, "Clear focus", BUTTON, lit = false)
		}
	}

	@Test
	fun aButtonThatAKeyboardFocusesAndPressesShowsItsPressedColorOverItsFocusedOne() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			repeat(4) { keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
			focused(scenario, "Focus email", status = "none")
			shows(scenario, "Focus email", FOCUSED_BUTTON, lit = true)
			val down = SystemClock.uptimeMillis()
			scenario.onActivity { it.dispatchKeyEvent(KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0)) }
			shows(scenario, "Focus email", PRESSED_BUTTON, lit = true)
			scenario.onActivity {
				it.dispatchKeyEvent(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0))
			}
		}
	}

	@Test
	fun aButtonThatGainsItsFocusedLookWhileAKeyboardFocusesItShowsIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			repeat(7) { keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
			focused(scenario, "Plain", status = "none")
			shows(scenario, "Plain", BUTTON, lit = false, highlighted = true)
			// The click gives the button its looks, and its mark the button's state, while it keeps the focus. Android
			// keeps its highlight over the button once it has a focused look of its own (#426).
			scenario.onActivity { press(it, KeyEvent.KEYCODE_ENTER) }
			shows(scenario, "Plain", FOCUSED_BUTTON, lit = true, highlighted = true)
		}
	}

	@Test
	fun aButtonThatAKeyboardHoldsPressedShowsItsPressedColorOverAFocusedLookThatChangesMeanwhile() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			// The app keeps which focused look the last button has from one test's activity to the next.
			val then = if (inTouchMode(scenario).any { it.text == LIGHTEN }) DARKEN else LIGHTEN
			repeat(8) { keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
			focused(scenario, if (then == DARKEN) LIGHTEN else DARKEN, status = "none")
			scenario.onActivity { press(it, KeyEvent.KEYCODE_ENTER) }
			val down = SystemClock.uptimeMillis()
			scenario.onActivity { it.dispatchKeyEvent(KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0)) }
			try {
				// The click changes the button's focused look, and its label, a second later, while the key holds it.
				texts(scenario) { texts -> texts.any { it.text == then } }
				shows(scenario, then, PRESSED_BUTTON, lit = true)
			} finally {
				// Cancelled, the key makes no second click, whose change would come in the next test's activity.
				val up = KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0)
				scenario.onActivity { it.dispatchKeyEvent(KeyEvent.changeFlags(up, KeyEvent.FLAG_CANCELED)) }
			}
		}
	}

	@Test
	fun theMarkOfNotesShownLockedAndThenUnlockedLightsWithTheirFocus() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			// The views of the notes and of their mark are added to their parents before the mark takes the notes' state.
			lock(scenario, "Lock notes", "Unlock notes")
			scenario.recreate()
			lock(scenario, "Unlock notes", "Lock notes")
			repeat(3) { keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB) }
			focused(scenario, "Notes")
			await("the mark of the notes to light") { onActivity(scenario) { lit(it, "Notes") } }
		}
	}

	@Test
	fun theWindowIsNotActiveWhileADialogHasFocus() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val lost = timesLost(texts(scenario) { it.size == TEXTS && it[1].text.startsWith("Window: active") })
			var dialog: AlertDialog? = null
			scenario.onActivity { dialog = AlertDialog.Builder(it).setMessage("Dialog").show() }
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (onActivity(scenario) { it.hasWindowFocus() }) {
				check(SystemClock.uptimeMillis() < deadline) { "the dialog did not take focus" }
				SystemClock.sleep(16)
			}
			scenario.onActivity { dialog!!.dismiss() }
			texts(scenario) { it.size == TEXTS && it[1].text == "Window: active, lost focus ${lost + 1} times" }
		}
	}

	@Test
	fun aViewAttachedAgainToAWindowThatHasFocusSaysTheWindowIsActive() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val lost = timesLost(texts(scenario) { it.size == TEXTS && it[1].text.startsWith("Window: active") })
			scenario.onActivity { activity ->
				reattach(activity)
			}
			// The view that leaves its window takes the app's window with it.
			texts(scenario) { it.size == TEXTS && it[1].text == "Window: active, lost focus ${lost + 1} times" }
		}
	}

	@Test
	fun aNewActivityFocusesTheFieldThatHadFocus() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			inTouchMode(scenario)
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, "Email")

			scenario.recreate()
			focused(scenario, "Email")
		}
	}

	/**
	 * Unlocks the notes if they are locked and touches the screen where nothing takes the touch, which
	 * puts the window in touch mode: no view the app has can have focus then. The app keeps its focus
	 * and the lock from one test's activity to the next.
	 */
	private fun inTouchMode(scenario: ActivityScenario<GpuiActivity>): List<Text> {
		if (texts(scenario) { it.size == TEXTS }[LOCK].text == "Unlock notes") lock(scenario, "Unlock notes", "Lock notes")
		val texts = texts(scenario) { it.size == TEXTS }
		tap(texts[0])
		focused(scenario, null, status = "none")
		return texts
	}

	/** Clicks the button that is labelled [label] once the app shows it, and waits until it is labelled [then]. */
	private fun lock(scenario: ActivityScenario<GpuiActivity>, label: String, then: String) {
		texts(scenario) { it.size == TEXTS && it[LOCK].text == label }
		scenario.onActivity { click(it, label) }
		texts(scenario) { it.size == TEXTS && it[LOCK].text == then }
	}

	/** Waits until the screen says what the app last heard of focus moving among the fields. */
	private fun heard(scenario: ActivityScenario<GpuiActivity>, heard: String) {
		texts(scenario) { it.size == TEXTS && it[2].text == heard }
	}

	/**
	 * Waits until the view of the element labelled [view] has input focus, or no view does if it is
	 * null, and the screen says that [status] is focused.
	 */
	private fun focused(scenario: ActivityScenario<GpuiActivity>, view: String?, status: String? = view) {
		texts(scenario, { focusedLabel(it) == view }) { it.size == TEXTS && it[0].text == "Focused: $status" }
	}

	/** The label of the element whose view has input focus, or null if no view has it. */
	private fun focusedLabel(activity: GpuiActivity): String? {
		val focused = activity.currentFocus as? ViewGroup ?: return null
		return focused.getChildAt(0)?.createAccessibilityNodeInfo()?.text?.toString()
	}

	/**
	 * Waits until the button labelled [label] draws [drawn], or fills itself with it under Android's default focus
	 * highlight if it is [highlighted], and its mark is [lit], or not.
	 */
	private fun shows(scenario: ActivityScenario<GpuiActivity>, label: String, drawn: Int, lit: Boolean, highlighted: Boolean = false) {
		val mark = if (lit) "lit" else "out"
		val under = if (highlighted) " under Android's highlight" else ""
		await("$label to draw #${Integer.toHexString(drawn)}$under with its mark $mark") {
			onActivity(scenario) {
				(if (highlighted) fill(it, label) else color(it, label)) == drawn && lit(it, label) == lit
			}
		}
	}

	/**
	 * The color that the button labelled [label] fills itself with, which is its background. Android draws its default
	 * focus highlight over the whole button: how much it lightens it depends on the API level, and how much of the
	 * button's corner pixel it covers on the density.
	 */
	private fun fill(activity: GpuiActivity, label: String): Int {
		val button = element(activity, label)
		val bitmap = Bitmap.createBitmap(button.width, button.height, Bitmap.Config.ARGB_8888)
		button.background.draw(Canvas(bitmap))
		return bitmap.getPixel(0, 0)
	}

	/** Whether the mark of the field or the button labelled [label] is lit. */
	private fun lit(activity: GpuiActivity, label: String): Boolean {
		val ring = (element(activity, label) as ViewGroup).getChildAt(1) as ViewGroup
		val dot: View = ring.getChildAt(0)
		return Drawn(dot).at(4, 4) == LIT
	}

	/** How many times the window has lost focus, as [texts] say. */
	private fun timesLost(texts: List<Text>): Int =
		Regex("""lost focus (\d+) times""").find(texts[1].text)!!.groupValues[1].toInt()

	private companion object {
		/** The three lines of the app's status, the fields and the buttons. */
		const val TEXTS = 11

		/** Where the label of the button that locks the notes is among the texts. */
		const val LOCK = 8

		const val BUTTON = 0xff3b3d44.toInt()
		const val FOCUSED_BUTTON = 0xff6d6f78.toInt()
		const val PRESSED_BUTTON = 0xff4752c4.toInt()
		const val LIT = 0xffffffff.toInt()

		/** The labels of the last button, which changes its focused look a while after a click. */
		const val LIGHTEN = "Lighten its focus in a while"
		const val DARKEN = "Darken its focus in a while"
	}
}
