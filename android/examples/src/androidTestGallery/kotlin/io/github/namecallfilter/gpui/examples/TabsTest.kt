package io.github.namecallfilter.gpui.examples

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.max

/**
 * Taps and reads the gallery's tabs: a primary row, a primary row with an icon above each tab's text, a secondary row,
 * a primary row with an icon before each tab's text whose last tab is disabled, and another secondary row, each with
 * its first tab selected. Under them are a button that gives the last row a fourth tab, "Year", and takes it away, a
 * primary and a secondary scrollable row of eight tabs each, and a line that counts the clicks and names the tab
 * clicked last.
 */
@RunWith(AndroidJUnit4::class)
class TabsTest {
	@Test
	fun aTapOnATabSelectsItAndClicksItAndOneOnADisabledTabDoesNot() {
		show { scenario ->
			tap(text(scenario, "Disabled"))
			for ((index, label) in listOf("Trips", "More", "Reviews", "Expand", "Month").withIndex()) {
				tap(text(scenario, label))
				clicked(scenario, index + 1, label)
				assertTrue("$label is selected", onActivity(scenario) { tab(it, label).createAccessibilityNodeInfo().isSelected })
			}
			val disabled = onActivity(scenario) { tab(it, "Disabled").createAccessibilityNodeInfo() }
			assertFalse("the disabled tab is not selected", disabled.isSelected)
			assertFalse("the disabled tab is told it is disabled", disabled.isEnabled)
		}
	}

	@Test
	fun aServiceReadsEachTabsPlaceInItsRowWhichFollowsATabAddedAndTakenAway() = asAScreenReader {
		show { scenario ->
			awaitPlaces(listOf("Day", "Week", "Month"))
			tap(text(scenario, "Add Year"))
			awaitPlaces(listOf("Day", "Week", "Month", "Year"))
			tap(text(scenario, "Remove Year"))
			awaitPlaces(listOf("Day", "Week", "Month"))
		}
	}

	@Test
	fun eachIndicatorIsUnderItsRowsSelectedTabAsWideAsItsContentOrTheTab() {
		show { scenario ->
			val least = MIN_INDICATOR * density(scenario)
			for (label in PRIMARY_FIRSTS) {
				awaitIndicator(scenario, label) { tab, content -> under(tab, max(content.width().toFloat(), least)) }
			}
			for (label in SECONDARY_FIRSTS) {
				awaitIndicator(scenario, label) { tab, _ -> tab.left.toFloat() to tab.right.toFloat() }
			}
		}
	}

	@Test
	fun aPrimaryIndicatorSlidesToTheTabThatBecomesSelectedAndTakesItsContentsWidth() = show { scenario ->
		withAnimators(scenario, durationScale = SLOW) {
			val least = MIN_INDICATOR * density(scenario)
			val expected = { tab: Rect, content: Rect -> under(tab, max(content.width().toFloat(), least)) }
			val from = awaitIndicator(scenario, "Flights", expected)
			tap(text(scenario, "Explore"))
			val to = now { activity -> expected(onScreen(tab(activity, "Explore")), content(activity, "Explore")) }
			val centers = ArrayList<Float>()
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (true) {
				val sides = now { activity -> sides(onScreen(bar(activity, "Flights"))) }
				centers += (sides.first + sides.second) / 2
				if (near(sides, to)) break
				check(SystemClock.uptimeMillis() < deadline) { "the indicator went through $centers and is not at $to" }
				SystemClock.sleep(16)
			}
			val start = (from.first + from.second) / 2
			val end = (to.first + to.second) / 2
			val between = centers.filter { abs(it - start) > TOLERANCE && abs(it - end) > TOLERANCE }
			assertTrue("the indicator slides from $start to $end through $centers", between.isNotEmpty())
		}
	}

