package io.github.namecallfilter.gpui.examples

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Taps and reads the gallery's toggle buttons: a filled one with an icon, a tonal, an elevated and an outlined one, and
 * a tonal one that is disabled, then a connected group of filled toggle buttons to choose one of and a connected group
 * of outlined ones to choose any of, over lines that name the toggle buttons that are checked, the one chosen in the
 * first group and those chosen in the second.
 */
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
		atTwoPixelsToTheDp {
			inBaseline(::show) { scenario ->
				withAnimators(scenario, DURATION_SCALE) {
					val edges = everyFrame({ container(it, "Food") }, ::topEdge) {
						val clicked = container(it, "Food").performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null)
						check(clicked) { "Food cannot be clicked" }
					}
					assertTrue(
						"some frame draws the outline's first row of pixels and less than half as much of its second, as an outline " +
							"under 1 dp wide does, where one that only fades draws both alike: $edges",
						edges.any { (first, second) -> first >= INK && 2 * second <= first },
					)
				}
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

	/** Shows the gallery's toggle buttons, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Toggle buttons")
			line(scenario, "Checked: none")
			check(scenario)
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** The container of the toggle button labelled [label], which holds the element of that label. */
	private fun container(activity: GpuiActivity, label: String): View = element(activity, label).parent as View

	/**
	 * How far [view] draws the first and the second row of pixels at the middle of its top edge from what it draws 3 dp
	 * below them, in the channel that is furthest.
	 */
	private fun topEdge(view: View): Pair<Int, Int> {
		val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
		val x = view.width / 2
		val inside = bitmap.getPixel(x, (3 * view.resources.displayMetrics.density).toInt())
		val ink = { y: Int -> (0 until 24 step 8).maxOf { abs((bitmap.getPixel(x, y) shr it and 0xff) - (inside shr it and 0xff)) } }
		return (ink(0) to ink(1)).also { bitmap.recycle() }
	}

	/**
	 * Runs [test] on a screen of at least 2 pixels to the dp, where an outline 1 dp wide is two rows of pixels: one of
	 * fewer, as CI's emulator at 1 is, has its size and density doubled until [test] ends, which keeps its size in dp.
	 */
	private fun atTwoPixelsToTheDp(test: () -> Unit) {
		val size = shell("wm size")
		val density = shell("wm density")
		val dpi = shown(density, "density").toInt()
		if (dpi >= 2 * DisplayMetrics.DENSITY_DEFAULT) return test()
		val (width, height) = shown(size, "size").split("x").map(String::toInt)
		shell("wm size ${2 * width}x${2 * height}")
		shell("wm density ${2 * dpi}")
		try {
			test()
		} finally {
			shell(overridden(size, "size")?.let { "wm size $it" } ?: "wm size reset")
			shell(overridden(density, "density")?.let { "wm density $it" } ?: "wm density reset")
		}
	}

	/** The screen's [what], `size` or `density`, as `wm` [printed] it: the override, if there is one, or the screen's own. */
	private fun shown(printed: String, what: String): String =
		overridden(printed, what) ?: printed.lineSequence().first { it.startsWith("Physical $what: ") }.substringAfter(": ").trim()

	/** The override of the screen's [what], `size` or `density`, that `wm` [printed], if there is one. */
	private fun overridden(printed: String, what: String): String? =
		printed.lineSequence().firstOrNull { it.startsWith("Override $what: ") }?.substringAfter(": ")?.trim()

	/** Waits for the gallery to show [line]. */
	private fun line(scenario: ActivityScenario<GpuiActivity>, line: String) {
		texts(scenario) { texts -> texts.any { it.text == line } }
	}

	/** Waits until [holds] holds of the activity, and fails, saying it waited for [what], if it does not in ten seconds. */
	private fun awaitTrue(scenario: ActivityScenario<GpuiActivity>, what: String, holds: (GpuiActivity) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario, holds)) {
			check(SystemClock.uptimeMillis() < deadline) { "never $what" }
			SystemClock.sleep(50)
		}
	}

	private companion object {
		/** The labels of the toggle buttons on their own, in the order the gallery shows them. */
		val TOGGLES = listOf("Bold", "Italic", "Underline", "Strikethrough", "Disabled")

		/** The label of the disabled toggle button. */
		const val DISABLED = "Disabled"

		/** The toggle buttons of the group to choose one of. */
		val VIEWS = listOf("Day", "Week", "Month")

		/** The toggle buttons of the group to choose any of. */
		val FILTERS = listOf("Work", "Food", "Gym")

		/** Material's baseline light `surface`, which the gallery is drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `surface_container`, an unchecked filled toggle button's container. */
		const val SURFACE_CONTAINER = 0xfff3edf7.toInt()

		/** Material's baseline light `outline_variant`, an unchecked outlined toggle button's outline. */
		const val OUTLINE_VARIANT = 0xffcac4d0.toInt()

		/** Material's baseline light `inverse_surface`, a checked outlined toggle button's container. */
		const val INVERSE_SURFACE = 0xff322f35.toInt()

		/**
		 * How many times as long as their own the transitions take while [aCheckedOutlinedToggleButtonsOutlineNarrowsAsItFades]
		 * reads each frame, so that some frames are drawn while the outline is under 1 dp wide and not yet faded out, past
		 * the gaps between a loaded emulator's frames: about 20 on an idle emulator, at 2 pixels to the dp and at 2.625.
		 */
		const val DURATION_SCALE = 20

		/** How far, in a channel, a row of the outline's pixels is drawn from what is drawn inside it for the row to be ink. */
		const val INK = 8

		/** Material's baseline light `secondary`, a checked tonal toggle button's container. */
		const val SECONDARY = 0xff625b71.toInt()

		/**
		 * The dp across and down from a toggle button's top left at which its container is drawn while its corners there
		 * are 12 dp, checked, and not while they are 20 dp, unchecked.
		 */
		const val CORNER = 4

		/**
		 * The dp across and down from a corner of a button in a group at which its container is drawn while the corner is
		 * 8 dp, where it meets another, and not while it is 20 dp.
		 */
		const val INNER = 3
	}
}
