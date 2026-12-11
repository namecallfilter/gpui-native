package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity

/**
 * Chooses the gallery's set named [name] in its row, and waits until the views of the set shown before are gone, as
 * choosing a set makes it anew. The app outlives the activities of earlier tests, and the set they chose with it, so a
 * test chooses its own set first. It reads the activity [now], as a set that moves on every frame, as an indicator that
 * turns does, leaves the main thread no idle time while it moves, and the set shown before the chosen one can be one.
 */
internal fun choose(name: String) {
	await("the gallery's row of sets") { now { activity -> elementOrNull(activity, "Baseline colors") != null } }
	val shown = now { activity -> views(activity.findViewById(android.R.id.content)).also { click(activity, name) } }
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

/**
 * Whether [view] and the views it is in are drawn at their full size and opacity, as they are once an entrance that
 * scales or fades them in has ended.
 */
internal fun entered(view: View): Boolean =
	generateSequence(view) { it.parent as? View }.all { it.scaleX == 1f && it.scaleY == 1f && it.alpha == 1f }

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
internal fun awaitDrawn(count: Int, x: Int, y: Int = x): List<Drawn> =
	awaitDrawn(count) { Color.alpha(it.at(x, y)) == 0xff }

/** What each canvas of the chosen set draws, once there are [count] of them, each laid out and [drawn]. */
internal fun awaitDrawn(count: Int, drawn: (Drawn) -> Boolean): List<Drawn> {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val shown = now { activity ->
			canvases(activity).takeIf { it.size == count && it.all { canvas -> canvas.isLaidOut } }?.map(::Drawn)
		}
		if (shown != null && shown.all(drawn)) return shown
		check(SystemClock.uptimeMillis() < deadline) { "the gallery does not draw its $count canvases" }
		SystemClock.sleep(50)
	}
}

/**
 * Waits until the tests' own service reads [expected] of the items of selectable groups whose texts are [labels], in
 * order: what [read] makes of each item's node. In [asAScreenReader], the service reads the nodes that a screen reader
 * does. It hears of a change a little after it is made.
 */
internal fun awaitItems(labels: List<String>, expected: List<String>, read: (AccessibilityNodeInfo) -> String) {
	val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val items = automation.rootInActiveWindow?.let(::items).orEmpty()
		val got = labels.map { label -> items[label]?.let(read) ?: "not read" }
		if (got == expected) return
		check(SystemClock.uptimeMillis() < deadline) { "a service reads ${labels.zip(got)}, not ${labels.zip(expected)}" }
		SystemClock.sleep(50)
	}
}

/**
 * What a service reads of [item]'s place in its group, which a screen reader says as "2 of 3": the group is the nearest
 * node above it that is a collection, as TalkBack finds it, since a node that tells nothing can be between them.
 */
internal fun place(item: AccessibilityNodeInfo): String {
	val place = item.collectionItemInfo
	val group = generateSequence(item.parent) { it.parent }.firstNotNullOfOrNull { it.collectionInfo }
	return place(place?.rowIndex, place?.columnIndex, place?.isSelected, group?.rowCount, group?.columnCount)
}

/** An item's place at [row] and [column], selected or not, in a group of [rows] by [columns]. */
internal fun place(row: Int?, column: Int?, selected: Boolean?, rows: Int?, columns: Int?): String =
	"row $row, column $column, selected $selected, of $rows by $columns"

/**
 * The nodes at or under [root] that are told their place in a group, by the first text or content description at or
 * under each.
 */
private fun items(root: AccessibilityNodeInfo): Map<String, AccessibilityNodeInfo> =
	nodes(root)
		.filter { it.collectionItemInfo != null }
		.mapNotNull { item -> nodes(item).firstNotNullOfOrNull { it.text ?: it.contentDescription }?.let { "$it" to item } }
		.distinctBy { it.first }
		.toMap()

private fun nodes(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
	listOf(node) + (0 until node.childCount).flatMap { index -> node.getChild(index)?.let(::nodes).orEmpty() }
