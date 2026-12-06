package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Taps and reads the gallery's wide navigation rail: collapsed at first, with a button at its top that expands and
 * collapses it, and four items, the first selected and the last disabled, one of whose labels widens the expanded rail
 * past its least width. Beside it is a line that counts the clicks and names the item clicked last.
 */
@RunWith(AndroidJUnit4::class)
class NavigationRailsTest {
	@Test
	fun aCollapsedRailHasEachIconAboveItsLabelAndAnExpandedOneHasItBesideAndIsAsWideAsItsWidestItem() {
		show {
			now { activity ->
				val dp = activity.resources.displayMetrics.density
				near("the collapsed rail's width", 96, rail(activity).width, dp)
				val add = item(activity, "Add")
				near("a collapsed item's height", 64, add.height, dp)
				val pill = pill(add)
				near("the indicator's left in its item", 20, left(pill) - left(add), dp)
				near("the indicator's width", 56, pill.width, dp)
				near("the indicator's height", 32, pill.height, dp)
				near("the icon's middle in its item", 48, left(icon(add)) + icon(add).width / 2 - left(add), dp)
				near("the space between the indicator and the label", 4, top(under(add)) - top(pill) - pill.height, dp)
			}
			now { toggle(it, "Expand") }
			await("the rail to be expanded") { now(::expanded) }
			now { activity ->
				val dp = activity.resources.displayMetrics.density
				val add = item(activity, "Add")
				near("an expanded item's height", 56, add.height, dp)
				near("the label's left in its item", 68, left(beside(add)) - left(add), dp)
				near("the indicator's left in its item", 20, left(pill(add)) - left(add), dp)
				val widest = LABELS.maxOf { item(activity, it).width }
				assertTrue("the rail is ${rail(activity).width} px wide, 20 dp past its widest item, $widest px", abs(rail(activity).width - widest - dp(activity, 20)) <= 1)
			}
		}
	}

	@Test
	fun theRailsWidthMovesBetweenItsEndsWithoutPassingEither() = withAnimators(durationScale = SLOW) {
		show {
			val collapsed = now { rail(it).width }
			val expanding = widths { toggle(it, "Expand") }
			val expanded = now { rail(it).width }
			assertTrue("the expanded rail, $expanded px, is wider than its least width", expanded > now { dp(it, 220) })
			assertTrue("the rail is between its ends through $expanding", expanding.all { it in collapsed..expanded })
			assertTrue("the rail only widens through $expanding", expanding.zipWithNext().all { (before, after) -> before <= after })
			assertTrue("the rail widens through widths between its ends: $expanding", expanding.any { it in collapsed + 1 until expanded })
			assertEquals("the rail's last frame as it moves is as wide as at rest", expanded, expanding.last())

			val collapsing = widths { toggle(it, "Collapse") }
			assertEquals("the rail is as wide as it was collapsed", collapsed, now { rail(it).width })
			assertTrue("the rail is between its ends through $collapsing", collapsing.all { it in collapsed..expanded })
			assertTrue("the rail only narrows through $collapsing", collapsing.zipWithNext().all { (before, after) -> before >= after })
			assertTrue("the rail narrows through widths between its ends: $collapsing", collapsing.any { it in collapsed + 1 until expanded })
		}
	}

	@Test
	fun aServiceReadsEachItemsLabelOnceWhetherTheRailIsCollapsedOrExpanded() = asAScreenReader {
		show {
			await("a service to read each label once in the collapsed rail") { LABELS.all { label -> read().count { it == label } == 1 } }
			now { toggle(it, "Expand") }
			await("the rail to be expanded") { now(::expanded) }
			await("a service to read each label once in the expanded rail") { LABELS.all { label -> read().count { it == label } == 1 } }
		}
	}

	@Test
	fun aTapOnAnItemSelectsItAndClicksItAndOneOnTheDisabledItemDoesNot() {
		show { scenario ->
			tap(text(scenario, DISABLED))
			tap(text(scenario, "Close"))
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 1, the last on Close" } }
			now { activity ->
				assertTrue("Close is selected", item(activity, "Close").createAccessibilityNodeInfo().isSelected)
				assertFalse("Add is not selected", item(activity, "Add").createAccessibilityNodeInfo().isSelected)
				assertFalse("the disabled item is told it is disabled", item(activity, DISABLED).createAccessibilityNodeInfo().isEnabled)
			}
		}
	}

