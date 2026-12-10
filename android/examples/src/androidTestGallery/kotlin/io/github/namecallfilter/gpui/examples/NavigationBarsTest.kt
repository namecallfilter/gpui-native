package io.github.namecallfilter.gpui.examples

import android.graphics.drawable.RippleDrawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Taps and reads the gallery's short navigation bars: one with each item's icon above its label, and one with each
 * item's icon before its label, whose last item is disabled, each with its first item selected. Under them is a line
 * that counts the clicks and names the item clicked last.
 */
@RunWith(AndroidJUnit4::class)
class NavigationBarsTest {
	@Test
	fun aTapOnAnItemSelectsItAndClicksItAndOneOnADisabledItemDoesNot() {
		show { scenario ->
			tap(text(scenario, DISABLED))
			for ((index, label) in listOf("Search", "Close", "Add", "Find", "New").withIndex()) {
				tap(text(scenario, label))
				clicked(scenario, index + 1, label)
				assertTrue("$label is selected", onActivity(scenario) { item(it, label).createAccessibilityNodeInfo().isSelected })
			}
			val disabled = onActivity(scenario) { item(it, DISABLED).createAccessibilityNodeInfo() }
			assertFalse("the disabled item is not selected", disabled.isSelected)
			assertFalse("the disabled item is told it is disabled", disabled.isEnabled)
		}
	}

	@Test
	fun theSelectedItemsIndicatorGrowsFromItsMiddleAndTheOneBeforeShrinksAway() = show { scenario ->
		withAnimators(scenario, durationScale = SLOW) {
			val full = (INDICATOR_WIDTH * now { it.resources.displayMetrics.density }).roundToInt()
			await("Add's indicator to be $full px wide and Search's none") { now { indicators(it) } == (full to 0) }
			tap(text(scenario, "Search"))
			val seen = ArrayList<Pair<Int, Int>>()
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (true) {
				// The indicators move on every frame, which leaves a slow device no idle time to wait for.
				val (widths, centered) = now { indicators(it) to listOf("Add", "Search").all { label -> centered(indicator(it, label)) } }
				seen += widths
				assertTrue("each indicator is in the middle of its item as they go through $seen", centered)
				if (widths == (0 to full)) break
				check(SystemClock.uptimeMillis() < deadline) { "the indicators went through $seen" }
				SystemClock.sleep(16)
			}
			assertTrue("Search's indicator grows through $seen", seen.any { (_, search) -> search in 1 until full })
			assertTrue("Add's indicator shrinks through $seen", seen.any { (add, _) -> add in 1 until full })
		}
	}

	@Test
	fun aFingerOnAnItemPressesItsIndicatorAndClicksItAsItLiftsUnlessItIsDisabled() {
		show { scenario ->
			val disabled = text(scenario, DISABLED)
			val held = SystemClock.uptimeMillis()
			touch(disabled, MotionEvent.ACTION_DOWN, held)
			SystemClock.sleep(5L * ViewConfiguration.getTapTimeout())
			assertFalse("the disabled item's indicator shows no press", now { pressShown(it, DISABLED) })
			touch(disabled, MotionEvent.ACTION_UP, held)
			val label = text(scenario, "Close")
			val down = SystemClock.uptimeMillis()
			touch(label, MotionEvent.ACTION_DOWN, down)
			// A press in a view that scrolls shows once the finger has stayed down for a tap's time.
			await("Close's indicator to show the press") { now { pressShown(it, "Close") } }
			assertFalse("Add's indicator shows no press", now { pressShown(it, "Add") })
			touch(label, MotionEvent.ACTION_UP, down)
			clicked(scenario, 1, "Close")
		}
	}

	@Test
	fun aServiceReadsEachItemsPlaceInItsBar() = asAScreenReader {
		show {
			for (bar in listOf(TOP, START)) {
				awaitItems(bar, bar.indices.map { place(0, it, it == 0, 1, bar.size) }, ::place)
			}
		}
	}

	@Test
	fun eachBarIsPaddedAtItsBottomByTheSafeArea() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val content = activity.findViewById<View>(android.R.id.content)
				val safe = insets(content, WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
				assertTrue("the system bars cover the bottom of the window", safe.bottom > 0)
				for (label in listOf("Add", "New")) {
					val row = item(activity, label).parent as View
					val bar = row.parent as View
					// The bar is laid out in dp, which can round a pixel away from the safe area's.
					val below = bar.height - row.height
					assertTrue("$label's bar reaches $below px below its items, not ${safe.bottom}", abs(below - safe.bottom) <= 1)
				}
			}
		}
	}

	/** Shows the gallery's navigation bars, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Navigation bars")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** The item whose label is [label]. */
	private fun item(activity: GpuiActivity, label: String): View = element(activity, label)

	/** What draws the indicator of the item whose label is [label], the first view in the item. */
	private fun indicator(activity: GpuiActivity, label: String): View = (item(activity, label) as ViewGroup).getChildAt(0)

	/**
	 * Whether the item whose label is [label] shows a press. Android passes a press down to each view in the item that is
	 * not clickable, whether or not it shows it, so one must also have the ripple that the host sets as its foreground.
	 */
	private fun pressShown(activity: GpuiActivity, label: String): Boolean =
		views(item(activity, label)).any { it.isPressed && it.foreground is RippleDrawable }

	/** The widths of the indicators of the top bar's Add and Search, in pixels. */
	private fun indicators(activity: GpuiActivity): Pair<Int, Int> =
		indicator(activity, "Add").width to indicator(activity, "Search").width

	/** Whether [indicator] is in the middle of its item, to a pixel. */
	private fun centered(indicator: View): Boolean {
		val item = indicator.parent as View
		return abs(indicator.left + indicator.right - item.width) <= 2
	}

	/** Waits for the line that says the items were clicked [clicks] times, the last on [label]. */
	private fun clicked(scenario: ActivityScenario<GpuiActivity>, clicks: Int, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Clicks: $clicks, the last on $label" } }
	}

	private companion object {
		/** The labels of the items with their icon above their label. */
		val TOP = listOf("Add", "Search", "Close")

		/** The labels of the items with their icon before their label, the last of which is disabled. */
		val START = listOf("New", "Find", "Disabled")

		const val DISABLED = "Disabled"

		/** The width of the indicator of an item with its icon above its label, in dp. */
		const val INDICATOR_WIDTH = 56

		/**
		 * How many times as long as their own the indicators take to grow and shrink: their own half second can fall
		 * between two frames of an emulator that draws one every 100 to 300 ms.
		 */
		const val SLOW = 10
	}
}
