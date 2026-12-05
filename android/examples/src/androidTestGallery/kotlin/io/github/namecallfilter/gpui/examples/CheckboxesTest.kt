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
 * Taps and reads the gallery's checkboxes: one that starts unchecked and one that starts checked, which the app checks
 * and unchecks, a disabled one unchecked and checked, a toggleable list item whose checkbox is only drawn, and a line
 * that counts the changes and says what was changed last, and to what.
 */
@RunWith(AndroidJUnit4::class)
class CheckboxesTest {
	@Test
	fun aTapOnACheckboxChecksOrUnchecksItUnlessItIsDisabled() {
		show { scenario ->
			tap(onScreen(scenario, "Disabled checkbox"))
			tap(onScreen(scenario, "Checkbox"))
			changed(scenario, 1, "checked", "Checkbox")
			tap(onScreen(scenario, "Checked checkbox"))
			changed(scenario, 2, "unchecked", "Checked checkbox")
			tap(onScreen(scenario, "Checkbox"))
			changed(scenario, 3, "unchecked", "Checkbox")
		}
	}

	@Test
	fun aTouchInTheBox48DpSquareAroundACheckboxTogglesIt() {
		show { scenario ->
			val container = onScreen(scenario, "Checkbox").bounds
			val outside = onActivity(scenario) { (2 * it.resources.displayMetrics.density).toInt() }
			tap(at(container.left - outside, container.centerY()))
			changed(scenario, 1, "checked", "Checkbox")
			tap(at(container.centerX(), container.top - outside))
			changed(scenario, 2, "unchecked", "Checkbox")
		}
	}

	@Test
	fun accessibilityServicesAreToldEachCheckboxIsACheckboxWithItsLabelAndStateInItsBox() {
		show { scenario ->
			val density = onActivity(scenario) { it.resources.displayMetrics.density }
			for ((label, checked) in CHECKED) {
				val info = onActivity(scenario) { described(it, label).createAccessibilityNodeInfo() }
				assertEquals("android.widget.CheckBox", info.className)
				assertEquals(label, info.contentDescription?.toString())
				assertTrue("$label is checkable", info.isCheckable)
				assertEquals("$label is told checked if it is", checked, info.isChecked)
				val enabled = !label.startsWith("Disabled")
				assertEquals("$label is enabled and clickable unless disabled", enabled to enabled, info.isEnabled to info.isClickable)
				val bounds = Rect().also { info.getBoundsInScreen(it) }
				assertTrue("$label's bounds are 48 dp square: $bounds", listOf(bounds.width(), bounds.height()).all { abs(it - 48 * density) <= 1 })
			}
			tap(onScreen(scenario, "Checkbox"))
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (!onActivity(scenario) { described(it, "Checkbox").createAccessibilityNodeInfo().isChecked }) {
				check(SystemClock.uptimeMillis() < deadline) { "the checkbox is not told checked once it is tapped" }
				SystemClock.sleep(50)
			}
		}
	}

	@Test
	fun aCheckedCheckboxIsFilledInThePrimaryColorUnderItsCheckAndAnUncheckedOneIsOnlyOutlined() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, PRIMARY, FILL, FILL) { box(it, "Checked checkbox") }
			awaitShown(scenario, ON_PRIMARY, CHECK_X, CHECK_Y) { box(it, "Checked checkbox") }
			awaitShown(scenario, ON_SURFACE_VARIANT, OUTLINE, MIDDLE) { box(it, "Checkbox") }
			awaitShown(scenario, SURFACE, FILL, FILL) { box(it, "Checkbox") }
			awaitShown(scenario, SURFACE, CHECK_X, CHECK_Y) { box(it, "Checkbox") }
			awaitShown(scenario, DISABLED, FILL, FILL, tolerance = 2) { box(it, "Disabled checked checkbox") }
			awaitShown(scenario, ON_PRIMARY, CHECK_X, CHECK_Y) { box(it, "Disabled checked checkbox") }
			tap(onScreen(scenario, "Checkbox"))
			awaitShown(scenario, PRIMARY, FILL, FILL) { box(it, "Checkbox") }
			awaitShown(scenario, ON_PRIMARY, CHECK_X, CHECK_Y) { box(it, "Checkbox") }
			tap(onScreen(scenario, "Checked checkbox"))
			awaitShown(scenario, SURFACE, CHECK_X, CHECK_Y) { box(it, "Checked checkbox") }
			awaitShown(scenario, ON_SURFACE_VARIANT, OUTLINE, MIDDLE) { box(it, "Checked checkbox") }
		}
	}

	@Test
	fun aTapOnTheListItemChecksTheCheckboxThatItShows() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, ON_SURFACE_VARIANT, OUTLINE, MIDDLE) { item(it) }
			tap(texts(scenario) { texts -> texts.any { it.text == ITEM } }.first { it.text == ITEM })
			changed(scenario, 1, "checked", ITEM)
			awaitShown(scenario, PRIMARY, FILL, FILL) { item(it) }
			awaitShown(scenario, ON_PRIMARY, CHECK_X, CHECK_Y) { item(it) }
		}
	}

	/** Shows the gallery's checkboxes, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Checkboxes")
			texts(scenario) { texts -> texts.any { it.text == "Changes: 0" } }
			check(scenario)
		}
	}

	/** The container of the checkbox labelled [label], where it is on the screen, which a touch goes to the middle of. */
	private fun onScreen(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		onActivity(scenario) { activity -> Text("", Rect().also { described(activity, label).getGlobalVisibleRect(it) }) }

	/** The point [x], [y] on the screen, where a touch goes. */
	private fun at(x: Int, y: Int): Text = Text("", Rect(x, y, x, y))

	/** The box of the checkbox labelled [label], which its container holds. */
	private fun box(activity: GpuiActivity, label: String): View = (described(activity, label) as ViewGroup).getChildAt(0)

	/** The box of the checkbox that the list item shows, the set's last canvas. */
	private fun item(activity: GpuiActivity): View = canvases(activity).last()

	/** Waits for the line that says the checkboxes were changed [changes] times, the last to [state] on [label]. */
	private fun changed(scenario: ActivityScenario<GpuiActivity>, changes: Int, state: String, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Changes: $changes, the last to $state on $label" } }
	}

	private companion object {
		/** Whether each checkbox starts checked, by its label. */
		val CHECKED = linkedMapOf(
			"Checkbox" to false,
			"Checked checkbox" to true,
			"Disabled checkbox" to false,
			"Disabled checked checkbox" to true,
		)

		/** The toggleable list item's headline. */
		const val ITEM = "Item with a checkbox"

		/** Material's baseline light `surface`, which the gallery is drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `primary`, a checked checkbox's box. */
		const val PRIMARY = 0xff6750a4.toInt()

		/** Material's baseline light `onPrimary`, a checked checkbox's check. */
		const val ON_PRIMARY = 0xffffffff.toInt()

		/** Material's baseline light `onSurfaceVariant`, an unchecked checkbox's outline. */
		const val ON_SURFACE_VARIANT = 0xff49454f.toInt()

		/** Material's baseline light `onSurface` at 38% over `surface`, a disabled checked checkbox's box. */
		const val DISABLED = 0xffa8a3aa.toInt()

		/** The dp across and down from a box's top left to a point inside its outline and away from its check. */
		const val FILL = 3

		/** The dp across from a box's left to a point in its outline. */
		const val OUTLINE = 0

		/** The dp down from a box's top to its middle. */
		const val MIDDLE = 10

		/** The dp across and down from a box's top left to a point on the long stroke of its check. */
		const val CHECK_X = 11
		const val CHECK_Y = 10
	}
}
