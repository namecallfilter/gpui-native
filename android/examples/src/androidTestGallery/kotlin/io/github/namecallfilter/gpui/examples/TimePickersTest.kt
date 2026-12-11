package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.cos
import kotlin.math.sin

/**
 * Touches, types in and reads the gallery's time pickers: one on the 12-hour clock at 2:30 PM, with "Type the time",
 * which swaps it for a time input of the same time, and one on the 24-hour clock at 9:05, each under a line that says
 * the time it picked, as "12-hour: 14:30".
 */
@RunWith(AndroidJUnit4::class)
class TimePickersTest {
	@Test
	fun aTapOnTheDialPicksTheNearestHourAndThenTheDialShowsTheMinutes() {
		show { scenario ->
			val dial = dial(scenario)
			tap(dial.at(125f, 0.8f))
			line(scenario, "12-hour: 16:30")
			awaitMinutes(scenario)
			tap(dial.at(268f, 1f))
			line(scenario, "12-hour: 16:45")
		}
	}

	@Test
	fun aDragAroundTheDialPicksTheHourUnderTheFingerAndThenTheDialShowsTheMinutes() {
		show { scenario ->
			val dial = dial(scenario)
			val down = SystemClock.uptimeMillis()
			touch(dial.at(90f, 1f), MotionEvent.ACTION_DOWN, down)
			for (angle in 100..180 step 10) {
				// Android resamples the moves of a finger that come less than 20 ms apart.
				SystemClock.sleep(25)
				touch(dial.at(angle.toFloat(), 1f), MotionEvent.ACTION_MOVE, down)
			}
			line(scenario, "12-hour: 18:30")
			touch(dial.at(180f, 1f), MotionEvent.ACTION_UP, down)
			awaitMinutes(scenario)
			line(scenario, "12-hour: 18:30")
		}
	}

	@Test
	fun servicesReadTheBoxesAsRadioButtonsAmAndPmAsCheckboxesAndEachNumberCheckedWhilePicked() {
		show { scenario ->
			val hour = info(scenario) { described(it, "Select hour, 2 o'clock") }
			assertEquals(RadioButton::class.java.name, hour.className)
			assertTrue("the box of the hour is picked", hour.isChecked)
			assertFalse(info(scenario) { described(it, "Select minutes, 30 minutes") }.isChecked)
			assertTrue("2 is the hour", info(scenario) { described(it, "2 o'clock") }.isChecked)
			assertFalse(info(scenario) { described(it, "3 o'clock") }.isChecked)
			val am = info(scenario) { element(it, "AM") }
			assertEquals(CheckBox::class.java.name, am.className)
			assertFalse(am.isChecked)
			assertTrue("2:30 PM is after noon", info(scenario) { element(it, "PM") }.isChecked)
			info(scenario) { described(it, "Select hour, 9 hours") }
			info(scenario) { described(it, "21 hours") }

			onActivity(scenario) { click(it, "AM") }
			line(scenario, "12-hour: 02:30")
			onActivity(scenario) { click(described(it, "Select minutes, 30 minutes"), "the box of the minute") }
			awaitMinutes(scenario)
			onActivity(scenario) { click(described(it, "45 minutes"), "45 minutes") }
			line(scenario, "12-hour: 02:45")
		}
	}

