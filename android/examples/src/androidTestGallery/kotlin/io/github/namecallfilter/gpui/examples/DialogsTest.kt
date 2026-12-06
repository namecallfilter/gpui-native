package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Opens and closes the gallery's dialogs: an alert dialog, one with an icon and a basic dialog of the app's own content,
 * each shown by a button, and a line that says what closed the dialog last.
 */
@RunWith(AndroidJUnit4::class)
class DialogsTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Test
	fun anAlertDialogIsItsContainerColor280DpWideInTheMiddleOfTheSafeAreaOverAScrim() {
		inBaseline(::show) { scenario ->
			open(scenario, "Show alert dialog", ALERT)
			awaitShown(scenario, SURFACE_CONTAINER_HIGH, INSIDE, INSIDE) { pane(it, ALERT) }
			awaitShown(scenario, SCRIMMED_SURFACE, BESIDE, INSIDE, tolerance = 1) { pane(it, ALERT) }
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (true) {
				val (width, off) = onActivity(scenario) { activity ->
					val pane = pane(activity, ALERT)
					val content = activity.findViewById<View>(android.R.id.content)
					val safe = insets(content, WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
					val at = IntArray(2).also { pane.getLocationOnScreen(it) }
					val origin = IntArray(2).also { content.getLocationOnScreen(it) }
					val across = origin[0] + (safe.left + content.width - safe.right) / 2f - (at[0] + pane.width / 2f)
					val down = origin[1] + (safe.top + content.height - safe.bottom) / 2f - (at[1] + pane.height / 2f)
					pane.width / activity.resources.displayMetrics.density to maxOf(abs(across), abs(down))
				}
				if (abs(width - 280) < 1 && off <= 1) break
				check(SystemClock.uptimeMillis() < deadline) {
					"the dialog is $width dp wide and $off pixels from the middle of the safe area"
				}
				SystemClock.sleep(50)
			}
			tap(text(scenario, "Cancel"))
			closed(scenario, "Cancel")
		}
	}

	@Test
	fun aTapOnTheDialogLeavesItOpenAndATapOutsideItOrBackAsksTheAppToCloseIt() {
		show { scenario ->
			open(scenario, "Show alert dialog", ALERT)
			tap(text(scenario, ALERT))
			tap(text(scenario, "Your draft will be lost."))
			tap(text(scenario, "Cancel"))
			closed(scenario, "Cancel")

			open(scenario, "Show alert dialog", ALERT)
			val (x, y) = onActivity(scenario) { activity ->
				val at = IntArray(2).also { pane(activity, ALERT).getLocationOnScreen(it) }
				at[0] / 2 to at[1] + pane(activity, ALERT).height / 2
			}
			tap(x, y)
			closed(scenario, "a tap outside")

			open(scenario, "Show alert dialog", ALERT)
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			closed(scenario, "back")
		}
	}

	@Test
	fun eachButtonOfADialogClosesIt() {
		show { scenario ->
			for ((button, shown, action) in listOf(
				Triple("Show alert dialog", ALERT, "Discard"),
				Triple("Show alert dialog", ALERT, "Cancel"),
				Triple("Show dialog with icon", WITH_ICON, "Add"),
				Triple("Show dialog with icon", WITH_ICON, "Not now"),
				Triple("Show basic dialog", "Red, green or blue?", "Done"),
			)) {
				open(scenario, button, shown)
				tap(text(scenario, action))
				closed(scenario, action)
			}
		}
	}

	@Test
	fun eachDialogIsAPaneThatTellsServicesItsTitleWhenItAppearsAndGoes() {
		val automation = instrumentation.uiAutomation
		show { scenario ->
			servicesOn(scenario)
			for ((button, title) in listOf(
				"Show alert dialog" to ALERT,
				"Show dialog with icon" to WITH_ICON,
				"Show basic dialog" to "Pick a color",
			)) {
				automation.executeAndWaitForEvent(
					{ tap(text(scenario, button)) },
					{ paneChanged(it, AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_APPEARED, title) },
					5_000,
				)
				automation.executeAndWaitForEvent(
					{ instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK) },
					{ paneChanged(it, AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED, title) },
					5_000,
				)
				closed(scenario, "back")
			}
		}
	}

	/** Shows the gallery's dialogs, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Dialogs")
			texts(scenario) { texts -> texts.any { it.text == "Closed by: nothing yet" } }
			check(scenario)
		}
	}

	/** Taps the button labelled [button] and waits until the dialog it shows shows [text]. */
	private fun open(scenario: ActivityScenario<GpuiActivity>, button: String, text: String) {
		tap(text(scenario, button))
		texts(scenario) { texts -> texts.any { it.text == text } }
	}

	/** Waits until the line says [by] closed the dialog last, and no dialog is shown. */
	private fun closed(scenario: ActivityScenario<GpuiActivity>, by: String) {
		texts(scenario) { texts -> texts.any { it.text == "Closed by: $by" } && texts.none { it.text in BUTTONS } }
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, text: String): Text =
		texts(scenario) { texts -> texts.any { it.text == text } }.first { it.text == text }

	/** The view of the dialog titled [title], which is the pane of that title. */
	private fun pane(activity: GpuiActivity, title: String): View =
		views(activity.findViewById(android.R.id.content)).single { it.accessibilityPaneTitle?.toString() == title }

	/** Waits until the app's process hears that an accessibility service is on, as the tests' own is. */
	private fun servicesOn(scenario: ActivityScenario<GpuiActivity>) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario) { it.getSystemService(AccessibilityManager::class.java).isEnabled }) {
			check(SystemClock.uptimeMillis() < deadline) { "the app never heard that a service is on" }
			SystemClock.sleep(16)
		}
	}

	/** Whether [event] tells that the pane titled [title] changed as [change] says. */
	private fun paneChanged(event: AccessibilityEvent, change: Int, title: String): Boolean =
		event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
			event.contentChangeTypes and change != 0 &&
			event.text.map { it.toString() } == listOf(title)

	private companion object {
		/** The alert dialog's title. */
		const val ALERT = "Discard draft?"

		/** The title of the dialog with an icon. */
		const val WITH_ICON = "Add a contact?"

		/** Material's baseline light `surfaceContainerHigh`, a dialog's container. */
		const val SURFACE_CONTAINER_HIGH = 0xffece6f0.toInt()

		/** Material's baseline light `surface`, which the gallery is drawn on, under `scrim` at 0.32. */
		const val SCRIMMED_SURFACE = 0xffaca8ad.toInt()

		/** The dp across and down from a dialog's top left to a point in its container, past its round corner. */
		const val INSIDE = 12

		/** The dp across from a dialog's left to a point beside it, on the scrim. */
		const val BESIDE = -16

		/** A button of each dialog. */
		val BUTTONS = setOf("Cancel", "Not now", "Done")
	}
}
