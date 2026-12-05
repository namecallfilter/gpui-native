package io.github.namecallfilter.gpui.examples

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Looks past the bounds of the example's parents for what is in them: a shadow and a moved box drawn past a parent and
 * its grandparent, a red child cut off at its parent as GPUI's content mask cuts it, and rows cut where the element
 * that scrolls them and the list begin.
 */
@RunWith(AndroidJUnit4::class)
class OverflowTest {
	@Test
	fun aRaisedBoxCastsItsShadowPastItsParentAndItsGrandparentUnlessItsParentCutsItOff() {
		show { scenario ->
			awaitScreen(scenario, 32, BELOW, "a shadow under Up", { element(it, "Up") }) { shaded(it, WHITE) }
			awaitShown(scenario, WHITE, 32, BELOW, tolerance = 2) { element(it, "Up cut") }
		}
	}

	@Test
	fun aMovedBoxIsDrawnPastItsParentAndItsGrandparentUnlessItsParentCutsItOff() {
		show { scenario ->
			// 36 dp into the box, which is moved 40 dp right, is 12 dp past its parent and the gray area.
			awaitShown(scenario, BLUE, 36, 4, tolerance = 2) { element(it, "Moved") }
			awaitShown(scenario, WHITE, 36, 4, tolerance = 2) { element(it, "Moved cut") }
		}
	}

	@Test
	fun aParentThatHidesWhatOverflowsItCutsItOffBothWaysToGpuisContentMask() {
		show { scenario ->
			// The red child is 8 dp past its parent's edges, and the border is 4 dp wide.
			for ((label, left, top) in listOf(
				Triple("Visible", true, true),
				Triple("Both", false, false),
				Triple("Across", true, false),
				Triple("Down", false, true),
				Triple("Clear", true, true),
			)) {
				val outside = if (label == "Visible") ::red else ::white
				awaitScreen(scenario, 4, 28, "past $label's left", { element(it, label) }, outside)
				awaitScreen(scenario, 36, 4, "past $label's top", { element(it, label) }, outside)
				awaitScreen(scenario, 10, 28, "in $label's left border", { element(it, label) }, if (left) ::red else ::gray)
				awaitScreen(scenario, 36, 10, "in $label's top border", { element(it, label) }, if (top) ::red else ::gray)
			}
		}
	}

	@Test
	fun aRowScrolledHalfOutIsCutOffWhereTheElementThatScrollsItBegins() {
		show { scenario ->
			// The second row, which is green, is 20 dp down the element only once it is scrolled.
			awaitShown(scenario, GREEN, 4, 40 + 30, tolerance = 2) { element(it, "Scroll band") }
			awaitShown(scenario, BLUE, 4, 30, tolerance = 2) { element(it, "Scroll band") }
		}
	}

	@Test
	fun aListRowScrolledHalfOutIsCutOffWhereTheListBeginsAndCastsItsShadowOnTheNextRow() {
		show { scenario ->
			val width = onActivity(scenario) { activity ->
				val band = element(activity, "List band")
				(band.width / band.resources.displayMetrics.density).toInt()
			}
			// The second row's box, on the right, is 20 dp down the list only once it is scrolled.
			awaitShown(scenario, WHITE, width - 4, 40 + 30, tolerance = 2) { element(it, "List band") }
			awaitShown(scenario, BLUE, 4, 30, tolerance = 2) { element(it, "List band") }
			awaitScreen(scenario, 40, BELOW, "a shadow under Row 1", { element(it, "Row 1") }) { shaded(it, GRAY) }
		}
	}

	/** Shows the example to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Row 1" } }
			check(scenario)
		}
	}

	/** Whether [color] is darker than [than] in each channel, as a shadow cast on it is. */
	private fun shaded(color: Int, than: Int): Boolean =
		(0 until 24 step 8).all { (color shr it and 0xff) <= (than shr it and 0xff) - SHADED }

	/** Whether [color] is the red child's, under the border or not. */
	private fun red(color: Int): Boolean = (color shr 16 and 0xff) - (color shr 8 and 0xff) >= 0x40

	/** Whether [color] is the parent's gray under the border. */
	private fun gray(color: Int): Boolean {
		val (r, g, b) = listOf(16, 8, 0).map { color shr it and 0xff }
		return abs(r - g) <= 8 && abs(g - b) <= 8 && r < 0xc0
	}

	private fun white(color: Int): Boolean = (0 until 24 step 8).all { (color shr it and 0xff) >= 0xfd }

	private companion object {
		const val WHITE = 0xffffffff.toInt()
		const val GRAY = 0xffdddddd.toInt()
		const val BLUE = 0xff3b6ea5.toInt()
		const val GREEN = 0xff00ff00.toInt()

		/** The dp down from a box's top to just under it. */
		const val BELOW = 41

		/** How much darker each channel of a shadow is than what it is cast on, at the least. */
		const val SHADED = 6
	}
}
