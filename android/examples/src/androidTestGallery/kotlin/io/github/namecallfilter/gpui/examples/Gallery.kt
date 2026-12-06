package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import io.github.namecallfilter.gpui.GpuiActivity

/**
 * Chooses the gallery's set named [name] in its row, and waits until the views of the set shown before are gone, as
 * choosing a set makes it anew. The app outlives the activities of earlier tests, and the set they chose with it, so a
 * test chooses its own set first. It reads the chosen set [now], as one that moves on every frame, as an indicator that
 * turns does, leaves the main thread no idle time while it moves.
 */
internal fun choose(scenario: ActivityScenario<GpuiActivity>, name: String) {
	texts(scenario) { texts -> texts.any { it.text == "Baseline colors" } }
	val shown = onActivity(scenario) { activity ->
		views(activity.findViewById(android.R.id.content)).also { click(activity, name) }
	}
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (now { shown.all(View::isAttachedToWindow) }) {
		check(SystemClock.uptimeMillis() < deadline) { "choosing $name does not make the set anew" }
		SystemClock.sleep(50)
	}
}

/**
 * The element of the chosen set that accessibility services are told is [label], where it is on the screen, which a
 * touch goes to the middle of.
 */
internal fun onScreen(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
	onActivity(scenario) { activity -> Text("", Rect().also { described(activity, label).getGlobalVisibleRect(it) }) }

/** Where [view] is on the screen. */
internal fun onScreen(view: View): Rect {
	val at = IntArray(2).also(view::getLocationOnScreen)
	return Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
}

/** [view] and the views in it, each before the views in it. */
internal fun views(view: View): List<View> =
	listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } else emptyList()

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
 * the dp [x] dp in from its left and [y] dp in from its top. It reads them [now], as [choose] does.
 */
internal fun awaitDrawn(count: Int, x: Int, y: Int = x): List<Drawn> {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val drawn = now { activity ->
			canvases(activity).takeIf { it.size == count && it.all { canvas -> canvas.isLaidOut } }?.map(::Drawn)
		}
		if (drawn != null && drawn.all { Color.alpha(it.at(x, y)) == 0xff }) return drawn
		check(SystemClock.uptimeMillis() < deadline) { "the gallery does not draw its $count canvases" }
		SystemClock.sleep(50)
	}
}