	@Test
	fun aScrollableRowGlidesToHaveTheTabThatBecomesSelectedInItsMiddle() = show { scenario ->
		withAnimators(scenario, durationScale = SLOW) {
			val lefts = everyFrame({ tab(it, "Books") }, ::screenLeft) { click(tab(it, "Books"), "Books") }

			val (tab, row) = onActivity(scenario) { onScreen(tab(it, "Books")) to onScreen(scroller(it, "Books")) }
			assertEquals("Books is in the middle of its row", row.exactCenterX(), tab.exactCenterX(), TOLERANCE)
			assertTrue("Books glides there, through $lefts", glided(lefts))
			val least = MIN_INDICATOR * density(scenario)
			awaitIndicator(scenario, "Books") { at, content -> under(at, max(content.width().toFloat(), least)) }
		}
	}

	@Test
	fun aScrollableRowGlidesNoFurtherThanItsEnd() = show { scenario ->
		withAnimators(scenario, durationScale = SLOW) {
			val lefts = everyFrame({ tab(it, "August") }, ::screenLeft) { click(tab(it, "August"), "August") }

			val (tab, row) = onActivity(scenario) { onScreen(tab(it, "August")) to onScreen(scroller(it, "August")) }
			val edge = EDGE_PADDING * density(scenario)
			assertEquals("the last tab ends 52 dp before the row does", row.right - edge, tab.right.toFloat(), TOLERANCE)
			assertTrue("August glides there, through $lefts", glided(lefts))
			awaitIndicator(scenario, "August") { at, _ -> sides(at) }
		}
	}

