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
 * Has [show] show a set of the gallery to [check] in the light baseline colors, and then has the app take the system's
 * colors again: the app outlives the activity, and keeps the theme it is given for the next test.
 */
internal fun inBaseline(
	show: ((ActivityScenario<GpuiActivity>) -> Unit) -> Unit,
	check: (ActivityScenario<GpuiActivity>) -> Unit,
) {
	shell("cmd uimode night no")
	show { scenario ->
		try {
			scenario.onActivity { click(it, "Baseline colors") }
			check(scenario)
		} finally {
			scenario.onActivity { click(it, "System colors") }
		}
	}
}

/**
 * What each canvas of the chosen set draws, once there are [count] of them, each laid out and drawn over the middle of
 * the dp [middle] dp in from its left and from its top.
 */
internal fun awaitDrawn(scenario: ActivityScenario<GpuiActivity>, count: Int, middle: Int): List<Drawn> {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val drawn = onActivity(scenario) { activity ->
			canvases(activity).takeIf { it.size == count && it.all { canvas -> canvas.isLaidOut } }?.map(::Drawn)
		}
		if (drawn != null && drawn.all { Color.alpha(it.at(middle, middle)) == 0xff }) return drawn
		check(SystemClock.uptimeMillis() < deadline) { "the gallery does not draw its $count canvases" }
		SystemClock.sleep(50)
	}
}
