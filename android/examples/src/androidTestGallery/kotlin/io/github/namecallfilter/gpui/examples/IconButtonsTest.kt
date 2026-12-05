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
 * Taps, presses and reads the gallery's icon buttons, a row of each kind with one that the kind's name labels and one
 * that is disabled, and a line that counts the clicks and names the icon button clicked last.
 */
@RunWith(AndroidJUnit4::class)
class IconButtonsTest {
	@Test
	fun aTapOnEachIconButtonClicksItAndOneOnADisabledIconButtonDoesNot() {
		show { scenario ->
			KINDS.forEachIndexed { index, kind ->
				tap(middle(scenario, kind))
				clicked(scenario, index + 1, kind)
			}
			for (kind in KINDS) tap(middle(scenario, "$kind disabled"))
			tap(middle(scenario, "Filled"))
			clicked(scenario, KINDS.size + 1, "Filled")
		}
	}

	@Test
	fun aTouchInTheBox48DpSquareAroundAnIconButtonClicksIt() {
		show { scenario ->
			val container = container(scenario, "Tonal")
			val density = onActivity(scenario) { it.resources.displayMetrics.density }
			tap(container.left - 2 * density to container.exactCenterY())
			clicked(scenario, 1, "Tonal")
			tap(container.exactCenterX() to container.top - 2 * density)
			clicked(scenario, 2, "Tonal")
		}
	}

	@Test
	fun anIconButtonsCornersSquareWhileItIsPressedAndRoundAgainOnceItIsLetGo() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, SURFACE, CORNER, CORNER, tolerance = 2) { described(it, "Filled") }
			val filled = middle(scenario, "Filled")
			val down = SystemClock.uptimeMillis()
			touch(MotionEvent.ACTION_DOWN, down, filled)
			try {
				awaitShown(scenario, PRIMARY, CORNER, CORNER, tolerance = 24) { described(it, "Filled") }
			} finally {
				touch(MotionEvent.ACTION_UP, down, filled)
			}
			awaitShown(scenario, SURFACE, CORNER, CORNER, tolerance = 2) { described(it, "Filled") }
		}
	}

	@Test
	fun accessibilityServicesAreToldEachIconButtonIsAButtonWithItsLabelInItsBoxAndWhichAreDisabled() {
		show { scenario ->
			val density = onActivity(scenario) { it.resources.displayMetrics.density }
			for (kind in KINDS) {
				val (enabled, disabled) = onActivity(scenario) { activity ->
					listOf(kind, "$kind disabled").map { described(activity, it).createAccessibilityNodeInfo() }
				}
				for ((info, label) in listOf(enabled to kind, disabled to "$kind disabled")) {
					assertEquals("android.widget.Button", info.className)
					assertEquals(label, info.contentDescription?.toString())
					val bounds = Rect().also { info.getBoundsInScreen(it) }
					assertTrue("$label's bounds are 48 dp square: $bounds", listOf(bounds.width(), bounds.height()).all { abs(it - 48 * density) <= 1 })
				}
				assertTrue(enabled.isEnabled && enabled.isClickable)
				assertFalse(disabled.isEnabled || disabled.isClickable)
			}
		}
	}

	/** Shows the gallery's icon buttons, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Icon buttons")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	/** Where on the screen the container of the icon button labelled [label] is. */
	private fun container(scenario: ActivityScenario<GpuiActivity>, label: String): Rect =
		onActivity(scenario) { activity -> Rect().also { described(activity, label).getGlobalVisibleRect(it) } }

	/** The middle of the container of the icon button labelled [label], on the screen. */
	private fun middle(scenario: ActivityScenario<GpuiActivity>, label: String): Pair<Float, Float> =
		container(scenario, label).let { it.exactCenterX() to it.exactCenterY() }

	/** Puts a finger down at [at] on the screen and lifts it there. */
	private fun tap(at: Pair<Float, Float>) {
		val down = SystemClock.uptimeMillis()
		touch(MotionEvent.ACTION_DOWN, down, at)
		touch(MotionEvent.ACTION_UP, down, at)
	}

	/** Sends the screen a touch of [action] at [at], of a finger that went down at [downTime]. */
	private fun touch(action: Int, downTime: Long, at: Pair<Float, Float>) {
		val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, at.first, at.second, 0)
		event.source = InputDevice.SOURCE_TOUCHSCREEN
		InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
		event.recycle()
	}

	/** Waits for the line that says the icon buttons were clicked [clicks] times, the last on [label]. */
	private fun clicked(scenario: ActivityScenario<GpuiActivity>, clicks: Int, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Clicks: $clicks, the last on $label" } }
	}

	private companion object {
		val KINDS = listOf("Standard", "Filled", "Tonal", "Outlined")

		/** Material's baseline light `surface`, which the gallery is drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `primary`, a filled icon button's container. */
		const val PRIMARY = 0xff6750a4.toInt()

		/**
		 * The dp across and down from an icon button's top left at which its container is drawn while its corners are
		 * 8 dp, pressed, and not while they are 20 dp.
		 */
		const val CORNER = 3
	}
}
