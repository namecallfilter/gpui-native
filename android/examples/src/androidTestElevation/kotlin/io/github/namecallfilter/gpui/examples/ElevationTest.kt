package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * Looks at the gray areas under the example's boxes for the shadows that the raised ones cast, and that the others do
 * not, and at the blue box drawn over a raised one before it.
 */
@RunWith(AndroidJUnit4::class)
class ElevationTest {
	@Test
	fun aRaisedBoxCastsAShadowUnderItAndOneThatIsNotRaisedDoesNot() {
		show { scenario ->
			for (label in listOf("Raised", "Corner", "Bare")) awaitShadow(scenario, label, GRAY)
			awaitShown(scenario, GRAY, MIDDLE, BELOW, tolerance = 2) { element(it, "Flat") }
		}
	}

	@Test
	fun aLaterSiblingIsDrawnOverARaisedBoxAndItsShadow() {
		show { scenario ->
			awaitShown(scenario, BLUE, 44, 24, tolerance = 2) { element(it, "Covered") }
			awaitShown(scenario, BLUE, 50, BELOW, tolerance = 2) { element(it, "Covered") }
		}
	}

	@Test
	fun aBoxRisesWhileItIsPressedAndSettlesOnceItIsLetGo() {
		show { scenario ->
			val resting = awaitShadow(scenario, "Pressed", GRAY)
			val pressed = texts(scenario) { true }.first { it.text == "Pressed" }
			val down = SystemClock.uptimeMillis()
			touch(pressed, MotionEvent.ACTION_DOWN, down)
			try {
				awaitShadow(scenario, "Pressed", resting)
			} finally {
				touch(pressed, MotionEvent.ACTION_UP, down)
			}
			awaitShown(scenario, resting, MIDDLE, BELOW, tolerance = 2) { element(it, "Pressed") }
		}
	}

	@Test
	fun aBoxThatTheAppRaisesCastsAShadowOnceItIsRaised() {
		show { scenario ->
			lower(scenario)
			awaitShown(scenario, GRAY, MIDDLE, BELOW, tolerance = 2) { element(it, "Lifted") }
			// The button is outside the gray area: a new label in the area would lay it out, which draws it again
			// whether or not the box's change does.
			toggle(scenario, "Lift", "Lower")
			awaitShadow(scenario, "Lifted", GRAY)
		}
	}

	@Test
	fun aRaisedBoxThatTheAppMovesTakesItsShadowAlong() {
		show { scenario ->
			lower(scenario)
			awaitShadow(scenario, "Moved", GRAY)
			toggle(scenario, "Lift", "Lower")
			awaitShadow(scenario, "Moved", GRAY)
			awaitShown(scenario, GRAY, MIDDLE - MOVED, BELOW, tolerance = 2) { element(it, "Moved") }
		}
	}

	@Test
	fun aCanvasThatDrawsIntoABitmapShowsNoShadowOfARaisedBox() {
		show { scenario ->
			val (drawn, x, y) = onActivity(scenario) { activity ->
				val raised = element(activity, "Raised")
				val density = raised.resources.displayMetrics.density
				Triple(Drawn(raised.parent as View), (raised.left / density).roundToInt(), (raised.top / density).roundToInt())
			}
			assertEquals(GRAY, drawn.at(x + MIDDLE, y + BELOW))
		}
	}

	/** Shows the example, once the window has drawn it, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Pressed" } }
			// Until then the screen shows the theme's background, or the window fading in over it, where a shadow reads
			// lighter or darker than it is. A dark background is far from white, and a light one from blue.
			awaitShown(scenario, Color.WHITE, MIDDLE, 2) { element(it, "Pressed") }
			awaitShown(scenario, BLUE, 8, 8, tolerance = 2) { element(it, "Over") }
			check(scenario)
		}
	}

	/** Has the button put "Lifted" and "Moved" back, if a test before left them lifted, as the app outlives the activity. */
	private fun lower(scenario: ActivityScenario<GpuiActivity>) {
		if (texts(scenario) { true }.any { it.text == "Lower" }) toggle(scenario, "Lower", "Lift")
	}

	/** Clicks the button that reads [label], and waits until it reads [then]. */
	private fun toggle(scenario: ActivityScenario<GpuiActivity>, label: String, then: String) {
		onActivity(scenario) { click(it, label) }
		texts(scenario) { texts -> texts.any { it.text == then } }
	}

	/**
	 * Waits until the screen shows a shadow just under the box labelled [label] that is darker than [than], and
	 * returns it.
	 */
	private fun awaitShadow(scenario: ActivityScenario<GpuiActivity>, label: String, than: Int): Int {
		var shadow = 0
		awaitScreen(scenario, MIDDLE, BELOW, "a shadow darker than #${Integer.toHexString(than)} under $label", { element(it, label) }) { shown ->
			shadow = shown
			(0 until 24 step 8).all { (shown shr it and 0xff) <= (than shr it and 0xff) - SHADED }
		}
		return shadow
	}

	private companion object {
		/** The area under the boxes. */
		const val GRAY = 0xffdddddd.toInt()

		const val BLUE = 0xff3b6ea5.toInt()

		/** The dp across a box to its middle. */
		const val MIDDLE = 40

		/** The dp down from a box's top to just under it. */
		const val BELOW = 41

		/** How far right the button moves "Moved", in dp. */
		const val MOVED = 80

		/** How much darker each channel of a shadow is than what it is cast on, or than a lower one, at the least. */
		const val SHADED = 6
	}
}
