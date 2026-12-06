package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Taps and reads the gallery's split buttons: a filled one with an icon, a tonal, an elevated and an outlined one,
 * and a tonal one that is disabled, over lines that count the clicks on the leading buttons, name the one clicked
 * last, and name the split buttons that are open.
 */
@RunWith(AndroidJUnit4::class)
class SplitButtonsTest {
	@Test
	fun aTapOnALeadingButtonClicksItAndOneOnTheDisabledOneDoesNot() {
		show { scenario ->
			tap(text(scenario, DISABLED))
			for ((index, label) in ENABLED.withIndex()) {
				tap(text(scenario, label))
				texts(scenario) { texts -> texts.any { it.text == "Clicks: ${index + 1}, the last on $label" } }
			}
		}
	}

	@Test
	fun aTapOnATrailingButtonOpensItAndTurnsItsArrowOverAndAnotherTapClosesIt() {
		show { scenario ->
			tapTrailing(scenario, DISABLED)
			tapTrailing(scenario, "Save")
			opened(scenario, "Open: Save")
			tapTrailing(scenario, "Edit")
			opened(scenario, "Open: Save, Edit")
			awaitTrue(scenario, "the open arrows are turned over") { activity ->
				listOf("Save", "Edit").all { icon(activity, it).rotation == 180f } && icon(activity, "Share").rotation == 0f
			}
			tapTrailing(scenario, "Save")
			opened(scenario, "Open: Edit")
			awaitTrue(scenario, "the closed arrow is turned back") { activity -> icon(activity, "Save").rotation == 0f }
		}
	}

	@Test
	fun anOpenTrailingButtonIsRoundUnderTheStateLayerWhereAClosedOneHasSmallCorners() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, PRIMARY, CORNER, CORNER, tolerance = 2) { trailing(it, "Save") }
			tapTrailing(scenario, "Save")
			awaitShown(scenario, SURFACE, CORNER, CORNER, tolerance = 2) { trailing(it, "Save") }
			awaitShown(scenario, LAYERED, CORNER, MIDDLE, tolerance = 2) { trailing(it, "Save") }
		}
	}

	@Test
	fun aClosedTrailingButtonsIconIsMovedTowardItsSmallCornersAndAnOpenOnesIsCentered() {
		show { scenario ->
			awaitOffCenter(scenario, "Save", -OPTICAL_OFFSET)
			tapTrailing(scenario, "Save")
			awaitOffCenter(scenario, "Save", 0f)
		}
	}

	@Test
	fun aSplitButtonsButtonsAre2DpApartAndAsTallAsEachOther() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				for (label in ENABLED + DISABLED) {
					val leading = onScreen(leading(activity, label))
					val trailing = onScreen(trailing(activity, label))
					assertTrue("$label's buttons are 2 dp apart: $leading, $trailing", abs(trailing.left - leading.right - 2 * density) <= 1)
					assertEquals("$label's buttons are as tall as each other", leading.top to leading.bottom, trailing.top to trailing.bottom)
				}
			}
		}
	}

	@Test
	fun accessibilityServicesAreToldEachTrailingButtonIsACheckableButtonWithItsLabel() {
		show { scenario ->
			for (label in ENABLED + DISABLED) {
				val (leading, trailing) = onActivity(scenario) { activity ->
					leading(activity, label).createAccessibilityNodeInfo() to trailing(activity, label).createAccessibilityNodeInfo()
				}
				val enabled = label != DISABLED
				for (info in listOf(leading, trailing)) {
					assertEquals("android.widget.Button", info.className)
					assertEquals("$label is enabled and clickable unless disabled", enabled to enabled, info.isEnabled to info.isClickable)
				}
				assertEquals("$label options", trailing.contentDescription?.toString())
				assertTrue("$label's trailing button is checkable and not checked", trailing.isCheckable && !trailing.isChecked)
			}
			tapTrailing(scenario, "Share")
			awaitTrue(scenario, "the open trailing button is told checked") { activity ->
				trailing(activity, "Share").createAccessibilityNodeInfo().isChecked
			}
		}
	}

	/** Shows the gallery's split buttons, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Split buttons")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** The container of the leading button labelled [label], which holds the element of that label. */
	private fun leading(activity: GpuiActivity, label: String): View = element(activity, label).parent as View

	/** The trailing button of the split button whose leading button is labelled [label]. */
	private fun trailing(activity: GpuiActivity, label: String): View = described(activity, "$label options")

	/** The icon of the trailing button of the split button whose leading button is labelled [label]. */
	private fun icon(activity: GpuiActivity, label: String): View = (trailing(activity, label) as ViewGroup).getChildAt(0)

	/**
	 * Waits until the icon of the trailing button of [label]'s split button is [dp] dp right of the middle of the button,
	 * to within a pixel, and fails if it is not in ten seconds.
	 */
	private fun awaitOffCenter(scenario: ActivityScenario<GpuiActivity>, label: String, dp: Float) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val (off, density) = onActivity(scenario) { activity ->
				// The icon's frame in its button, as an open icon is turned over and its corners on the screen with it.
				val icon = icon(activity, label)
				val off = (icon.left + icon.right) / 2f - trailing(activity, label).width / 2f
				off to activity.resources.displayMetrics.density
			}
			if (abs(off - dp * density) <= 1) return
			check(SystemClock.uptimeMillis() < deadline) { "$label's icon is $off px right of the middle, not $dp dp" }
			SystemClock.sleep(50)
		}
	}

	/** Taps the middle of the trailing button of the split button whose leading button is labelled [label]. */
	private fun tapTrailing(scenario: ActivityScenario<GpuiActivity>, label: String) {
		val bounds = onActivity(scenario) { onScreen(trailing(it, label)) }
		tap(bounds.centerX(), bounds.centerY())
	}

	/** Waits for the line that names the split buttons that are open, [line]. */
	private fun opened(scenario: ActivityScenario<GpuiActivity>, line: String) {
		texts(scenario) { texts -> texts.any { it.text == line } }
	}

	/** Where [view] is on the screen. */
	private fun onScreen(view: View): Rect {
		val at = IntArray(2).also(view::getLocationOnScreen)
		return Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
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
		/** The labels of the enabled leading buttons, in the order the gallery shows them. */
		val ENABLED = listOf("Save", "Share", "Reply", "Edit")

		/** The label of the disabled split button's leading button. */
		const val DISABLED = "Disabled"

		/** Material's baseline light `surface`, which the gallery is drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `primary`, a filled button's container. */
		const val PRIMARY = 0xff6750a4.toInt()

		/** [PRIMARY] under a tenth of `on_primary`, an open filled trailing button's container. */
		const val LAYERED = 0xff7662ad.toInt()

		/**
		 * The dp across and down from a trailing button's top left at which its container is drawn while its corners
		 * there are 4 dp, closed, and not while they are 20 dp, open.
		 */
		const val CORNER = 2

		/** The dp down from a trailing button's top to its middle, which is clear of its icon [CORNER] dp in. */
		const val MIDDLE = 20

		/** How far left of the middle a closed trailing button's icon is, in dp: 0.11 of its corners' 16 dp difference. */
		const val OPTICAL_OFFSET = 1.76f
	}
}
