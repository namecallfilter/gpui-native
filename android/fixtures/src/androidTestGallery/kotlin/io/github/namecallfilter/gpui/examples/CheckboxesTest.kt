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
			tap(container.left - outside, container.centerY())
			changed(scenario, 1, "checked", "Checkbox")
			tap(container.centerX(), container.top - outside)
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

	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Checkboxes")
			texts(scenario) { texts -> texts.any { it.text == "Changes: 0" } }
			check(scenario)
		}
	}

	private fun box(activity: GpuiActivity, label: String): View = (described(activity, label) as ViewGroup).getChildAt(0)

	private fun item(activity: GpuiActivity): View = canvases(activity).last()

	private fun changed(scenario: ActivityScenario<GpuiActivity>, changes: Int, state: String, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Changes: $changes, the last to $state on $label" } }
	}

	private companion object {
		val CHECKED = linkedMapOf(
			"Checkbox" to false,
			"Checked checkbox" to true,
			"Disabled checkbox" to false,
			"Disabled checked checkbox" to true,
		)

		const val ITEM = "Item with a checkbox"

		const val SURFACE = 0xfffef7ff.toInt()

		const val PRIMARY = 0xff6750a4.toInt()

		const val ON_PRIMARY = 0xffffffff.toInt()

		const val ON_SURFACE_VARIANT = 0xff49454f.toInt()

		const val DISABLED = 0xffa8a3aa.toInt()

		const val FILL = 3

		const val OUTLINE = 0

		const val MIDDLE = 10

		const val CHECK_X = 11
		const val CHECK_Y = 10
	}
}
