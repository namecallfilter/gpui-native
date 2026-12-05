package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import io.github.namecallfilter.gpui.GpuiView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class OverlayTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Test
	fun aModalDialogOverAFocusedFieldTakesItsFocusTouchesAndKeysAndGivesFocusBack() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			focus(scenario, NAME)
			val name = onActivity(scenario) { field(it, NAME).text.toString() }
			val beneath = line(scenario, "Beneath: ")

			scenario.onActivity { click(it, "Open dialog") }
			await(scenario, "Dialog: open") { activity -> dialogHasFocus(activity) && !keyboardShown(activity) }
			awaitAccessible("services to see only the dialog") { "Close" in it && "Open dialog" !in it && beneath !in it }
			// The keys go to the dialog, which has focus, and not to the field beneath it, not even through
			// the keyboard app that served the field, which Android gives them to first.
			instrumentation.sendStringSync("x")

			// A touch that goes down outside the dialog and ends on it is no click outside it.
			val scrim = texts(scenario) { true }.first { it.text == beneath }
			val down = SystemClock.uptimeMillis()
			touch(scrim, MotionEvent.ACTION_DOWN, down)
			touch(texts(scenario) { true }.first { it.text == "Dialog" }, MotionEvent.ACTION_UP, down)
			holds(scenario, "the dialog stayed open") { activity -> elementOrNull(activity, "Dialog: open") != null }

			// The touch is on the scrim, which is outside the dialog, and reaches nothing beneath it.
			tap(scrim)
			await(scenario, "Dialog: closed", "Closed by: outside", beneath) { activity ->
				field(activity, NAME).isFocused && keyboardShown(activity)
			}
			assertEquals(name, onActivity(scenario) { field(it, NAME).text.toString() })
			awaitAccessible("services to see the content again") { "Open dialog" in it }
		}
	}

	@Test
	fun theDialogsFieldIsTypedInAboveTheKeyboardAndBackClosesTheDialog() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			focus(scenario, NAME)
			val note = line(scenario, "Note: ")
			scenario.onActivity { click(it, "Open dialog") }
			await(scenario, "Dialog: open") { activity -> dialogHasFocus(activity) && !keyboardShown(activity) }

			focus(scenario, NOTE)
			until(scenario, "the note is above the keyboard") { activity ->
				val field = field(activity, NOTE)
				val at = IntArray(2).also { field.getLocationInWindow(it) }
				val insets = field.rootWindowInsets
				keyboardShown(activity) && at[1] + field.height <= field.rootView.height - insets.getInsets(WindowInsets.Type.ime()).bottom
			}
			scenario.onActivity { type(it, "Hi") }
			await(scenario, "${note}Hi")

			// Back goes to the keyboard while it is up. It is sent through Android, which hands it to
			// the app's back callbacks. A keyboard app that is hidden before it has shown its window
			// takes Back as it shows it.
			until("the keyboard app showed its window", ::keyboardAppShown)
			scenario.onActivity { activity ->
				activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(gpuiView(activity).windowToken, 0)
			}
			until(scenario, "the keyboard went") { !keyboardShown(it) }
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			await(scenario, "Dialog: closed", "Closed by: back") { activity -> field(activity, NAME).isFocused }
		}
	}

	@Test
	fun aNewActivityFocusesTheDialogThatIsOpenAndFocusStillGoesBack() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			focus(scenario, NAME)
			scenario.onActivity { click(it, "Open dialog") }
			await(scenario, "Dialog: open") { activity -> dialogHasFocus(activity) }

			scenario.recreate()
			await(scenario, "Dialog: open") { activity -> dialogHasFocus(activity) }
			scenario.onActivity { click(it, "Close") }
			await(scenario, "Dialog: closed", "Closed by: close") { activity -> field(activity, NAME).isFocused }
		}
	}

	@Test
	fun aWheelOverTheDialogDoesNotScrollTheRowsBeneathIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			wheel(scenario)
			until(scenario, "the wheel scrolled the rows") { rows(it).scrollY > 0 }
			scenario.onActivity { rows(it).scrollTo(0, 0) }

			scenario.onActivity { click(it, "Open dialog") }
			await(scenario, "Dialog: open")
			wheel(scenario)
			holds(scenario, "the rows did not scroll") { rows(it).scrollY == 0 }
		}
	}

	@Test
	fun theMenuFollowsItsButtonAsTheRowsScrollAndStaysInTheWindow() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			val picked = line(scenario, "Picked: ")
			scenario.onActivity { click(it, "Menu") }
			await(scenario, "Menu: open")
			until(scenario, "the menu is under its button") { underItsButton(it) }

			val before = onActivity(scenario) { onScreen(element(it, "Menu"))[1] }
			scenario.onActivity { rows(it).scrollBy(0, (40 * it.resources.displayMetrics.density).toInt()) }
			until(scenario, "the menu followed its button") { activity ->
				onScreen(element(activity, "Menu"))[1] < before && underItsButton(activity)
			}

			// The button is above the window, and the menu is kept at the window's top.
			scenario.onActivity { rows(it).scrollTo(0, (700 * it.resources.displayMetrics.density).toInt()) }
			until(scenario, "the menu stayed in the window") { activity ->
				val button = onScreen(element(activity, "Menu"))
				val menu = onScreen(element(activity, "Menu item"))
				button[1] + element(activity, "Menu").height < onScreen(gpuiView(activity))[1] &&
					abs(menu[1] - onScreen(gpuiView(activity))[1]) <= 1 && abs(menu[0] - button[0]) <= 1
			}

			// A touch on the menu, which is not modal, is the menu's.
			scenario.onActivity { rows(it).scrollTo(0, 0) }
			until(scenario, "the menu is back under its button") { underItsButton(it) }
			tap(texts(scenario) { true }.first { it.text == "Menu item" })
			await(scenario, "Menu: closed", "Picked: ${picked.removePrefix("Picked: ").toInt() + 1}")

			scenario.onActivity { click(it, "Menu") }
			await(scenario, "Menu: open")
			// Back is sent through Android, which hands it to the app's back callbacks.
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			await(scenario, "Menu: closed")
		}
	}

	@Test
	fun aTouchBesideTheSnackbarReachesWhatIsBeneathItAndOneOnItDoesNot() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			val beneath = line(scenario, "Beneath: ")
			val count = beneath.removePrefix("Beneath: ").toInt()
			scenario.onActivity { click(it, "Snackbar") }
			val texts = texts(scenario) { texts -> texts.any { it.text == SNACKBAR } }
			val snackbar = texts.first { it.text == SNACKBAR }
			val box = texts.first { it.text == beneath }
			assertTrue("the snackbar is below the count, at ${snackbar.bounds} and ${box.bounds}", snackbar.bounds.top > box.bounds.bottom)

			tap(snackbar)
			holds(scenario, "nothing beneath the snackbar took the touch") { activity -> elementOrNull(activity, beneath) != null }
			tap(box)
			await(scenario, "Beneath: ${count + 1}")
		}
	}

	@Test
	fun theBoxsOverlayIsShownOnlyWhileTheBoxIs() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			holds(scenario, "the hidden box's overlay is not shown") { activity -> elementOrNull(activity, BOX_OVERLAY) == null }

			scenario.onActivity { click(it, "Box") }
			texts(scenario) { texts -> texts.any { it.text == BOX_OVERLAY } }

			scenario.onActivity { click(it, "Box") }
			until(scenario, "the box's overlay went with the box") { activity -> elementOrNull(activity, BOX_OVERLAY) == null }
		}
	}

	/**
	 * Closes what is open, hides the box and takes focus from the views. The app keeps what is open and its focus from
	 * one test's activity to the next.
	 */
	private fun reset(scenario: ActivityScenario<GpuiActivity>) {
		// Typing takes the device out of touch mode, where a view that loses focus hands it to the first view that takes
		// it, and a field brings the keyboard up as it takes focus.
		instrumentation.setInTouchMode(true)
		val shown =texts(scenario) { texts -> texts.any { it.text.startsWith("Beneath: ") } }.map { it.text }
		if ("Dialog: open" in shown) scenario.onActivity { click(it, "Close") }
		if ("Menu: open" in shown) scenario.onActivity { click(it, "Menu") }
		if (SNACKBAR in shown) scenario.onActivity { click(it, "Snackbar") }
		if (BOX_OVERLAY in shown) scenario.onActivity { click(it, "Box") }
		await(scenario, "Dialog: closed", "Menu: closed") { activity ->
			elementOrNull(activity, SNACKBAR) == null && elementOrNull(activity, BOX_OVERLAY) == null
		}
		scenario.onActivity { rows(it).scrollTo(0, 0) }
		// The keyboard can come up for focus the app gave the activity after it is first hidden.
		until(scenario, "nothing has focus") { activity ->
			val view = gpuiView(activity)
			view.windowInsetsController?.hide(WindowInsets.Type.ime())
			view.findFocus()?.clearFocus()
			view.findFocus() == null && !keyboardShown(activity)
		}
	}

	/** Taps the field whose hint is [hint] and waits until it has focus and the keyboard is up. */
	private fun focus(scenario: ActivityScenario<GpuiActivity>, hint: String) {
		val bounds = onActivity(scenario) { activity -> Rect().also { field(activity, hint).getGlobalVisibleRect(it) } }
		tap(Text(hint, bounds))
		until(scenario, "$hint took focus and brought the keyboard up") { activity -> field(activity, hint).isFocused && keyboardShown(activity) }
	}

	/** Whether a view that is not a field has focus, as the dialog's own view does once it is shown. */
	private fun dialogHasFocus(activity: GpuiActivity): Boolean {
		val focused = gpuiView(activity).findFocus()
		return focused != null && focused !is EditText && !field(activity, NAME).isFocused
	}

	private fun underItsButton(activity: GpuiActivity): Boolean {
		val button = element(activity, "Menu")
		val at = onScreen(button)
		val menu = onScreen(element(activity, "Menu item"))
		return abs(menu[0] - at[0]) <= 1 && abs(menu[1] - (at[1] + button.height)) <= 1
	}

	private fun onScreen(view: View): IntArray = IntArray(2).also { view.getLocationOnScreen(it) }

	/**
	 * Turns a mouse's wheel a step down over the middle of the rows. Android refuses a mouse's events that a test injects,
	 * so the event goes to the window's views as Android sends it to them.
	 */
	private fun wheel(scenario: ActivityScenario<GpuiActivity>) {
		scenario.onActivity { activity ->
			val at = Rect().also { rows(activity).getGlobalVisibleRect(it) }
			val pointer = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE }
			val coords = MotionEvent.PointerCoords().apply {
				x = at.exactCenterX()
				y = at.exactCenterY()
				setAxisValue(MotionEvent.AXIS_VSCROLL, -1f)
			}
			val now = SystemClock.uptimeMillis()
			val event = MotionEvent.obtain(
				now, now, MotionEvent.ACTION_SCROLL, 1, arrayOf(pointer), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0,
			)
			activity.window.decorView.dispatchGenericMotionEvent(event)
			event.recycle()
		}
	}

	/** The line of the app's that starts with [prefix]. */
	private fun line(scenario: ActivityScenario<GpuiActivity>, prefix: String): String =
		texts(scenario) { texts -> texts.any { it.text.startsWith(prefix) } }.first { it.text.startsWith(prefix) }.text

	/** Waits until the app shows each of [lines] and [settled] accepts the activity. */
	private fun await(scenario: ActivityScenario<GpuiActivity>, vararg lines: String, settled: (GpuiActivity) -> Boolean = { true }) {
		texts(scenario, settled) { texts -> lines.all { line -> texts.any { it.text == line } } }
	}

	/** Waits until [condition] holds of the activity, which is [what]. */
	private fun until(scenario: ActivityScenario<GpuiActivity>, what: String, condition: (GpuiActivity) -> Boolean) {
		until(what) { onActivity(scenario, condition) }
	}

	private fun until(what: String, condition: () -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!condition()) {
			check(SystemClock.uptimeMillis() < deadline) { "never $what" }
			SystemClock.sleep(16)
		}
	}

	/** Checks that [condition] holds of the activity for a second, which is [what]. */
	private fun holds(scenario: ActivityScenario<GpuiActivity>, what: String, condition: (GpuiActivity) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 1_000
		while (SystemClock.uptimeMillis() < deadline) {
			check(onActivity(scenario, condition)) { "not $what" }
			SystemClock.sleep(16)
		}
	}

	/** Waits until [condition] accepts the texts that accessibility services find in the active window, which is [what]. */
	private fun awaitAccessible(what: String, condition: (Set<String>) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val texts = accessibleTexts()
			if (condition(texts)) return
			check(SystemClock.uptimeMillis() < deadline) { "waited for $what, and they see $texts" }
			SystemClock.sleep(16)
		}
	}

	/** The texts that accessibility services find in the active window, from its root down. */
	private fun accessibleTexts(): Set<String> {
		val texts = HashSet<String>()
		instrumentation.uiAutomation.rootInActiveWindow?.let { collect(it, texts) }
		return texts
	}

	private fun collect(node: AccessibilityNodeInfo, texts: MutableSet<String>) {
		node.text?.let { texts.add(it.toString()) }
		for (index in 0 until node.childCount) node.getChild(index)?.let { collect(it, texts) }
	}

	private fun keyboardShown(activity: GpuiActivity): Boolean = gpuiView(activity).rootWindowInsets.isVisible(WindowInsets.Type.ime())

	/** Whether the keyboard app shows its window, as it tells `dumpsys`, which can be after the window's insets show it. */
	private fun keyboardAppShown(): Boolean = "mWindowVisible=true" in shell("dumpsys input_method")

	private fun gpuiView(activity: GpuiActivity): GpuiView = find(activity.findViewById(android.R.id.content)) { it is GpuiView } as GpuiView

	private fun rows(activity: GpuiActivity): ScrollView = find(activity.findViewById(android.R.id.content)) { it is ScrollView } as ScrollView

	private fun field(activity: GpuiActivity, hint: String): EditText =
		find(activity.findViewById(android.R.id.content)) { it is EditText && it.hint?.toString() == hint } as EditText

	/** The first view in [view] or in its children that is [wanted], depth first. */
	private fun find(view: View, wanted: (View) -> Boolean): View? = when {
		wanted(view) -> view
		view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), wanted) }
		else -> null
	}

	private companion object {
		const val NAME = "Name"
		const val NOTE = "Note"
		const val SNACKBAR = "Snackbar message"
		const val BOX_OVERLAY = "Box overlay"
	}
}
