package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TouchTest {
	@Test
	fun aFingerOnThePadIsShownGoingDownMovingAndLifting() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, _, pad, stillThePad) = started(scenario)
			val down = SystemClock.uptimeMillis()

			touch(pad, MotionEvent.ACTION_DOWN, down)
			showing(scenario, "Down at", pad)

			touch(stillThePad, MotionEvent.ACTION_MOVE, down)
			showing(scenario, "Move to", stillThePad)

			touch(stillThePad, MotionEvent.ACTION_UP, down)
			showing(scenario, "Up at", stillThePad)
		}
	}

	@Test
	fun aFingerThatLeavesThePadIsShownLiftingOutsideOfIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, outside, pad) = started(scenario)
			val down = SystemClock.uptimeMillis()

			touch(pad, MotionEvent.ACTION_DOWN, down)
			showing(scenario, "Down at", pad)

			touch(outside, MotionEvent.ACTION_MOVE, down)
			touch(outside, MotionEvent.ACTION_UP, down)
			showing(scenario, "Up outside at", outside)
		}
	}

	@Test
	fun aTouchThatIsCancelledIsShownLiftingOutsideOfThePad() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, _, pad) = started(scenario)
			val down = SystemClock.uptimeMillis()

			touch(pad, MotionEvent.ACTION_DOWN, down)
			showing(scenario, "Down at", pad)

			touch(pad, MotionEvent.ACTION_CANCEL, down)
			showing(scenario, "Up outside at", pad)
		}
	}

	@Test
	fun theSecondFingerOfATouchIsNotShown() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, outside, pad, stillThePad) = started(scenario)
			val down = SystemClock.uptimeMillis()

			touch(pad, MotionEvent.ACTION_DOWN, down)
			showing(scenario, "Down at", pad)

			fingers(second(MotionEvent.ACTION_POINTER_DOWN), down, 0 to pad, 1 to outside)
			fingers(second(MotionEvent.ACTION_POINTER_UP), down, 0 to pad, 1 to outside)
			touch(stillThePad, MotionEvent.ACTION_MOVE, down)
			showing(scenario, "Move to", stillThePad)

			touch(stillThePad, MotionEvent.ACTION_UP, down)
			showing(scenario, "Up at", stillThePad)
		}
	}

	@Test
	fun theFirstFingerOfATouchIsShownLiftingWhileTheSecondStaysDown() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (_, outside, pad, stillThePad) = started(scenario)
			val down = SystemClock.uptimeMillis()

			touch(pad, MotionEvent.ACTION_DOWN, down)
			showing(scenario, "Down at", pad)

			fingers(second(MotionEvent.ACTION_POINTER_DOWN), down, 0 to pad, 1 to outside)
			fingers(MotionEvent.ACTION_POINTER_UP, down, 0 to stillThePad, 1 to outside)
			showing(scenario, "Up at", stillThePad)

			fingers(MotionEvent.ACTION_UP, down, 1 to outside)
		}
	}

	/** What the finger did last, "Outside the pad", "Pad" and "Still the pad". */
	private fun started(scenario: ActivityScenario<GpuiActivity>): List<Text> = texts(scenario) { it.size == 4 }

	/**
	 * Waits until the screen says that the finger did [what] in the middle of [text], which it says
	 * in dp from the corner of the app's view.
	 */
	private fun showing(scenario: ActivityScenario<GpuiActivity>, what: String, text: Text) {
		val (origin, density) = onActivity(scenario) { activity ->
			val frame = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
			val origin = IntArray(2)
			frame.getChildAt(0).getLocationOnScreen(origin)
			origin to activity.resources.displayMetrics.density
		}
		val x = (text.bounds.exactCenterX() - origin[0]) / density
		val y = (text.bounds.exactCenterY() - origin[1]) / density
		val said = Regex("${Regex.escape(what)} (\\d+), (\\d+)")
		texts(scenario) { texts ->
			val (saidX, saidY) = said.matchEntire(texts[0].text)?.destructured ?: return@texts false
			abs(saidX.toInt() - x) <= 1 && abs(saidY.toInt() - y) <= 1
		}
	}

	/** [action] when it is the second of an event's fingers that does it. */
	private fun second(action: Int): Int = action or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

	/**
	 * Sends the event of a touch that went down at [downTime] in which a finger does [action]. Each
	 * of [fingers] is the id of a finger that is down and the text it is in the middle of.
	 */
	private fun fingers(action: Int, downTime: Long, vararg fingers: Pair<Int, Text>) {
		val properties = Array(fingers.size) { index ->
			MotionEvent.PointerProperties().also {
				it.id = fingers[index].first
				it.toolType = MotionEvent.TOOL_TYPE_FINGER
			}
		}
		val coords = Array(fingers.size) { index ->
			MotionEvent.PointerCoords().also {
				it.x = fingers[index].second.bounds.exactCenterX()
				it.y = fingers[index].second.bounds.exactCenterY()
				it.pressure = 1f
				it.size = 1f
			}
		}
		val event = MotionEvent.obtain(
			downTime,
			SystemClock.uptimeMillis(),
			action,
			fingers.size,
			properties,
			coords,
			0,
			0,
			1f,
			1f,
			0,
			0,
			InputDevice.SOURCE_TOUCHSCREEN,
			0,
		)
		InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
		event.recycle()
	}
}
