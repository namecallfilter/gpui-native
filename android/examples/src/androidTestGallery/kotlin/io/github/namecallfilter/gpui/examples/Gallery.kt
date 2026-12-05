package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import io.github.namecallfilter.gpui.GpuiActivity

/**
 * Chooses the gallery's set named [name] in its row, which makes the set anew. The app outlives the
 * activities of earlier tests, and the set they chose with it, so a test chooses its own set first.
 */
internal fun choose(scenario: ActivityScenario<GpuiActivity>, name: String) {
	texts(scenario) { texts -> texts.any { it.text == "Baseline colors" } }
	scenario.onActivity { click(it, name) }
}

/**
 * What each canvas of the chosen set draws, once there are [count] of them, each laid out and drawn over the middle of
 * the dp [x] dp in from its left and [y] dp in from its top.
 */
internal fun awaitDrawn(scenario: ActivityScenario<GpuiActivity>, count: Int, x: Int, y: Int = x): List<Drawn> {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val drawn = onActivity(scenario) { activity ->
			canvases(activity).takeIf { it.size == count && it.all { canvas -> canvas.isLaidOut } }?.map(::Drawn)
		}
		if (drawn != null && drawn.all { Color.alpha(it.at(x, y)) == 0xff }) return drawn
		check(SystemClock.uptimeMillis() < deadline) { "the gallery does not draw its $count canvases" }
		SystemClock.sleep(50)
	}
}
