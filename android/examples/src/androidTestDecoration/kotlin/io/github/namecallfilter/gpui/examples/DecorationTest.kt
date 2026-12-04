package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads the screen, since a box's shadows are drawn by its parent, and a view's own drawing, as
 * [Drawn] reads it, has neither them nor its fading.
 */
@RunWith(AndroidJUnit4::class)
class DecorationTest {
	@Test
	fun aBorderIsDrawnInsideTheRoundedCornersOfItsBox() {
		show { scenario ->
			awaitShown(scenario, WHITE, 0, 0) { element(it, "Border") }
			awaitShown(scenario, BLUE, 1, 30) { element(it, "Border") }
			awaitShown(scenario, BLUE, 50, 58) { element(it, "Border") }
			awaitShown(scenario, GRAY, 50, 50) { element(it, "Border") }
		}
	}

	@Test
	fun aBorderIsDrawnOverWhatReachesUnderIt() {
		show { scenario ->
			awaitShown(scenario, RED, 2, 30) { element(it, "Over") }
			awaitShown(scenario, RED, 50, 38) { element(it, "Over") }
			awaitShown(scenario, GREEN, 50, 30) { element(it, "Over") }
		}
	}

	@Test
	fun roundedCornersCutWhatIsInTheirBox() {
		show { scenario ->
			awaitShown(scenario, WHITE, 2, 2) { element(it, "Round") }
			awaitShown(scenario, WHITE, 77, 77) { element(it, "Round") }
			awaitShown(scenario, GREEN, 40, 60) { element(it, "Round") }
			awaitShown(scenario, WHITE, 3, 3) { element(it, "Corner") }
			awaitShown(scenario, GREEN, 77, 3) { element(it, "Corner") }
			awaitShown(scenario, GREEN, 3, 77) { element(it, "Corner") }
		}
	}

	@Test
	fun aShadowIsTheBoxMovedAndGrownUnderIt() {
		show { scenario ->
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Sharp") }
			awaitShown(scenario, GRAY, 20, 50) { element(it, "Sharp") }
			awaitShown(scenario, GRAY, 45, 20) { element(it, "Sharp") }
			awaitShown(scenario, Color.BLACK, -2, 20) { element(it, "Spread") }
			awaitShown(scenario, Color.BLACK, 20, 42) { element(it, "Spread") }
			awaitShown(scenario, GRAY, -6, 20) { element(it, "Spread") }
		}
	}

	@Test
	fun aBlurredShadowFadesOverThreeOfItsStandardDeviations() {
		show { scenario ->
			// A Gaussian blur with a standard deviation of 4 dp covers 35% of the middle of the second
			// dp past an edge, and 8% of the middle of the sixth.
			awaitShown(scenario, gray(0x8f), -2, 20, BLURRED) { element(it, "Blurred") }
			awaitShown(scenario, gray(0xca), -6, 20, BLURRED) { element(it, "Blurred") }
			awaitShown(scenario, GRAY, -14, 20, BLURRED) { element(it, "Blurred") }
		}
	}

	@Test
	fun aShadowIsCutWhereItsBoxsParentEnds() {
		show { scenario ->
			awaitShown(scenario, Color.BLACK, 20, 35) { element(it, "Cut") }
			awaitShown(scenario, WHITE, 20, 45) { element(it, "Cut") }
		}
	}

	@Test
	fun aShadowPastTheEndOfWhatScrollsItIsCutWhereItsScrollingBoxEnds() {
		show { scenario ->
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Scrolled") }
			awaitShown(scenario, GRAY, 20, 50) { element(it, "Scrolled") }
		}
	}

	@Test
	fun aFadedBoxIsDrawnWithItsShadowAtHalfAndAClickShowsThemWhole() {
		show { scenario ->
			val faded = texts(scenario) { true }.any { it.text == "Faded" }
			if (!faded) fade(scenario, "Solid")
			awaitShown(scenario, HALF, 20, 30, ANTIALIASED) { element(it, "Faded") }
			awaitShown(scenario, HALF, 20, 64, ANTIALIASED) { element(it, "Faded") }

			fade(scenario, "Faded")
			awaitShown(scenario, Color.BLACK, 20, 30) { element(it, "Solid") }
			awaitShown(scenario, Color.BLACK, 20, 64) { element(it, "Solid") }

			if (faded) fade(scenario, "Solid")
		}
	}

	/** Shows the app's boxes, once each has been laid out and the window shown, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { it.size == BOXES }
			check(scenario)
		}
	}

	/** Clicks the box labelled [label], and waits until it shows the other label. */
	private fun fade(scenario: ActivityScenario<GpuiActivity>, label: String) {
		val other = if (label == "Faded") "Solid" else "Faded"
		onActivity(scenario) { click(it, label) }
		texts(scenario) { texts -> texts.any { it.text == other } }
	}

	private fun gray(level: Int): Int = Color.rgb(level, level, level)

	private companion object {
		const val BOXES = 10

		/** How far a color can be from what is drawn where an edge or a half covers part of a pixel. */
		const val ANTIALIASED = 2

		/**
		 * How far a blurred edge can be from a Gaussian one in the middle of a dp: the pixel read
		 * there is up to half a pixel from it, and a blur on the GPU is near a Gaussian one.
		 */
		const val BLURRED = 12

		val WHITE = Color.WHITE
		val GRAY = 0xffdddddd.toInt()
		val BLUE = 0xff3b6ea5.toInt()
		val RED = 0xffc03030.toInt()
		val GREEN = 0xff30a050.toInt()

		/** Black at half over [GRAY]. */
		val HALF = 0xff6e6e6e.toInt()
	}
}
