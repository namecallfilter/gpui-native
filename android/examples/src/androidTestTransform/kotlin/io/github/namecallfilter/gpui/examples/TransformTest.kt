package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads the screen at points in dp from the top left of a box's stage, which is where the box is laid out. A view's
 * own drawing, as [Drawn] reads it, has neither its transform nor its shadows.
 */
@RunWith(AndroidJUnit4::class)
class TransformTest {
	@Test
	fun aBoxMovedByItsOwnWidthIsDrawnThatFarFromItsFrameAsItsWidthChanges() {
		show { scenario ->
			val wide = texts(scenario) { true }.any { it.text == "Narrow" }
			if (wide) widen(scenario, "Narrow")
			awaitShown(scenario, GRAY, 20, 20) { stage(it, "Moved") }
			awaitShown(scenario, BLUE, 60, 20) { stage(it, "Moved") }
			awaitShown(scenario, GRAY, 100, 20) { stage(it, "Moved") }

			widen(scenario, "Widen")
			awaitShown(scenario, GRAY, 50, 20) { stage(it, "Moved") }
			awaitShown(scenario, BLUE, 100, 20) { stage(it, "Moved") }

			if (!wide) widen(scenario, "Narrow")
		}
	}

	@Test
	fun aTouchGoesToTheBoxWhereItIsDrawnAndNotWhereItIsLaidOut() {
		show { scenario ->
			val (box, stage) = presses(scenario)
			touch(scenario, 60, 20) { stage(it, "Moved") }
			awaitPresses(scenario, box + 1, stage + 1)
			touch(scenario, 20, 20) { stage(it, "Moved") }
			awaitPresses(scenario, box + 1, stage + 2)
		}
	}

	@Test
	fun aBoxIsTurnedAndGrownAboutItsCenter() {
		show { scenario ->
			// The turned box's corners are 28 dp straight up, right, down and left of its center, at (40, 40).
			awaitShown(scenario, RED, 40, 14) { stage(it, "Turned") }
			awaitShown(scenario, RED, 64, 40) { stage(it, "Turned") }
			awaitShown(scenario, GRAY, 22, 22) { stage(it, "Turned") }
			// The grown box is 60 dp square about the same center.
			awaitShown(scenario, GREEN, 12, 40) { stage(it, "Grown") }
			awaitShown(scenario, GREEN, 68, 68) { stage(it, "Grown") }
			awaitShown(scenario, GRAY, 8, 40) { stage(it, "Grown") }
		}
	}

	@Test
	fun aShadowIsDrawnUnderItsBoxWhereTheBoxIsDrawn() {
		show { scenario ->
			awaitShown(scenario, GRAY, 20, 10) { stage(it, "Shadowed") }
			awaitShown(scenario, BLUE, 20, 45) { stage(it, "Shadowed") }
			awaitShown(scenario, Color.BLACK, 20, 65) { stage(it, "Shadowed") }
			awaitShown(scenario, GRAY, 20, 75) { stage(it, "Shadowed") }
		}
	}

	/** Shows the app's boxes, once each has been laid out and the window shown, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { it.size == TEXTS }
			check(scenario)
		}
	}

	/** The gray area that the box labelled [label] is laid out in. */
	private fun stage(activity: GpuiActivity, label: String): View = element(activity, label).parent as View

	/** Clicks [label], the button that widens the moved box or narrows it, and waits until it shows the other label. */
	private fun widen(scenario: ActivityScenario<GpuiActivity>, label: String) {
		val other = if (label == "Widen") "Narrow" else "Widen"
		onActivity(scenario) { click(it, label) }
		texts(scenario) { texts -> texts.any { it.text == other } }
	}

	/** How many times the moved box and its stage have been pressed, as the app last said. */
	private fun presses(scenario: ActivityScenario<GpuiActivity>): Pair<Int, Int> {
		val line = texts(scenario) { true }.first { it.text.startsWith("Pressed:") }.text
		val (box, stage) = checkNotNull(PRESSES.matchEntire(line)) { "the app says $line" }.destructured
		return box.toInt() to stage.toInt()
	}

	private fun awaitPresses(scenario: ActivityScenario<GpuiActivity>, box: Int, stage: Int) {
		texts(scenario) { texts -> texts.any { it.text == "Pressed: box $box, stage $stage" } }
	}

	/** Touches the screen [x] and [y] dp from the top left of the view that [view] picks, and lifts. */
	private fun touch(scenario: ActivityScenario<GpuiActivity>, x: Int, y: Int, view: (GpuiActivity) -> View) {
		val (left, top) = onActivity(scenario) { activity ->
			val shown = view(activity)
			val origin = IntArray(2).also { shown.getLocationOnScreen(it) }
			val density = shown.resources.displayMetrics.density
			origin[0] + (x + 0.5f) * density to origin[1] + (y + 0.5f) * density
		}
		val down = SystemClock.uptimeMillis()
		for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
			val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, left, top, 0)
			event.source = InputDevice.SOURCE_TOUCHSCREEN
			InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
			event.recycle()
		}
	}

	private companion object {
		const val TEXTS = 6

		val PRESSES = Regex("""Pressed: box (\d+), stage (\d+)""")

		val GRAY = 0xffdddddd.toInt()
		val BLUE = 0xff3b6ea5.toInt()
		val RED = 0xffc03030.toInt()
		val GREEN = 0xff30a050.toInt()
	}
}
