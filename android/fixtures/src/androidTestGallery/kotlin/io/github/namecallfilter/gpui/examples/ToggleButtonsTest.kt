package io.github.namecallfilter.gpui.examples

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class ToggleButtonsTest {
	@Test
	fun aTapOnAToggleButtonChecksItAnotherUnchecksItAndOneOnTheDisabledOneDoesNothing() {
		show { scenario ->
			tap(text(scenario, DISABLED))
			tap(text(scenario, "Bold"))
			line(scenario, "Checked: Bold")
			tap(text(scenario, "Strikethrough"))
			line(scenario, "Checked: Bold, Strikethrough")
			tap(text(scenario, "Bold"))
			line(scenario, "Checked: Strikethrough")
		}
	}

	@Test
	fun aTapInAGroupChoosesTheOneToChooseOneOfAndAnyOfTheOthers() {
		show { scenario ->
			tap(text(scenario, "Month"))
			line(scenario, "View: Month")
			tap(text(scenario, "Month"))
			tap(text(scenario, "Week"))
			line(scenario, "View: Week")
			tap(text(scenario, "Gym"))
			line(scenario, "Filters: Gym")
			tap(text(scenario, "Work"))
			line(scenario, "Filters: Work, Gym")
			tap(text(scenario, "Gym"))
			line(scenario, "Filters: Work")
		}
	}

	@Test
	fun aCheckedToggleButtonsCornersSquareAndAnUncheckedOnesRoundAgain() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, SURFACE, CORNER, CORNER, tolerance = 2) { container(it, "Italic") }
			tap(text(scenario, "Italic"))
			awaitShown(scenario, SECONDARY, CORNER, CORNER, tolerance = 2) { container(it, "Italic") }
			tap(text(scenario, "Italic"))
			awaitShown(scenario, SURFACE, CORNER, CORNER, tolerance = 2) { container(it, "Italic") }
		}
	}

	@Test
	fun aGroupsButtonsRoundLessWhereTheyMeetUnlessTheyAreChecked() {
		inBaseline(::show) { scenario ->
			val width = onActivity(scenario) { activity ->
				(container(activity, "Day").width / activity.resources.displayMetrics.density).toInt()
			}
			// Day is chosen at first, so its corners are all full and Week's are rounded less where it meets Day.
			awaitShown(scenario, SURFACE, INNER, INNER, tolerance = 2) { container(it, "Day") }
			awaitShown(scenario, SURFACE, width - INNER - 1, INNER, tolerance = 2) { container(it, "Day") }
			awaitShown(scenario, SURFACE_CONTAINER, INNER, INNER, tolerance = 2) { container(it, "Week") }
			tap(text(scenario, "Week"))
			line(scenario, "View: Week")
			awaitShown(scenario, SURFACE, INNER, INNER, tolerance = 2) { container(it, "Week") }
			awaitShown(scenario, SURFACE_CONTAINER, width - INNER - 1, INNER, tolerance = 2) { container(it, "Day") }
			awaitShown(scenario, SURFACE, INNER, INNER, tolerance = 2) { container(it, "Day") }
		}
	}

	@Test
	fun aGroupsButtonsAre2DpApartAndAsTallAsEachOtherAndTheFirstGroupsAsWide() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				for (group in listOf(VIEWS, FILTERS)) {
					val containers = group.map { onScreen(container(activity, it)) }
					for ((before, after) in containers.zipWithNext()) {
						assertTrue("$group's buttons are 2 dp apart: $before, $after", abs(after.left - before.right - 2 * density) <= 1)
						assertEquals("$group's buttons are as tall as each other", before.top to before.bottom, after.top to after.bottom)
					}
				}
				val widths = VIEWS.map { container(activity, it).width }
				assertTrue("$VIEWS are as wide as each other: $widths", widths.max() - widths.min() <= 1)
			}
		}
	}

	@Test
	fun eachToggleButtonOutlinedOrNotIs40DpTall() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				for (label in TOGGLES + VIEWS + FILTERS) {
					val height = container(activity, label).height
					assertTrue("$label's container is 40 dp tall: $height px", abs(height - 40 * density) < density / 2)
				}
			}
		}
	}

	@Test
	fun aCheckedOutlinedToggleButtonShowsNoOutlineAndKeepsItsSizeAndPlace() {
		inBaseline(::show) { scenario ->
			val middle = onActivity(scenario) { activity ->
				(container(activity, "Food").width / activity.resources.displayMetrics.density).toInt() / 2
			}
			awaitShown(scenario, OUTLINE_VARIANT, middle, 0, tolerance = 2) { container(it, "Food") }
			val unchecked = onActivity(scenario) { activity -> FILTERS.map { onScreen(container(activity, it)) } }
			tap(text(scenario, "Food"))
			line(scenario, "Filters: Food")
			awaitShown(scenario, INVERSE_SURFACE, middle, 0, tolerance = 2) { container(it, "Food") }
			val checked = onActivity(scenario) { activity -> FILTERS.map { onScreen(container(activity, it)) } }
			assertEquals("checking Food moves no button of its group", unchecked, checked)
		}
	}

	@Test
	fun aCheckedOutlinedToggleButtonsOutlineNarrowsAsItFades() {
		inBaseline(::show) { scenario ->
			withAnimators(scenario, DURATION_SCALE) {
				val edges = everyFrame({ container(it, "Food") }, ::topEdge) { click(container(it, "Food"), "Food") }
				assertTrue(
					"some frame draws the outline's first row of pixels and less than half as much of its second, as an outline " +
						"under 1 dp wide does, where one that only fades draws both alike: $edges",
					edges.any { (first, second) -> first >= INK && 2 * second <= first },
				)
			}
		}
	}

	@Test
	fun accessibilityServicesAreToldEachToggleButtonIsACheckboxAndWhetherItIsChecked() {
		show { scenario ->
			for (label in TOGGLES + VIEWS + FILTERS) {
				val info = onActivity(scenario) { activity -> container(activity, label).createAccessibilityNodeInfo() }
				val enabled = label != DISABLED
				assertEquals("android.widget.CheckBox", info.className)
				assertEquals("$label is enabled and clickable unless disabled", enabled to enabled, info.isEnabled to info.isClickable)
				assertTrue("$label is checkable", info.isCheckable)
				assertEquals("$label is told checked if it is", label == "Day", info.isChecked)
			}
			tap(text(scenario, "Underline"))
			awaitTrue(scenario, "the checked toggle button is told checked") { activity ->
				container(activity, "Underline").createAccessibilityNodeInfo().isChecked
			}
		}
	}

	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Toggle buttons")
			line(scenario, "Checked: none")
			check(scenario)
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	private fun container(activity: GpuiActivity, label: String): View = element(activity, label)

	private fun topEdge(view: View): Pair<Int, Int> {
		val scale = PIXELS_PER_DP / view.resources.displayMetrics.density
		val bitmap = Bitmap.createBitmap((view.width * scale).roundToInt(), (view.height * scale).roundToInt(), Bitmap.Config.ARGB_8888)
		view.draw(Canvas(bitmap).apply { scale(scale, scale) })
		val x = bitmap.width / 2
		val inside = bitmap.getPixel(x, 3 * PIXELS_PER_DP)
		val ink = { y: Int -> (0 until 24 step 8).maxOf { abs((bitmap.getPixel(x, y) shr it and 0xff) - (inside shr it and 0xff)) } }
		return (ink(0) to ink(1)).also { bitmap.recycle() }
	}

	private fun line(scenario: ActivityScenario<GpuiActivity>, line: String) {
		texts(scenario) { texts -> texts.any { it.text == line } }
	}

	private fun awaitTrue(scenario: ActivityScenario<GpuiActivity>, what: String, holds: (GpuiActivity) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario, holds)) {
			check(SystemClock.uptimeMillis() < deadline) { "never $what" }
			SystemClock.sleep(50)
		}
	}

	private companion object {
		val TOGGLES = listOf("Bold", "Italic", "Underline", "Strikethrough", "Disabled")

		const val DISABLED = "Disabled"

		val VIEWS = listOf("Day", "Week", "Month")

		val FILTERS = listOf("Work", "Food", "Gym")

		const val SURFACE = 0xfffef7ff.toInt()

		const val SURFACE_CONTAINER = 0xfff3edf7.toInt()

		const val OUTLINE_VARIANT = 0xffcac4d0.toInt()

		const val INVERSE_SURFACE = 0xff322f35.toInt()

		// Slow down transitions so loaded emulators capture frames while the outline narrows below 1 dp.
		const val DURATION_SCALE = 20

		// Draw at 2 px/dp so a 1 dp outline spans two pixel rows even on CI's 1x-density emulator.
		const val PIXELS_PER_DP = 2

		const val INK = 8

		const val SECONDARY = 0xff625b71.toInt()

		const val CORNER = 4

		const val INNER = 3
	}
}