	@Test
	fun typingAnHourMovesOnToTheMinuteAndAnHourThatTheClockDoesNotHaveIsAnError() {
		show { scenario ->
			onActivity(scenario) { click(it, "Type the time") }
			awaitInput(scenario, "for hour")
			// Whichever digit of "02" the cursor is by, the digit typed takes the field's place.
			onActivity(scenario) { commit(input(it), "7") }
			line(scenario, "12-hour: 19:30")
			awaitInput(scenario, "for minutes")
			onActivity(scenario) { commit(input(it), "5") }
			line(scenario, "12-hour: 19:05")

			onActivity(scenario) { click(described(it, "Select hour, 7 o'clock"), "the box of the hour") }
			awaitInput(scenario, "for hour")
			onActivity(scenario) { input(it).run { selectAll(); commit(this, "1") } }
			line(scenario, "12-hour: 13:05")
			onActivity(scenario) { commit(input(it), "3") }
			line(scenario, "12-hour: 13:05, typed time not valid")
			texts(scenario) { texts -> texts.any { it.text == "Hour must be 1–12" } }
			val field = info(scenario) { input(it) }
			assertTrue("the field of the hour is in error", field.isContentInvalid)
			assertEquals("Invalid input", field.error?.toString())
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
	@Test
	fun theTimeAndTheDialReadFromLeftToRightInAnAppShownFromRightToLeft() = inArabic {
		show { scenario ->
			val shown = texts(scenario) { texts -> listOf("02", "30", "3", "9").all { text -> texts.any { it.text == text } } }
			fun x(text: String) = shown.first { it.text == text }.bounds.centerX()
			assertTrue("the hour is left of the minute", x("02") < x("30"))
			assertTrue("3 is right of 9", x("3") > x("9"))
			tap(dial(scenario).at(90f, 1f))
			line(scenario, "12-hour: 15:30")
		}
	}

	/** Shows the gallery's time pickers, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Time pickers")
			line(scenario, "12-hour: 14:30")
			check(scenario)
		}
	}

	/** Waits for the line that says [expected]. */
	private fun line(scenario: ActivityScenario<GpuiActivity>, expected: String) {
		texts(scenario) { texts -> texts.any { it.text == expected } }
	}

	/** Waits until the dial of the 12-hour clock shows the minutes. */
	private fun awaitMinutes(scenario: ActivityScenario<GpuiActivity>) {
		await("the dial to show the minutes") { onActivity(scenario) { describedOrNull(it, "30 minutes") != null } }
	}

	/** The time input's field, which is the one of the hour or the minute that it picks. */
	private fun input(activity: GpuiActivity): EditText =
		views(activity.findViewById(android.R.id.content)).filterIsInstance<EditText>().single()

	/** Waits until the time input's field is the one that services read as [label], and has focus. */
	private fun awaitInput(scenario: ActivityScenario<GpuiActivity>, label: String) {
		await("the field $label to take focus") {
			onActivity(scenario) { activity ->
				val input = views(activity.findViewById(android.R.id.content)).filterIsInstance<EditText>().singleOrNull()
				input != null && input.isFocused && input.createAccessibilityNodeInfo().tooltipText?.toString() == label
			}
		}
	}

	private fun info(scenario: ActivityScenario<GpuiActivity>, view: (GpuiActivity) -> View): AccessibilityNodeInfo =
		onActivity(scenario) { view(it).createAccessibilityNodeInfo() }

	/** The dial of the 12-hour clock, by where it shows 12 and 6, which are the first of the screen's. */
	private fun dial(scenario: ActivityScenario<GpuiActivity>): Dial {
		val texts = texts(scenario) { texts -> texts.any { it.text == "12" } && texts.any { it.text == "6" } }
		return Dial(texts.first { it.text == "12" }.bounds, texts.first { it.text == "6" }.bounds)
	}

	/** A dial whose 12 is at [twelve] on the screen and whose 6 is at [six]. */
	private class Dial(twelve: Rect, six: Rect) {
		private val x = twelve.exactCenterX()
		private val y = (twelve.exactCenterY() + six.exactCenterY()) / 2
		private val radius = (six.exactCenterY() - twelve.exactCenterY()) / 2

		/** The point [fraction] of the way from the middle of the dial to its numbers, [angle] degrees clockwise from its top. */
		fun at(angle: Float, fraction: Float): Text {
			val radians = Math.toRadians(angle.toDouble())
			val x = (x + radius * fraction * sin(radians)).toInt()
			val y = (y - radius * fraction * cos(radians)).toInt()
			return Text("", Rect(x, y, x, y))
		}
	}
}
