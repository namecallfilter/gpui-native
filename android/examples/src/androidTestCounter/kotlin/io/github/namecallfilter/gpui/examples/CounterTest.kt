package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CounterTest {
	@Test
	fun tappingAButtonChangesTheCount() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, addOne, reset) = startingFromZero(scenario)
			tap(addOne)
			showing(scenario, 1)
			tap(addOne)
			showing(scenario, 2)
			tap(reset)
			showing(scenario, 0)
		}
	}

	@Test
	fun tapsMadeFasterThanTheScreenIsUpdatedAreAllCounted() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, addOne) = startingFromZero(scenario)
			repeat(25) { tap(addOne) }
			showing(scenario, 25)
		}
	}

	@Test
	fun aTapWhoseFingerComesDownBeforeTheLastTapIsDoneIsCounted() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, addOne) = startingFromZero(scenario)
			val first = SystemClock.uptimeMillis()
			val second = first + 1
			// The main thread takes in the second touch before it runs what the first one's lift
			// posted, as it does while a frame holds that back, and the second lift after.
			scenario.onActivity { activity ->
				activity.dispatchTouchEvent(motion(addOne, MotionEvent.ACTION_DOWN, first))
				activity.dispatchTouchEvent(motion(addOne, MotionEvent.ACTION_UP, first))
				activity.dispatchTouchEvent(motion(addOne, MotionEvent.ACTION_DOWN, second))
			}
			showing(scenario, 1)
			scenario.onActivity { it.dispatchTouchEvent(motion(addOne, MotionEvent.ACTION_UP, second)) }
			showing(scenario, 2)
		}
	}

	@Test
	fun aNewActivityShowsTheCountAndItsButtonsWork() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			tap(startingFromZero(scenario)[1])
			showing(scenario, 1)
			scenario.recreate()
			tap(showing(scenario, 1)[1])
			showing(scenario, 2)
		}
	}

	@Test
	fun aButtonShowsItsActiveBackgroundWhileAFingerIsOnIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, addOne) = startingFromZero(scenario)
			val color = { onActivity(scenario) { color(it, "Add one") } }
			assertEquals(0xFF5865F2.toInt(), color())

			val down = SystemClock.uptimeMillis()
			touch(addOne, MotionEvent.ACTION_DOWN, down)
			assertEquals(0xFF4752C4.toInt(), color())

			touch(addOne, MotionEvent.ACTION_UP, down)
			showing(scenario, 1)
			assertEquals(0xFF5865F2.toInt(), color())
		}
	}

	@Test
	fun aClickIsShownAsMadeByATouchAKeyboardOrAnAccessibilityService() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, addOne) = startingFromZero(scenario)

			scenario.onActivity { click(it, "Add one") }
			showing(scenario, 1, "accessibility")

			// The first key gives the focus to the first button, and the second clicks it.
			val keyboard = InstrumentationRegistry.getInstrumentation()
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_ENTER)
			showing(scenario, 2, "keyboard")

			tap(addOne)
			showing(scenario, 3, "touch")
		}
	}

	/** Resets the count, which the app keeps from one test's activity to the next. */
	private fun startingFromZero(scenario: ActivityScenario<GpuiActivity>): List<Text> {
		tap(texts(scenario) { it.size == 4 }[2])
		return showing(scenario, 0)
	}

	/**
	 * The count, "Add one", "Reset" and what made the last click, once the count on screen is
	 * [count] and the last click was made by [source].
	 */
	private fun showing(scenario: ActivityScenario<GpuiActivity>, count: Int, source: String = "touch"): List<Text> =
		texts(scenario) {
			it.map(Text::text) == listOf("Count: $count", "Add one", "Reset", "Last click: $source")
		}
}
