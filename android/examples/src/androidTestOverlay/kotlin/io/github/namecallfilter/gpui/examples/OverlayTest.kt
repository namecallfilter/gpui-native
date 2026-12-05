package io.github.namecallfilter.gpui.examples

import android.app.UiAutomation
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
import kotlin.math.roundToInt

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
	fun theDialogIsPaddedByTheSafeAreaOfTheWindowItIsTurnedTo() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			scenario.onActivity { click(it, "Open dialog") }
			await(scenario, "Dialog: open")
			until(scenario, "the dialog's card is padded by the safe area") { cardPadded(it) }
			try {
				instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_90)
				until(scenario, "the dialog's card is padded by the safe area of the turned window") { activity ->
					gpuiView(activity).let { it.width > it.height } && cardPadded(activity)
				}
			} finally {
				instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_FREEZE_0)
				instrumentation.uiAutomation.setRotation(UiAutomation.ROTATION_UNFREEZE)
			}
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
	fun aMouseOverTheDialogsScrimHoversNothingBeneathIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			val beneath = line(scenario, "Beneath: ")
			hover(scenario, beneath, MotionEvent.ACTION_HOVER_ENTER)
			until(scenario, "the mouse hovered the box beneath") { element(it, beneath).isHovered }
			hover(scenario, beneath, MotionEvent.ACTION_HOVER_EXIT)
			until(scenario, "the mouse left the box beneath") { !element(it, beneath).isHovered }

			scenario.onActivity { click(it, "Open dialog") }
			await(scenario, "Dialog: open")
			hover(scenario, beneath, MotionEvent.ACTION_HOVER_ENTER)
			holds(scenario, "the box beneath the scrim is not hovered") { !element(it, beneath).isHovered }
			hover(scenario, beneath, MotionEvent.ACTION_HOVER_EXIT)
		}
	}

	@Test
	fun theKeysThatMoveFocusMoveItOnlyInTheDialog() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			scenario.onActivity { click(it, "Open dialog") }
			await(scenario, "Dialog: open") { activity -> dialogHasFocus(activity) }
			repeat(4) {
				instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
				instrumentation.waitForIdleSync()
				val focused = onActivity(scenario) { activity -> gpuiView(activity).findFocus()?.let { it to inContent(activity, it) } }
				check(focused != null && !focused.second) { "Tab moved focus to $focused, beneath the dialog" }
			}
		}
	}

	@Test
	fun theMenuIsUnderItsButtonInEachFrameOfAScrollThatTheRowsAnimate() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			scenario.onActivity { click(it, "Menu") }
			await(scenario, "Menu: open")
			until(scenario, "the menu is under its button") { underItsButton(it) }

			// The rows scroll as they are drawn, after the rest of the frame's work, so what a frame drew is read once it is
			// done.
			var frames = 0
			val apart = ArrayList<Int>()
			scenario.onActivity { activity ->
				val view = gpuiView(activity)
				view.viewTreeObserver.addOnPreDrawListener {
					view.post {
						frames++
						if (!underItsButton(activity)) apart.add(frames)
					}
					true
				}
				rows(activity).smoothScrollBy(0, dp(activity, 40))
			}
			until(scenario, "the rows scrolled") { rows(it).scrollY == dp(it, 40) }
			val (drawn, wrong) = onActivity(scenario) { frames to apart.toList() }
			assertTrue("the menu was apart from its button in frames $wrong of $drawn", drawn > 2 && wrong.isEmpty())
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

	@Test
	fun theDialogIsAboveTheBoxsOverlayThatWasMountedBeforeIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			scenario.onActivity { click(it, "Box") }
			texts(scenario) { texts -> texts.any { it.text == BOX_OVERLAY } }
			scenario.onActivity { click(it, "Open dialog") }
			await(scenario, "Dialog: open")
			awaitAccessible("services to see the dialog and not the box's overlay") { "Close" in it && BOX_OVERLAY !in it }

			// The box's overlay is under the scrim, which is outside the dialog.
			tap(texts(scenario) { true }.first { it.text == BOX_OVERLAY })
			await(scenario, "Dialog: closed", "Closed by: outside")
		}
	}

	@Test
	fun theListsMenuOpensAgainstEachSideOfWhereItsButtonIsDrawn() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			val placements = HashSet<String>()
			repeat(PLACEMENTS) {
				val placement = openListMenu(scenario)
				until(scenario, "the list's menu is placed $placement against its button") { placedAgainstItsButton(it, placement) }
				placements.add(placement)
				scenario.onActivity { click(it, "List menu") }
				await(scenario, LIST_MENU_CLOSED)
			}
			assertEquals(PLACEMENTS, placements.size)
		}
	}

	@Test
	fun theListsMenuFollowsItsRowAndIsShownAndTakesBackOnlyWhileTheRowIs() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			val placement = openListMenu(scenario)
			until(scenario, "the list's menu is placed against its button") { placedAgainstItsButton(it, placement) }

			// A list moves its rows as it scrolls, with no layout of the rest.
			val before = onActivity(scenario) { onScreen(element(it, "List menu"))[1] }
			scenario.onActivity { listView(it).scrollBy(0, dp(it, 8)) }
			until(scenario, "the list's menu followed its row") { activity ->
				onScreen(element(activity, "List menu"))[1] < before && placedAgainstItsButton(activity, placement)
			}

			// The list keeps the row's node while the row is just out of sight, in no view.
			scenario.onActivity { listView(it).scrollBy(0, dp(it, 96)) }
			until(scenario, "the list's menu went with its row") { activity ->
				elementOrNull(activity, "List menu") == null && elementOrNull(activity, "List menu item") == null
			}
			// A batch while the row is out of sight gives back to the activity.
			scenario.onActivity { click(it, "Snackbar") }
			texts(scenario) { texts -> texts.any { it.text == SNACKBAR } }

			scenario.onActivity { listView(it).scrollBy(0, -dp(it, 104)) }
			until(scenario, "the list's menu came back with its row") { placedAgainstItsButton(it, placement) }
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			await(scenario, LIST_MENU_CLOSED)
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
		scenario.onActivity { listView(it).scrollBy(0, -listView(it).height * 10) }
		if (LIST_MENU_CLOSED !in shown) {
			until(scenario, "the button of the list's menu is in sight") { elementOrNull(it, "List menu") != null }
			scenario.onActivity { click(it, "List menu") }
		}
		await(scenario, "Dialog: closed", "Menu: closed", LIST_MENU_CLOSED) { activity ->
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

	/** Whether the dialog's card is 16 dp from the bottom and the sides of what the system bars and the display cutout leave of the app's view. */
	private fun cardPadded(activity: GpuiActivity): Boolean {
		val view = gpuiView(activity)
		val card = element(activity, "Dialog")
		val safe = view.rootWindowInsets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
		val at = IntArray(2).also(card::getLocationInWindow)
		val padding = dp(activity, 16)
		return abs(at[0] - safe.left - padding) <= 1 &&
			abs(view.width - safe.right - padding - at[0] - card.width) <= 1 &&
			abs(view.height - safe.bottom - padding - at[1] - card.height) <= 1
	}

	/** Whether [view] is in the app's content, beneath its overlays. */
	private fun inContent(activity: GpuiActivity, view: View): Boolean {
		val content = gpuiView(activity).getChildAt(0)
		var at: View? = view
		while (at != null && at !== content) at = at.parent as? View
		return at === content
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

	/** Opens the list's menu and returns how it is placed, as the line above the list says. */
	private fun openListMenu(scenario: ActivityScenario<GpuiActivity>): String {
		scenario.onActivity { click(it, "List menu") }
		val line = texts(scenario) { texts -> texts.any { it.text.startsWith("List menu: ") && it.text != LIST_MENU_CLOSED } }
		return line.first { it.text.startsWith("List menu: ") }.text.removePrefix("List menu: ")
	}

	/** Whether the list's menu is placed against where its button is drawn as [placement] says. */
	private fun placedAgainstItsButton(activity: GpuiActivity, placement: String): Boolean {
		val button = drawn(elementOrNull(activity, "List menu") ?: return false)
		val menu = drawn(elementOrNull(activity, "List menu item") ?: return false)
		fun near(a: Int, b: Int) = abs(a - b) <= 1
		return when (placement) {
			"bottom start" -> near(menu.top, button.bottom) && near(menu.left, button.left)
			"right center" -> near(menu.left, button.right) && near(menu.centerY(), button.centerY())
			"top end" -> near(menu.bottom, button.top) && near(menu.right, button.right)
			"left start" -> near(menu.right, button.left) && near(menu.top, button.top)
			else -> error("no placement $placement")
		}
	}

	/** Where [view] is drawn on the screen, through each transform. */
	private fun drawn(view: View): Rect = onScreen(view).let { (x, y) -> Rect(x, y, x + view.width, y + view.height) }

	/** The view of the list, which comes after the line that says how its menu is placed. */
	private fun listView(activity: GpuiActivity): View {
		val line = checkNotNull(find(activity.findViewById(android.R.id.content)) { it.createAccessibilityNodeInfo().text?.startsWith("List menu: ") == true })
		val root = line.parent as ViewGroup
		return root.getChildAt(root.indexOfChild(line) + 1)
	}

	private fun dp(activity: GpuiActivity, dp: Int): Int = (dp * activity.resources.displayMetrics.density).roundToInt()

	/** Turns a mouse's wheel a step down over the middle of the rows. */
	private fun wheel(scenario: ActivityScenario<GpuiActivity>) = mouse(scenario, MotionEvent.ACTION_SCROLL, -1f) { rows(it) }

	/** Moves a mouse's pointer into the middle of the element labelled [label], or out of it, as [action] says. */
	private fun hover(scenario: ActivityScenario<GpuiActivity>, label: String, action: Int) = mouse(scenario, action, 0f) { element(it, label) }

	/**
	 * Has a mouse make [action] over the middle of the view that [over] finds, with its wheel turned [scroll] steps up.
	 * Android refuses a mouse's events that a test injects, so the event goes to the window's views as Android sends it
	 * to them.
	 */
	private fun mouse(scenario: ActivityScenario<GpuiActivity>, action: Int, scroll: Float, over: (GpuiActivity) -> View) {
		scenario.onActivity { activity ->
			val at = Rect().also { over(activity).getGlobalVisibleRect(it) }
			val pointer = MotionEvent.PointerProperties().apply { toolType = MotionEvent.TOOL_TYPE_MOUSE }
			val coords = MotionEvent.PointerCoords().apply {
				x = at.exactCenterX()
				y = at.exactCenterY()
				setAxisValue(MotionEvent.AXIS_VSCROLL, scroll)
			}
			val now = SystemClock.uptimeMillis()
			val event = MotionEvent.obtain(now, now, action, 1, arrayOf(pointer), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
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
		const val LIST_MENU_CLOSED = "List menu: closed"

		/** How many ways the list's menu is placed against its button, in turn. */
		const val PLACEMENTS = 4
	}
}
