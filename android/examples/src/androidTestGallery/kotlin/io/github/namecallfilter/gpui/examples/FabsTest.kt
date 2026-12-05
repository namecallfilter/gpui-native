package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.max

/**
 * Taps and reads the gallery's FABs, one of each size, which its size labels, and a line that counts the clicks and
 * names the FAB clicked last.
 */
@RunWith(AndroidJUnit4::class)
class FabsTest {
	@Test
	fun aTapOnEachFabClicksIt() {
		show { scenario ->
			SIZES.keys.forEachIndexed { index, label ->
				tap(container(scenario, label))
				clicked(scenario, index + 1, label)
			}
		}
	}

	@Test
	fun aTouchInTheBox48DpSquareAroundASmallFabClicksIt() {
		show { scenario ->
			val container = container(scenario, "Small FAB").bounds
			val outside = onActivity(scenario) { (2 * it.resources.displayMetrics.density).toInt() }
			tap(at(container.left - outside, container.centerY()))
			clicked(scenario, 1, "Small FAB")
			tap(at(container.centerX(), container.top - outside))
			clicked(scenario, 2, "Small FAB")
		}
	}

	@Test
	fun eachFabCastsAShadowUnderItsContainer() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, SURFACE, 20, -20, tolerance = 2) { described(it, "Small FAB") }
			for ((label, size) in SIZES) {
				awaitScreen(scenario, size / 2, size, "a shadow on the surface under $label", { described(it, label) }) { shown ->
					(0 until 24 step 8).all { (shown shr it and 0xff) <= (SURFACE shr it and 0xff) - SHADED }
				}
			}
		}
	}

	@Test
	fun accessibilityServicesAreToldEachFabIsAButtonWithItsLabelInItsBox() {
		show { scenario ->
			val density = onActivity(scenario) { it.resources.displayMetrics.density }
			for ((label, size) in SIZES) {
				val info = onActivity(scenario) { described(it, label).createAccessibilityNodeInfo() }
				assertEquals("android.widget.Button", info.className)
				assertEquals(label, info.contentDescription?.toString())
				assertTrue(info.isEnabled && info.isClickable)
				val bounds = Rect().also { info.getBoundsInScreen(it) }
				val box = max(size, 48) * density
				assertTrue("$label's bounds are ${max(size, 48)} dp square: $bounds", listOf(bounds.width(), bounds.height()).all { abs(it - box) <= 1 })
			}
		}
	}

	/** Shows the gallery's FABs, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "FABs")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	/** The container of the FAB labelled [label], where it is on the screen, which a touch goes to the middle of. */
	private fun container(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		onActivity(scenario) { activity -> Text(label, Rect().also { described(activity, label).getGlobalVisibleRect(it) }) }

	/** The point [x], [y] on the screen, where a touch goes. */
	private fun at(x: Int, y: Int): Text = Text("", Rect(x, y, x, y))

	/** Waits for the line that says the FABs were clicked [clicks] times, the last on [label]. */
	private fun clicked(scenario: ActivityScenario<GpuiActivity>, clicks: Int, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Clicks: $clicks, the last on $label" } }
	}

	private companion object {
		/** The width and height of each FAB's container, in dp, by its label. */
		val SIZES = linkedMapOf("FAB" to 56, "Small FAB" to 40, "Medium FAB" to 80, "Large FAB" to 96)

		/** Material's baseline light `surface`, which the gallery is drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** How much darker than the surface each channel of a shadow cast on it is, at the least. */
		const val SHADED = 4
	}
}