	/** Shows the gallery's navigation rail, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Navigation rails")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	/**
	 * The rail's width, in pixels, in each frame drawn from when [start] runs until the screen has stood still for 1.5 s,
	 * read as each frame is about to be drawn: a moving rail is laid out on every frame, which leaves a slow device no
	 * idle time to wait for.
	 */
	private fun widths(start: (GpuiActivity) -> Unit): List<Int> {
		val frames = ArrayList<Pair<Long, Int>>()
		val listener = now { activity ->
			val rail = rail(activity)
			val listener = ViewTreeObserver.OnPreDrawListener {
				frames += SystemClock.uptimeMillis() to rail.width
				true
			}
			rail.viewTreeObserver.addOnPreDrawListener(listener)
			start(activity)
			listener
		}
		val deadline = SystemClock.uptimeMillis() + 30_000
		while (now { frames.isEmpty() || SystemClock.uptimeMillis() - frames.last().first < STILL }) {
			check(SystemClock.uptimeMillis() < deadline) { "the rail still moves after 30 s, through ${now { frames.map { it.second } }}" }
			SystemClock.sleep(50)
		}
		return now { activity ->
			rail(activity).viewTreeObserver.removeOnPreDrawListener(listener)
			frames.map { it.second }
		}
	}

	/** Whether the rail has got to where it is expanded, where alone the label beside an icon is 68 dp into its item. */
	private fun expanded(activity: GpuiActivity): Boolean {
		val add = item(activity, "Add")
		return abs(left(beside(add)) - left(add) - dp(activity, 68)) <= 1
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** Clicks the rail's button that is labelled [label], "Expand" or "Collapse". */
	private fun toggle(activity: GpuiActivity, label: String) {
		check(described(activity, label).performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null)) { "$label cannot be clicked" }
	}

	/** The item whose label is [label]. Its content holds its indicator's place, its icon's, and its labels', under its icon and beside it. */
	private fun item(activity: GpuiActivity, label: String): ViewGroup = element(activity, label).parent.parent.parent as ViewGroup

	private fun content(item: ViewGroup): ViewGroup = item.getChildAt(0) as ViewGroup

	/** What draws the indicator of [item], in the first child of the indicator's place. */
	private fun pill(item: ViewGroup): View = ((content(item).getChildAt(0) as ViewGroup).getChildAt(0) as ViewGroup).getChildAt(0)

	private fun icon(item: ViewGroup): View = (content(item).getChildAt(1) as ViewGroup).getChildAt(0)

	private fun under(item: ViewGroup): View = (content(item).getChildAt(2) as ViewGroup).getChildAt(0)

	private fun beside(item: ViewGroup): View = (content(item).getChildAt(3) as ViewGroup).getChildAt(0)

	/** The rail, which holds its header and the column of its items. */
	private fun rail(activity: GpuiActivity): View = item(activity, "Add").parent.parent as View

	private fun left(view: View): Int = IntArray(2).also(view::getLocationOnScreen)[0]

	private fun top(view: View): Int = IntArray(2).also(view::getLocationOnScreen)[1]

	private fun dp(activity: GpuiActivity, dp: Int): Int = (dp * activity.resources.displayMetrics.density).roundToInt()

	/** Asserts that [what], [px] pixels, is [dp] dp at [density] pixels to the dp, which the layout can round a pixel either way. */
	private fun near(what: String, dp: Int, px: Int, density: Float) {
		assertTrue("$what is $px px, not $dp dp", abs(px - dp * density) <= 1f)
	}

	/** The texts that a service reads in the active window, each as often as it is read. */
	private fun read(): List<String> {
		val texts = ArrayList<String>()
		fun collect(node: AccessibilityNodeInfo) {
			node.text?.let { texts += it.toString() }
			for (index in 0 until node.childCount) node.getChild(index)?.let(::collect)
		}
		InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow?.let(::collect)
		return texts
	}

	private companion object {
		/** The items' labels, in the rail's order. */
		val LABELS = listOf("Add", "Search all your files", "Close", "Disabled")

		const val DISABLED = "Disabled"

		/**
		 * How many times as long as its own the rail takes to move: its own half second can fall between two frames of an
		 * emulator that draws one every 100 to 300 ms.
		 */
		const val SLOW = 10

		/** How long the screen stands still once the rail has stopped, in ms, past any gap between two frames as it moves. */
		const val STILL = 1_500L
	}
}
