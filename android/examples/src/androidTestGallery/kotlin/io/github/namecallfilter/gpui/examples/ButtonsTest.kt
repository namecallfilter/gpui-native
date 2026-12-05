package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Taps, presses and reads the gallery's buttons, a row of each kind with one that shows the kind's name, one with an
 * icon and one that is disabled, and a line that counts the clicks and names the button clicked last.
 */
@RunWith(AndroidJUnit4::class)
class ButtonsTest {
	@Test
	fun aTapOnEachButtonClicksItAndOneOnADisabledButtonDoesNot() {
		show { scenario ->
			val enabled = KINDS.flatMap { listOf(it, "$it with icon") }
			enabled.forEachIndexed { index, label ->
				tap(text(scenario, label))
				clicked(scenario, index + 1, label)
			}
			for (kind in KINDS) tap(text(scenario, "$kind disabled"))
			tap(text(scenario, "Filled"))
			clicked(scenario, enabled.size + 1, "Filled")
		}
	}

	@Test
	fun aTouchInTheBox48DpTallAroundAButtonClicksIt() {
		show { scenario ->
			val container = onActivity(scenario) { activity ->
				Rect().also { element(activity, "Tonal").getGlobalVisibleRect(it) }
			}
			val density = onActivity(scenario) { it.resources.displayMetrics.density }
			val down = SystemClock.uptimeMillis()
			for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
				val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, container.exactCenterX(), container.top - 2 * density, 0)
				event.source = InputDevice.SOURCE_TOUCHSCREEN
				InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
				event.recycle()
			}
			clicked(scenario, 1, "Tonal")
		}
	}

	@Test
	fun aButtonsCornersSquareWhileItIsPressedAndRoundAgainOnceItIsLetGo() {
		showInBaseline { scenario ->
			awaitShown(scenario, SURFACE, CORNER, CORNER, tolerance = 2) { element(it, "Filled") }
			val down = SystemClock.uptimeMillis()
			val filled = text(scenario, "Filled")
			touch(filled, MotionEvent.ACTION_DOWN, down)
			try {
				awaitShown(scenario, PRIMARY, CORNER, CORNER, tolerance = 24) { element(it, "Filled") }
			} finally {
				touch(filled, MotionEvent.ACTION_UP, down)
			}
			awaitShown(scenario, SURFACE, CORNER, CORNER, tolerance = 2) { element(it, "Filled") }
		}
	}

	@Test
	fun anElevatedButtonCastsAShadowUnderItsContainerUnlessItIsDisabled() {
		showInBaseline { scenario ->
			awaitShown(scenario, SURFACE, ACROSS, UNDER, tolerance = 2) { element(it, "Elevated disabled") }
			awaitScreen(scenario, ACROSS, UNDER, "a shadow on the surface", { element(it, "Elevated") }) { shown ->
				(0 until 24 step 8).all { (shown shr it and 0xff) <= (SURFACE shr it and 0xff) - SHADED }
			}
		}
	}

	@Test
	fun accessibilityServicesAreToldEachButtonIsOneInItsBoxAndWhichAreDisabled() {
		show { scenario ->
			for (kind in KINDS) {
				val (enabled, disabled) = onActivity(scenario) { activity ->
					listOf(kind, "$kind disabled").map { element(activity, it).createAccessibilityNodeInfo() }
				}
				for (info in listOf(enabled, disabled)) {
					assertEquals("android.widget.Button", info.className)
					val bounds = Rect().also { info.getBoundsInScreen(it) }
					val density = onActivity(scenario) { it.resources.displayMetrics.density }
					assertTrue("$kind's bounds are 48 dp tall: $bounds", abs(bounds.height() - 48 * density) <= 1)
				}
				assertTrue(enabled.isEnabled && enabled.isClickable)
				assertFalse(disabled.isEnabled || disabled.isClickable)
			}
		}
	}

	/** Shows the gallery's buttons, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Buttons")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	/** Shows the gallery's buttons in the light baseline colors to [check], and then has the app take the system's again. */
	private fun showInBaseline(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		shell("cmd uimode night no")
		show { scenario ->
			// The app outlives the activity, and keeps the theme it is given for the next test.
			try {
				scenario.onActivity { click(it, "Baseline colors") }
				check(scenario)
			} finally {
				scenario.onActivity { click(it, "System colors") }
			}
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** Waits for the line that says the buttons were clicked [clicks] times, the last on [label]. */
	private fun clicked(scenario: ActivityScenario<GpuiActivity>, clicks: Int, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Clicks: $clicks, the last on $label" } }
	}

	private companion object {
		val KINDS = listOf("Elevated", "Filled", "Tonal", "Outlined", "Text")

		/** Material's baseline light `surface`, which the gallery is drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `primary`, a filled button's container. */
		const val PRIMARY = 0xff6750a4.toInt()

		/**
		 * The dp across and down from a button's top left at which its container is drawn while its corners are
		 * 8 dp, pressed, and not while they are 20 dp.
		 */
		const val CORNER = 3

		/** The dp across from a button's left to a point just above the straight part of its bottom edge. */
		const val ACROSS = 29

		/** The dp down from the top of a button's container to just under it, in its box. */
		const val UNDER = 41

		/** How much darker than the surface each channel of a shadow cast on it is, at the least. */
		const val SHADED = 4
	}
}
