package io.github.namecallfilter.gpui.examples

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Looks past the bounds of the example's parents for what is in them: a shadow and a moved box drawn past a parent and
 * its grandparent, and past a faded parent, faded, a red child cut off at its parent as GPUI's content mask cuts it, and
 * rows cut where the element that scrolls them and the list begin, whose shadows fall on the next row, faded while the
 * element and the list are. A box that its parent cuts off whole is not shown to accessibility services, nor one moved
 * out of the window.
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
	fun aFadedParentDrawsWhatIsInItAndItsShadowPastItselfFaded() {
		show { scenario ->
			awaitShown(scenario, FADED_BLUE, 36, 4, tolerance = 2) { element(it, "Moved faded") }
			var full = WHITE
			awaitScreen(scenario, 32, BELOW, "a shadow under Up", { element(it, "Up") }) { shown ->
				full = shown
				shaded(shown, WHITE)
			}
			awaitScreen(scenario, 32, BELOW, "a fainter shadow under Up faded than under Up", { element(it, "Up faded") }) {
				shaded(it, WHITE, FAINT) && shaded(full, it, FAINT)
			}
		}
	}

	@Test
	fun aParentThatStopsHidingWhatOverflowsItDrawsItPastItselfAndCutsItOffAgainOnceItHidesItAgain() {
		show { scenario ->
			val toggle = texts(scenario) { texts -> texts.any { it.text == "Toggle cut" } }.first { it.text == "Toggle cut" }
			awaitShown(scenario, WHITE, 36, 4, tolerance = 2) { element(it, "Moved cut") }
			tap(toggle)
			awaitShown(scenario, BLUE, 36, 4, tolerance = 2) { element(it, "Moved cut") }
			tap(toggle)
			awaitShown(scenario, WHITE, 36, 4, tolerance = 2) { element(it, "Moved cut") }
		}
	}

	@Test
	fun accessibilityServicesAreShownABoxThatItsParentCutsOffInPartAndNotOneItCutsOffWhole() {
		show { scenario ->
			onActivity(scenario) { activity ->
				assertTrue("Moved cut is shown", element(activity, "Moved cut").createAccessibilityNodeInfo().isVisibleToUser)
				assertFalse("Out cut is not shown", element(activity, "Out cut").createAccessibilityNodeInfo().isVisibleToUser)
			}
		}
	}

	@Test
	fun accessibilityServicesAreNotShownABoxOutOfTheWindowThoughNothingCutsItOff() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val info = element(activity, "Off screen").createAccessibilityNodeInfo()
				assertFalse("Off screen is not shown", info.isVisibleToUser)
			}
		}
	}

	@Test
	fun aParentThatHidesWhatOverflowsItCutsItOffBothWaysToGpuisContentMask() {
		show { scenario ->
			// The red child is 8 dp past its parent's edges, 72 dp wide, and the border is 4 dp wide.
			for ((label, sides, top) in listOf(
				Triple("Visible", true, true),
				Triple("Both", false, false),
				Triple("Across", true, false),
				Triple("Down", false, true),
				Triple("Clear", true, true),
			)) {
				val outside = if (label == "Visible") ::red else ::white
				awaitScreen(scenario, 4, 28, "past $label's left", { element(it, label) }, outside)
				awaitScreen(scenario, 68, 28, "past $label's right", { element(it, label) }, outside)
				awaitScreen(scenario, 36, 4, "past $label's top", { element(it, label) }, outside)
				awaitScreen(scenario, 10, 28, "in $label's left border", { element(it, label) }, if (sides) ::red else ::gray)
				awaitScreen(scenario, 62, 28, "in $label's right border", { element(it, label) }, if (sides) ::red else ::gray)
				awaitScreen(scenario, 36, 10, "in $label's top border", { element(it, label) }, if (top) ::red else ::gray)
			}
			// An overlay takes no room from the child, which is 12 dp past its parent's edges, and does not inset the cut.
			awaitScreen(scenario, 8, 28, "past Overlay's left", { element(it, "Overlay") }, ::white)
			awaitScreen(scenario, 40, 8, "past Overlay's top", { element(it, "Overlay") }, ::white)
			awaitScreen(scenario, 14, 28, "in Overlay's left border", { element(it, "Overlay") }, ::red)
			awaitScreen(scenario, 40, 14, "in Overlay's top border", { element(it, "Overlay") }, ::red)
		}
	}

	@Test
	fun aRowScrolledHalfOutIsCutOffWhereTheElementThatScrollsItBeginsAndCastsItsShadowOnTheNextRow() =
		checkRowsUnder("Scroll band", "Scrolled 1")

	@Test
	fun aListRowScrolledHalfOutIsCutOffWhereTheListBeginsAndCastsItsShadowOnTheNextRow() = checkRowsUnder("List band", "Row 1")

	@Test
	fun theShadowsOfRowsAreFadedWhileTheElementThatScrollsThemAndTheListAre() {
		show { scenario ->
			awaitScrolled(scenario, "Scroll band")
			awaitScrolled(scenario, "List band")
			val boxes = listOf("Scrolled 1", "Row 1")
			val full = boxes.map { box ->
				var shown = GRAY
				awaitScreen(scenario, 40, BELOW, "a shadow under $box", { element(it, box) }) {
					shown = it
					shaded(it, GRAY)
				}
				darkness(shown, GRAY)
			}
			val toggle = texts(scenario) { texts -> texts.any { it.text == "Toggle fade" } }.first { it.text == "Toggle fade" }
			tap(toggle)
			for ((box, dark) in boxes.zip(full)) {
				awaitScreen(scenario, 40, BELOW, "a shadow under $box fainter than $dark darker", { element(it, box) }) {
					darkness(it, FADED_GRAY) in FAINT..dark - FAINT
				}
			}
			tap(toggle)
			for ((box, dark) in boxes.zip(full)) {
				awaitScreen(scenario, 40, BELOW, "a shadow under $box $dark darker again", { element(it, box) }) {
					darkness(it, GRAY) >= dark - FAINT
				}
			}
		}
	}

	/** Checks the rows under [band], whose second row's box is labelled [second]. */
	private fun checkRowsUnder(band: String, second: String) {
		show { scenario ->
			awaitScrolled(scenario, band)
			awaitScreen(scenario, 40, BELOW, "a shadow under $second", { element(it, second) }) { shaded(it, GRAY) }
		}
	}

	/** Waits until the rows under [band] are shown scrolled half a row down. */
	private fun awaitScrolled(scenario: ActivityScenario<GpuiActivity>, band: String) {
		val width = onActivity(scenario) { activity ->
			val shown = element(activity, band)
			(shown.width / shown.resources.displayMetrics.density).toInt()
		}
		// The second row's box, on the right, is 20 dp down only once the rows are scrolled.
		awaitShown(scenario, WHITE, width - 4, 40 + 30, tolerance = 2) { element(it, band) }
		awaitShown(scenario, BLUE, 4, 30, tolerance = 2) { element(it, band) }
	}

	/** Shows the example to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Row 1" } }
			check(scenario)
		}
	}

	/** Whether [color] is darker than [than] by [by] in each channel, as a shadow cast on it is. */
	private fun shaded(color: Int, than: Int, by: Int = SHADED): Boolean =
		(0 until 24 step 8).all { (color shr it and 0xff) <= (than shr it and 0xff) - by }

	/** How much darker [color] is than [than], a gray, in each channel, where a shadow is cast on it. */
	private fun darkness(color: Int, than: Int): Int = (than and 0xff) - (color and 0xff)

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

		/** [GRAY] at half its opacity over [WHITE]. */
		const val FADED_GRAY = 0xffeeeeee.toInt()
		const val BLUE = 0xff3b6ea5.toInt()

		/** [BLUE] at half its opacity over [WHITE]. */
		const val FADED_BLUE = 0xff9db7d2.toInt()

		/** The dp down from a box's top to just under it. */
		const val BELOW = 41

		/** How much darker each channel of a shadow is than what it is cast on, at the least. */
		const val SHADED = 6

		/** How much darker each channel of a shadow faded to half is than what it is cast on, and lighter than the shadow. */
		const val FAINT = 2
	}
}