	@Test
	fun aTabWithAnIconHasItsTextsBaselineAndItsIconWhereUpstreamsBaselinesPutThem() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val metrics = activity.resources.displayMetrics
				val iconDistance = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, ICON_DISTANCE_FROM_BASELINE, metrics)
				for (label in ICON_TABS) {
					val tab = onScreen(tab(activity, label))
					val icon = onScreen(neighbor(activity, label, -1))
					val text = textView(activity, label)
					val baseline = onScreen(text).top + inkBottom(text)
					val tolerance = BASELINE_TOLERANCE * metrics.density
					val above = (tab.bottom - baseline).toFloat()
					assertEquals("$label's baseline is 17 dp above its bottom", TEXT_BASELINE * metrics.density, above, tolerance)
					assertEquals("$label's icon is 20 sp above its baseline", iconDistance, (baseline - icon.bottom).toFloat(), tolerance)
				}
			}
		}
	}

	/** Shows the gallery's tabs, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Tabs")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** The tab whose text is [label]. */
	private fun tab(activity: GpuiActivity, label: String): View = element(activity, label)

	/** Where the content of the tab whose text is [label], its icon if it has one and the text, is on the screen. */
	private fun content(activity: GpuiActivity, label: String): Rect {
		val tab = tab(activity, label) as ViewGroup
		return (0 until tab.childCount).map { onScreen(tab.getChildAt(it)) }.reduce { all, next -> all.apply { union(next) } }
	}

	/** How far from the left of the screen [view] is, in pixels. */
	private fun screenLeft(view: View): Int = IntArray(2).also(view::getLocationOnScreen)[0]

	/** Whether [lefts] pass through three places or more between their first and their last, as a glide does and a jump does not. */
	private fun glided(lefts: List<Int>): Boolean {
		val (from, to) = lefts.first() to lefts.last()
		return lefts.count { it > minOf(from, to) && it < maxOf(from, to) } >= 3
	}

	/** The view that scrolls the row of the tab whose text is [label]. */
	private fun scroller(activity: GpuiActivity, label: String): View =
		generateSequence(tab(activity, label).parent) { it.parent }.filterIsInstance<HorizontalScrollView>().first()

	/** The indicator of the row of the tab whose text is [label], the last thing in the row, in the row's last child. */
	private fun bar(activity: GpuiActivity, label: String): View {
		val row = tab(activity, label).parent as ViewGroup
		val indicator = row.getChildAt(row.childCount - 1)
		return if (indicator is ViewGroup && indicator.childCount > 0) indicator.getChildAt(0) else indicator
	}

	private fun density(scenario: ActivityScenario<GpuiActivity>): Float = onActivity(scenario) { it.resources.displayMetrics.density }

	/** The left and right, in pixels, of a bar [width] pixels wide under the middle of [tab]. */
	private fun under(tab: Rect, width: Float): Pair<Float, Float> = (tab.exactCenterX() - width / 2) to (tab.exactCenterX() + width / 2)

	private fun sides(rect: Rect): Pair<Float, Float> = rect.left.toFloat() to rect.right.toFloat()

	private fun near(sides: Pair<Float, Float>, expected: Pair<Float, Float>): Boolean =
		abs(sides.first - expected.first) <= TOLERANCE && abs(sides.second - expected.second) <= TOLERANCE

	/**
	 * Waits until the indicator of the row of the tab whose text is [label] is 3 dp tall at the bottom of the tab, with
	 * the sides that [expected] gives for where the tab and its content are on the screen, and returns those sides.
	 */
	private fun awaitIndicator(
		scenario: ActivityScenario<GpuiActivity>,
		label: String,
		expected: (Rect, Rect) -> Pair<Float, Float>,
	): Pair<Float, Float> {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val (bar, tab, want) = onActivity(scenario) { activity ->
				val tab = onScreen(tab(activity, label))
				Triple(onScreen(bar(activity, label)), tab, expected(tab, content(activity, label)))
			}
			val height = INDICATOR_HEIGHT * density(scenario)
			if (near(sides(bar), want) && abs(bar.height() - height) <= 1 && abs(bar.bottom - tab.bottom) <= 1) return want
			check(SystemClock.uptimeMillis() < deadline) { "$label's indicator is at $bar, not at $want and 3 dp tall at the bottom of $tab" }
			SystemClock.sleep(50)
		}
	}

	/**
	 * Waits until a service reads the tabs whose texts are [labels], whose first is selected, as one row of those tabs in
	 * that order.
	 */
	private fun awaitPlaces(labels: List<String>) =
		awaitItems(labels, labels.indices.map { place(0, it, it == 0, 1, labels.size) }, ::place)

	/** Waits for the line that says the tabs were clicked [clicks] times, the last on [label]. */
	private fun clicked(scenario: ActivityScenario<GpuiActivity>, clicks: Int, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Clicks: $clicks, the last on $label" } }
	}

	/** How far below the top of [text] its letters reach, in pixels: their baseline, where none goes below it. */
	private fun inkBottom(text: View): Int {
		val bitmap = Bitmap.createBitmap(text.width, text.height, Bitmap.Config.ARGB_8888)
		text.draw(Canvas(bitmap))
		val inked = (0 until bitmap.height).last { y -> (0 until bitmap.width).any { x -> Color.alpha(bitmap.getPixel(x, y)) >= 0x80 } }
		return inked + 1
	}

	private companion object {
		/** The first tab of each primary row, which is selected. */
		val PRIMARY_FIRSTS = listOf("Flights", "New", "Add", "Home")

		/** The first tab of each secondary row, which is selected. */
		val SECONDARY_FIRSTS = listOf("Overview", "Day", "January")

		/** The space between each end of a scrollable row and its tabs, in dp. */
		const val EDGE_PADDING = 52

		/** The texts of the tabs with an icon above their text, none of whose letters goes below its baseline. */
		val ICON_TABS = listOf("New", "More", "Close")

		/** The least width of a primary indicator, in dp. */
		const val MIN_INDICATOR = 24

		/** The height of an indicator, in dp. */
		const val INDICATOR_HEIGHT = 3

		/** How far upstream puts the baseline of the text of a tab with an icon above the tab's bottom, in dp. */
		const val TEXT_BASELINE = 17f

		/** How far upstream puts the bottom of a tab's icon above its text's baseline, in sp. */
		const val ICON_DISTANCE_FROM_BASELINE = 20f

		/** How far, in dp, a baseline is from where upstream's would be. */
		const val BASELINE_TOLERANCE = 1f

		/** How far, in pixels, an indicator's side is from where it is awaited. */
		const val TOLERANCE = 2f

		/**
		 * How many times as long as its own the slide takes: its own third of a second can fall between two frames of an
		 * emulator that draws one every 100 to 300 ms.
		 */
		const val SLOW = 10
	}
}
