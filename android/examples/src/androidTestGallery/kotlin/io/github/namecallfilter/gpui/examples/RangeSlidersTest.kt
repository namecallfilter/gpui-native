package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.widget.SeekBar
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.sign

/**
 * Touches and reads the gallery's range sliders: "Price", from 0 to 100, which starts from 20 to 80, "Rating", from 0 to 10
 * with four stops, which starts from 4 to 6, both of which the app moves, a disabled one from 0.3 to 0.7, and a line
 * that counts the changes and says what was changed last, and to what.
 */
@RunWith(AndroidJUnit4::class)
class RangeSlidersTest {
	@Test
	fun eachThumbIsToldASeekBarLabelledRangeStartOrRangeEndWhoseRangeEndsAtTheOtherOnTheThumb() {
		show { scenario ->
			val told = onActivity(scenario) { activity ->
				thumbs(activity).map { thumb ->
					val info = thumb.createAccessibilityNodeInfo()
					assertEquals(SeekBar::class.java.name, info.className)
					val range = checkNotNull(info.rangeInfo) { "${info.contentDescription} tells no range" }
					val settable = info.isEnabled && AccessibilityAction.ACTION_SET_PROGRESS in info.actionList
					Told("${info.contentDescription}", range.min, range.max, range.current, stateDescription(info), settable)
				}
			}
			val expected = listOf(
				Told(START, 0f, 80f, 20f, "20.0", true),
				Told(END, 20f, 100f, 80f, "80.0", true),
				Told(START, 0f, 6f, 4f, "4.0", true),
				Told(END, 4f, 10f, 6f, "6.0", true),
				Told(START, 0f, 0.7f, 0.3f, "0.3", false),
				Told(END, 0.3f, 1f, 0.7f, "0.7", false),
			)
			assertEquals(expected, told)
			val track = track(scenario, PRICE)
			val middles = onActivity(scenario) { activity -> thumbs(activity).take(2).map { onScreen(it).exactCenterX() } }
			assertEquals("the start thumb's middle", x(track, 0.2f), middles[0], 0.75f * DP)
			assertEquals("the end thumb's middle", x(track, 0.8f), middles[1], 0.75f * DP)
		}
	}

	@Test
	fun aFingerMovesTheThumbNearerToWhereItComesDownNoFurtherThanTheOther() {
		show { scenario ->
			val track = track(scenario, PRICE)
			drag(x(track, 0.2f), x(track, 0.95f), track.centerY().toInt())
			changed(scenario, null, PRICE) { start, end -> start == 80f && end == 80f }
			// With the thumbs together, a finger to the right of them moves the end thumb.
			drag(x(track, 0.8f) + 6 * DP, x(track, 0.95f), track.centerY().toInt())
			changed(scenario, null, PRICE) { start, end -> start == 80f && abs(end - 95f) <= 1f }
		}
	}

	@Test
	fun aTapMovesTheNearerThumbToTheStopNearestToIt() {
		show { scenario ->
			val track = track(scenario, RATING)
			tap(at(track, 0.85f))
			changed(scenario, 1, RATING) { start, end -> start == 4f && end == 8f }
			tap(at(track, 0.15f))
			changed(scenario, 2, RATING) { start, end -> start == 2f && end == 8f }
		}
	}

