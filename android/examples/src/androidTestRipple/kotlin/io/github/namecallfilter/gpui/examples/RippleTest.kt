package io.github.namecallfilter.gpui.examples

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads the screen while a finger holds each box down, since a view draws its ripple only while it
 * is pressed. Each box with a ripple is 160 by 80 dp. Where a box has a corner of 40 dp, the dp at
 * 14, 14 from its top left is inside the corner, and the dp at 6, 6 is outside it, where what is
 * behind the box shows. The ripple is black at half, so it darkens what it is over. The pill in the
 * item is 56 by 32 dp with corners of 16 dp, so the dp at 6, 16 is inside it and the dp at 1, 1 is
 * outside it, where the item shows.
 */
@RunWith(AndroidJUnit4::class)
class RippleTest {
	@Test
	fun aRippleShowsInsideTheRoundedCornersOfItsBoxAndNotOutsideThem() {
		show { scenario ->
			whilePressed(scenario, "Round") { shown ->
				assertDarkened(BLUE, shown.at(14, 14))
				assertEquals(Color.WHITE, shown.at(6, 6))
			}
		}
	}

	@Test
	fun aRippleShowsInsideCornersOfMoreThanOneRadius() {
		show { scenario ->
			whilePressed(scenario, "Corner") { shown ->
				assertDarkened(BLUE, shown.at(14, 14))
				assertEquals(Color.WHITE, shown.at(6, 6))
				assertDarkened(BLUE, shown.at(157, 77))
			}
		}
	}

	@Test
	fun aRippleShowsOverTheActiveBackground() {
		show { scenario ->
			whilePressed(scenario, "Active") { shown ->
				assertDarkened(GREEN, shown.at(14, 14))
				assertEquals(Color.WHITE, shown.at(6, 6))
			}
		}
	}

	@Test
	fun aRippleShowsInABoxThatScrolls() {
		show { scenario ->
			whilePressed(scenario, "Scrolled") { shown ->
				assertDarkened(BLUE, shown.at(14, 14))
				assertEquals(GRAY, shown.at(6, 6))
			}
		}
	}

	@Test
	fun anActiveStyleColorsABoxWithNoBackgroundWhileItIsPressed() {
		show { scenario ->
			whilePressed(scenario, "Pressed") { shown ->
				assertEquals(GREEN, shown.at(4, 4))
			}
		}
	}

	@Test
	fun aGroupRippleShowsWhileATouchAwayFromItPressesTheGroup() {
		show { scenario ->
			whilePressed(scenario, "Clicked ${clicks(scenario)}", box = "Pill") { shown ->
				assertDarkened(BLUE, shown.at(6, 16))
				assertEquals(GRAY, shown.at(1, 1))
			}
		}
	}

	@Test
	fun aTapOnAMemberOfAGroupClicksTheGroupOnce() {
		show { scenario ->
			val before = clicks(scenario)
			tap(texts(scenario) { true }.single { it.text == "Pill" })
			texts(scenario) { texts -> texts.any { it.text == "Clicked ${before + 1}" } }
			SystemClock.sleep(300)
			assertEquals("the item is clicked again", before + 1, clicks(scenario))
		}
	}

	/** Shows the app's boxes, once the screen shows them, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { it.size == TEXTS }
			// The screen shows the views some frames after they have their texts. Until then a box's place shows the
			// theme's background, which a test would take for the box unpressed. One frame draws every box.
			awaitShown(scenario, BLUE, 80, 4) { element(it, "Round") }
			check(scenario)
		}
	}

	/**
	 * Holds a finger down on the middle of the text [label], gives [read] what the screen shows of the box labelled
	 * [box] once that has changed and then stopped changing, and lifts the finger. A box in one that scrolls is pressed
	 * a little after the finger goes down.
	 */
	private fun whilePressed(
		scenario: ActivityScenario<GpuiActivity>,
		label: String,
		box: String = label,
		read: (Drawn) -> Unit,
	) {
		val text = texts(scenario) { true }.single { it.text == label }
		val unpressed = shown(scenario, box)
		val down = SystemClock.uptimeMillis()
		touch(text, MotionEvent.ACTION_DOWN, down)
		try {
			var last = unpressed
			while (true) {
				SystemClock.sleep(50)
				val now = shown(scenario, box)
				if (!now.sameAs(unpressed) && now.sameAs(last)) break
				last = now
				check(SystemClock.uptimeMillis() < down + 10_000) { "$box did not settle pressed" }
			}
			read(Drawn(last, onActivity(scenario) { it.resources.displayMetrics.density }))
		} finally {
			touch(text, MotionEvent.ACTION_UP, down)
		}
	}

	/** How many times the item says it was clicked, which the app keeps from one test to the next. */
	private fun clicks(scenario: ActivityScenario<GpuiActivity>): Int =
		texts(scenario) { true }.single { it.text.startsWith("Clicked ") }.text.removePrefix("Clicked ").toInt()

	/** Asserts that [color] is [base] darkened. */
	private fun assertDarkened(base: Int, color: Int) {
		val darker = (0 until 24 step 8).all { (color shr it and 0xff) <= (base shr it and 0xff) }
		assertTrue("#${Integer.toHexString(color)} is not #${Integer.toHexString(base)} darkened", color != base && darker)
	}

	/** What the screen shows of the box labelled [label]. */
	private fun shown(scenario: ActivityScenario<GpuiActivity>, label: String): Bitmap {
		val (origin, size) = onActivity(scenario) { activity ->
			val box = element(activity, label)
			IntArray(2).also { box.getLocationOnScreen(it) } to (box.width to box.height)
		}
		val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
		val box = Bitmap.createBitmap(screen, origin[0], origin[1], size.first, size.second)
		screen.recycle()
		return box
	}

	private companion object {
		const val TEXTS = 7

		val BLUE = 0xff3b6ea5.toInt()
		val GREEN = 0xff30a050.toInt()
		val GRAY = 0xffdddddd.toInt()
	}
}
