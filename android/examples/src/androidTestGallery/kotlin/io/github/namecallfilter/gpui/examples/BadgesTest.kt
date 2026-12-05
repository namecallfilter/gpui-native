package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Looks at the gallery's badges in Material's baseline colors: a dot, and badges with "8" and "999+", over icons 24 dp
 * square, each first in a row with the text that names it, "Inbox", "Mail" and "Chats", and one with "3" over the icon
 * button "Alerts", whose clicks a line counts. Each badged box holds its anchor and then the place of its badge, which
 * is as big as the badge.
 */
@RunWith(AndroidJUnit4::class)
class BadgesTest {
	@Test
	fun eachBadgedBoxIsAsBigAsItsAnchorAndPlacesItsBadgeOverItsTopRightCorner() {
		inBaseline(::show) { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				// The left and top of each badge in its box, from the box's right edge and top, and its size, in dp,
				// where a width of 0 is any wider than 16 dp.
				for ((name, expected) in listOf(
					"Inbox" to listOf(6, 0, 6, 6),
					"Mail" to listOf(12, -2, 16, 16),
					"Chats" to listOf(12, -2, 0, 16),
				)) {
					val box = box(activity, name)
					val badge = box.getChildAt(1)
					check(listOf(box.width, box.height).all { abs(it - 24 * density) <= 1 }) {
						"$name's box is ${box.width} by ${box.height} px, not as big as its icon"
					}
					val (fromRight, top, width, height) = expected
					val placed = listOf(box.width - badge.left to fromRight, badge.top to top, badge.height to height) +
						if (width == 0) emptyList() else listOf(badge.width to width)
					check(placed.all { (pixels, dp) -> abs(pixels - dp * density) <= 1 } && (width != 0 || badge.width > 16 * density)) {
						"$name's badge is at ${badge.left}, ${badge.top} px in a box ${box.width} px wide, ${badge.width} by ${badge.height} px"
					}
				}
			}
			// The middle of the dot, and the pill of the badge with "8" past its box's right edge and above its top, clear of
			// its text.
			awaitShown(scenario, ERROR, 3, 3) { badge(it, "Inbox") }
			awaitShown(scenario, ERROR, 13, 8) { badge(it, "Mail") }
			awaitShown(scenario, ERROR, 8, 1) { badge(it, "Mail") }
		}
	}

	@Test
	fun aTouchOnTheBadgeOverTheIconButtonGoesThroughToTheButton() {
		show { scenario ->
			// 4 dp into the badge and 8 dp down it, which is 6 dp down the button's box and 8 dp in from its right.
			val touched = onActivity(scenario) { activity ->
				val badge = element(activity, "3")
				val density = activity.resources.displayMetrics.density
				val origin = IntArray(2).also { badge.getLocationOnScreen(it) }
				val x = origin[0] + (4.5f * density).toInt()
				val y = origin[1] + (8.5f * density).toInt()
				Text("", Rect(x, y, x, y))
			}
			tap(touched)
			texts(scenario) { texts -> texts.any { it.text == "Alerts clicks: 1" } }
		}
	}

	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Badges")
			texts(scenario) { texts -> texts.any { it.text == "Alerts clicks: 0" } }
			check(scenario)
		}
	}

	/** The badged box first in the row of the text [name]. */
	private fun box(activity: GpuiActivity, name: String): ViewGroup = (element(activity, name).parent as ViewGroup).getChildAt(0) as ViewGroup

	/** The place of the badge in the box of the row of the text [name]. */
	private fun badge(activity: GpuiActivity, name: String): View = box(activity, name).getChildAt(1)

	private companion object {
		/** Material's baseline light error color. */
		const val ERROR = 0xffb3261e.toInt()
	}
}