	@Test
	fun aDisabledRangeSliderTakesNoTouches() {
		show { scenario ->
			tap(at(track(scenario, DISABLED), 0.1f))
			tap(at(track(scenario, PRICE), 0.1f))
			changed(scenario, 1, PRICE) { start, end -> abs(start - 10f) <= 1f && end == 80f }
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
	@Test
	fun aRangeSliderRunsFromItsRightInAnAppShownFromRightToLeft() = inArabic {
		show { scenario ->
			val track = track(scenario, PRICE)
			val middles = onActivity(scenario) { activity -> thumbs(activity).take(2).map { onScreen(it).exactCenterX() } }
			assertEquals("the start thumb's middle", x(track, 0.8f), middles[0], 0.75f * DP)
			assertEquals("the end thumb's middle", x(track, 0.2f), middles[1], 0.75f * DP)
			tap(at(track, 0.9f))
			changed(scenario, 1, PRICE) { start, end -> abs(start - 10f) <= 1f && end == 80f }
		}
	}

	/** Shows the gallery's range sliders, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Range sliders")
			texts(scenario) { texts -> texts.any { it.text == "Changes: 0" } }
			check(scenario)
		}
	}

	/** The views that accessibility services are told are the thumbs, each slider's start thumb and then its end thumb. */
	private fun thumbs(activity: GpuiActivity): List<View> =
		views(activity.findViewById(android.R.id.content)).filter {
			it.createAccessibilityNodeInfo().className == SeekBar::class.java.name
		}

	/**
	 * Where the track of the range slider under the text [label] is on the screen: 2 dp in from each end of the first of
	 * its canvases, which is as wide as the slider and draws the track.
	 */
	private fun track(scenario: ActivityScenario<GpuiActivity>, label: String): RectF = onActivity(scenario) { activity ->
		val labelTop = onScreen(textView(activity, label)).top
		val canvas = canvases(activity).first { onScreen(it).top > labelTop }
		RectF(onScreen(canvas)).apply { inset(2 * DP, 0f) }
	}

	/** Where on the screen [fraction] of the way along [track] is. */
	private fun x(track: RectF, fraction: Float): Float = track.left + track.width() * fraction

	/** The point on the screen [fraction] of the way along [track], down its middle. */
	private fun at(track: RectF, fraction: Float): Text {
		val x = x(track, fraction).toInt()
		val y = track.centerY().toInt()
		return Text("", Rect(x, y, x, y))
	}

	/**
	 * Drags a finger along the screen at [y] from [from] past touch slop and on to [to], where it lifts. Android
	 * resamples the moves of a finger that come less than 20 ms apart to the time of the frame they are drawn in, which
	 * can put the finger past where it is, so each move comes 25 ms after the event before.
	 */
	private fun drag(from: Float, to: Float, y: Int) {
		val down = SystemClock.uptimeMillis()
		val at = { x: Float -> Text("", Rect(x.toInt(), y, x.toInt(), y)) }
		touch(at(from), MotionEvent.ACTION_DOWN, down)
		for (x in listOf(from + sign(to - from) * SLOP, to)) {
			SystemClock.sleep(25)
			touch(at(x), MotionEvent.ACTION_MOVE, down)
		}
		touch(at(to), MotionEvent.ACTION_UP, down)
	}

	/**
	 * Waits for the line that says the last change, the [changes]th if it is not null, was of [label] to a range whose
	 * start and end [range] takes.
	 */
	private fun changed(scenario: ActivityScenario<GpuiActivity>, changes: Int?, label: String, range: (Float, Float) -> Boolean) {
		texts(scenario) { texts ->
			texts.any { text ->
				val (count, last) = text.text.removePrefix("Changes: ").split(", the last to ", limit = 2).takeIf { it.size == 2 } ?: return@any false
				if (changes != null && count != changes.toString() || !last.endsWith(" on $label")) return@any false
				val (start, end) = last.removeSuffix(" on $label").split(" to ").map(String::toFloat)
				range(start, end)
			}
		}
	}

	/** What accessibility services are told of a thumb: its label, its range, its value and its value as text, and whether they can set it. */
	private data class Told(val label: String, val min: Float, val max: Float, val value: Float, val state: String?, val settable: Boolean)

	private companion object {
		const val PRICE = "Price"
		const val RATING = "Rating"
		const val DISABLED = "Disabled range slider"
		const val START = "Range start"
		const val END = "Range end"

		/** How many pixels a dp is on the screen the tests run on. */
		val DP = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

		/** Further than Android's touch slop, in pixels. */
		val SLOP = ViewConfiguration.get(InstrumentationRegistry.getInstrumentation().targetContext).scaledTouchSlop * 1.5f
	}
}
