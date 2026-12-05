package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import io.github.namecallfilter.gpui.GpuiView

/** The view of the list, which is the last in the app's root. */
internal fun list(activity: GpuiActivity): ViewGroup {
	val root = host(activity.findViewById(android.R.id.content)).getChildAt(0) as ViewGroup
	return root.getChildAt(root.childCount - 1) as ViewGroup
}

/** The app's view, which is [view] or the first in it at some depth. */
private fun host(view: View): GpuiView = view as? GpuiView ?: host((view as ViewGroup).getChildAt(0))

/** The views that the list has for the rows in sight, each of which holds the views of a row or nothing. */
internal fun slots(activity: GpuiActivity): List<ViewGroup> {
	val list = list(activity)
	return (0 until list.childCount).map { list.getChildAt(it) as ViewGroup }
}

/**
 * Whether the app has given the activity its root, whose view is under the layer of overlays that the app's view always
 * has: a new activity has no list until then.
 */
internal fun given(activity: GpuiActivity): Boolean = host(activity.findViewById(android.R.id.content)).childCount > 1

/** Whether each row that the list has in sight is shown, and none is a blank. */
internal fun rowsShown(activity: GpuiActivity): Boolean = given(activity) && slots(activity).all { it.childCount > 0 }

/** Whether the list stays where it is for a tenth of a second. */
internal fun atRest(scenario: ActivityScenario<GpuiActivity>): Boolean {
	val top = { onActivity(scenario) { activity -> slots(activity).firstOrNull()?.let { it.getChildAt(0) to it.top } } }
	val before = top()
	SystemClock.sleep(100)
	return before == top()
}

/**
 * Swipes a finger from the middle of [from] to the middle of [to] and lifts it. The events say
 * that it took a twentieth of a second, however long the app takes over each of them: a finger
 * that has stayed where it is for a while flings nothing when it lifts.
 */
internal fun fling(from: Text, to: Text) {
	val moves = 5
	val down = SystemClock.uptimeMillis()
	for (step in 0..moves + 1) {
		val action = when (step) {
			0 -> MotionEvent.ACTION_DOWN
			moves + 1 -> MotionEvent.ACTION_UP
			else -> MotionEvent.ACTION_MOVE
		}
		val moved = minOf(step, moves).toFloat() / moves
		val x = from.bounds.exactCenterX() + (to.bounds.exactCenterX() - from.bounds.exactCenterX()) * moved
		val y = from.bounds.exactCenterY() + (to.bounds.exactCenterY() - from.bounds.exactCenterY()) * moved
		val event = MotionEvent.obtain(down, down + 10L * step, action, x, y, 0)
		event.source = InputDevice.SOURCE_TOUCHSCREEN
		InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
		event.recycle()
	}
}
