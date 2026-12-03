package io.github.namecallfilter.gpui.examples

import android.app.Instrumentation
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity

/** A text node's content and where it is on the screen. */
internal data class Text(val text: String, val bounds: Rect)

/** The texts on screen, top to bottom, once [ready] accepts them and each has been laid out. */
internal fun texts(scenario: ActivityScenario<GpuiActivity>, ready: (List<Text>) -> Boolean): List<Text> {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val texts = onActivity(scenario) { activity ->
			val texts = ArrayList<Text>()
			collect(activity.findViewById(android.R.id.content), texts)
			texts
		}
		if (ready(texts) && texts.none { it.bounds.isEmpty }) return texts
		check(SystemClock.uptimeMillis() < deadline) { "the app showed $texts" }
		SystemClock.sleep(16)
	}
}

private fun collect(view: View, texts: MutableList<Text>) {
	if (view is ViewGroup) {
		for (index in 0 until view.childCount) collect(view.getChildAt(index), texts)
		return
	}
	val text = view.createAccessibilityNodeInfo().text ?: return
	val bounds = Rect()
	view.getGlobalVisibleRect(bounds)
	texts.add(Text(text.toString(), bounds))
}

internal fun <T> onActivity(scenario: ActivityScenario<GpuiActivity>, read: (GpuiActivity) -> T): T {
	var result: T? = null
	scenario.onActivity { result = read(it) }
	@Suppress("UNCHECKED_CAST")
	return result as T
}

/** Touches the screen at the middle of [text] and lifts, as a finger does. */
internal fun tap(text: Text) {
	val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
	val x = text.bounds.exactCenterX()
	val y = text.bounds.exactCenterY()
	val down = SystemClock.uptimeMillis()
	for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
		val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
		instrumentation.sendPointerSync(event)
		event.recycle()
	}
}
