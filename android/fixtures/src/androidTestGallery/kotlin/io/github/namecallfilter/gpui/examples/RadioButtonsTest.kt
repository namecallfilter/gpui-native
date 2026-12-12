package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class RadioButtonsTest {
	@Test
	fun aTapOnARadioButtonSelectsItUnlessItIsDisabled() {
		show { scenario ->
			tap(onScreen(scenario, "Disabled radio button"))
			tap(onScreen(scenario, "Green"))
			clicked(scenario, 1, "Green")
			awaitSelected(scenario, "Green")
			assertEquals("the one selected before is not", false, onActivity(scenario) { selected(it, "Red") })
			tap(onScreen(scenario, "Green"))
			clicked(scenario, 2, "Green")
			assertEquals("the one tapped again stays selected", true, onActivity(scenario) { selected(it, "Green") })
		}
	}

	@Test
	fun aTouchInTheBox48DpSquareAroundARadioButtonClicksIt() {
		show { scenario ->
			val container = onScreen(scenario, "Blue").bounds
			val outside = onActivity(scenario) { (2 * it.resources.displayMetrics.density).toInt() }
			tap(container.left - outside, container.centerY())
			clicked(scenario, 1, "Blue")
			tap(container.centerX(), container.bottom + outside)
			clicked(scenario, 2, "Blue")
		}
	}

	@Test
	fun accessibilityServicesAreToldEachRadioButtonIsARadioButtonWithItsLabelAndStateInItsBox() {
		show { scenario ->
			val density = onActivity(scenario) { it.resources.displayMetrics.density }
			for ((label, selected) in SELECTED) {
				val info = onActivity(scenario) { described(it, label).createAccessibilityNodeInfo() }
				assertEquals("android.widget.RadioButton", info.className)
				assertEquals(label, info.contentDescription?.toString())
				assertTrue("$label is checkable", info.isCheckable)
				assertEquals("$label is told checked if it is selected", selected, info.isChecked)
				val enabled = !label.startsWith("Disabled")
				assertEquals(
					"$label is enabled unless disabled, and clickable and offers a click unless disabled or selected",
					listOf(enabled, enabled && !selected, enabled && !selected),
					listOf(info.isEnabled, info.isClickable, AccessibilityAction.ACTION_CLICK in info.actionList),
				)
				val bounds = Rect().also { info.getBoundsInScreen(it) }
				assertTrue("$label's bounds are 48 dp square: $bounds", listOf(bounds.width(), bounds.height()).all { abs(it - 48 * density) <= 1 })
			}
		}
	}

	@Test
	fun aSelectedRadioButtonIsARingAroundADotInThePrimaryColorAndAnUnselectedOneOnlyARing() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, PRIMARY, RING, MIDDLE) { ring(it, "Red") }
			awaitShown(scenario, SURFACE, GAP, MIDDLE) { ring(it, "Red") }
			awaitShown(scenario, PRIMARY, MIDDLE, MIDDLE) { ring(it, "Red") }
			awaitShown(scenario, ON_SURFACE_VARIANT, RING, MIDDLE) { ring(it, "Green") }
			awaitShown(scenario, SURFACE, MIDDLE, MIDDLE) { ring(it, "Green") }
			awaitShown(scenario, DISABLED, MIDDLE, MIDDLE, tolerance = 2) { ring(it, "Disabled selected radio button") }
			awaitShown(scenario, DISABLED, RING, MIDDLE, tolerance = 2) { ring(it, "Disabled radio button") }
			awaitShown(scenario, SURFACE, MIDDLE, MIDDLE) { ring(it, "Disabled radio button") }
			tap(onScreen(scenario, "Green"))
			awaitShown(scenario, PRIMARY, MIDDLE, MIDDLE) { ring(it, "Green") }
			awaitShown(scenario, PRIMARY, RING, MIDDLE) { ring(it, "Green") }
			awaitShown(scenario, SURFACE, MIDDLE, MIDDLE) { ring(it, "Red") }
			awaitShown(scenario, ON_SURFACE_VARIANT, RING, MIDDLE) { ring(it, "Red") }
		}
	}

	@Test
	fun aTapOnAListItemChoosesItAndSelectsTheRadioButtonThatItShows() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, PRIMARY, MIDDLE, MIDDLE) { item(it, 0) }
			awaitShown(scenario, ON_SURFACE_VARIANT, RING, MIDDLE) { item(it, 1) }
			tap(texts(scenario) { texts -> texts.any { it.text == "Second item" } }.first { it.text == "Second item" })
			clicked(scenario, 1, "Second item")
			awaitShown(scenario, PRIMARY, MIDDLE, MIDDLE) { item(it, 1) }
			awaitShown(scenario, ON_SURFACE_VARIANT, RING, MIDDLE) { item(it, 0) }
			awaitShown(scenario, SURFACE, MIDDLE, MIDDLE) { item(it, 0) }
		}
	}

	@Test
	fun aServiceReadsEachRadioButtonAtItsPlaceInTheirColumnWhichTheListItemsGroupInItDoesNotAddTo() = asAScreenReader {
		show { _ ->
			val labels = SELECTED.keys.toList()
			awaitItems(labels, labels.mapIndexed { index, label -> place(index, 0, SELECTED.getValue(label), labels.size, 1) }, ::place)
		}
	}

	@Test
	fun aServiceReadsEachListItemAsARadioButtonCheckedWhileChosenAtItsPlaceInTheirColumn() = asAScreenReader {
		show { scenario ->
			awaitChosen(0)
			tap(texts(scenario) { texts -> texts.any { it.text == "Second item" } }.first { it.text == "Second item" })
			awaitChosen(1)
		}
	}

	@Test
	fun accessibilityServicesAreToldOfNoCollectionInASelectableGroupWithNothingInItToSelect() {
		show { scenario ->
			val info = onActivity(scenario) { described(it, EMPTY).createAccessibilityNodeInfo() }
			assertEquals("the group is told a collection", null, info.collectionInfo)
		}
	}

	private fun awaitChosen(chosen: Int) {
		val expected = ITEMS.indices.map {
			"android.widget.RadioButton, checkable true, checked ${it == chosen}, clickable ${it != chosen}, " +
				"offers a click ${it != chosen}, ${place(it, 0, it == chosen, ITEMS.size, 1)}"
		}
		awaitItems(ITEMS, expected, ::told)
	}

	private fun told(item: AccessibilityNodeInfo): String =
		"${item.className}, checkable ${item.isCheckable}, checked ${item.isChecked}, clickable ${item.isClickable}, " +
			"offers a click ${AccessibilityAction.ACTION_CLICK in item.actionList}, ${place(item)}"

	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Radio buttons")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	private fun ring(activity: GpuiActivity, label: String): View = (described(activity, label) as ViewGroup).getChildAt(0)

	private fun item(activity: GpuiActivity, index: Int): View = canvases(activity).takeLast(2)[index]

	private fun selected(activity: GpuiActivity, label: String): Boolean = described(activity, label).createAccessibilityNodeInfo().isChecked

	private fun awaitSelected(scenario: ActivityScenario<GpuiActivity>, label: String) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario) { selected(it, label) }) {
			check(SystemClock.uptimeMillis() < deadline) { "$label is not told selected once it is tapped" }
			SystemClock.sleep(50)
		}
	}

	private fun clicked(scenario: ActivityScenario<GpuiActivity>, clicks: Int, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Clicks: $clicks, the last on $label" } }
	}

	private companion object {
		val ITEMS = listOf("First item", "Second item")

		const val EMPTY = "Nothing to select"

		val SELECTED = linkedMapOf(
			"Red" to true,
			"Green" to false,
			"Blue" to false,
			"Disabled radio button" to false,
			"Disabled selected radio button" to true,
		)

		const val SURFACE = 0xfffef7ff.toInt()

		const val PRIMARY = 0xff6750a4.toInt()

		const val ON_SURFACE_VARIANT = 0xff49454f.toInt()

		const val DISABLED = 0xffa8a3aa.toInt()

		const val RING = 1

		const val GAP = 3

		const val MIDDLE = 10
	}
}
