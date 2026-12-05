package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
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
				tap(container(scenario, kind))
				clicked(scenario, index + 1, kind)
			}
			for (kind in KINDS) tap(container(scenario, "$kind disabled"))
			tap(container(scenario, "Filled"))
			clicked(scenario, KINDS.size + 1, "Filled")
		}
	}

	@Test
	fun aTouchInTheBox48DpSquareAroundAnIconButtonClicksIt() {
		show { scenario ->
			val container = container(scenario, "Tonal").bounds
			val outside = onActivity(scenario) { (2 * it.resources.displayMetrics.density).toInt() }
			tap(at(container.left - outside, container.centerY()))
			clicked(scenario, 1, "Tonal")
			tap(at(container.centerX(), container.top - outside))
			clicked(scenario, 2, "Tonal")
		}
	}

	@Test
	fun anIconButtonsCornersSquareWhileItIsPressedAndRoundAgainOnceItIsLetGo() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, SURFACE, CORNER, CORNER, tolerance = 2) { described(it, "Filled") }
			val filled = container(scenario, "Filled")
			val down = SystemClock.uptimeMillis()
			touch(filled, MotionEvent.ACTION_DOWN, down)
			try {
				awaitShown(scenario, PRIMARY, CORNER, CORNER, tolerance = 24) { described(it, "Filled") }
			} finally {
				touch(filled, MotionEvent.ACTION_UP, down)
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

	/** The container of the icon button labelled [label], where it is on the screen, which a touch goes to the middle of. */
	private fun container(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		onActivity(scenario) { activity -> Text(label, Rect().also { described(activity, label).getGlobalVisibleRect(it) }) }

	/** The point [x], [y] on the screen, where a touch goes. */
	private fun at(x: Int, y: Int): Text = Text("", Rect(x, y, x, y))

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
