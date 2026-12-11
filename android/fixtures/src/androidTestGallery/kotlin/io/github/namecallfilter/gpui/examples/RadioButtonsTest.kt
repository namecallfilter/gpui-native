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

/**
 * Taps and reads the gallery's radio buttons: a group of three, of which the app selects the one tapped, at first the
 * first, a disabled one unselected and selected, two selectable list items whose radio buttons are only drawn, and a
 * line that counts the clicks and names what was clicked last. The five radio buttons are one selectable group, and the
 * list items another in it. A third selectable group, under the line, has nothing in it to select.
 */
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

	/**
	 * Waits until a service reads each list item as a radio button, checked, and neither clickable nor offering a click,
	 * if it is the one at [chosen], and the other as one that is not checked and is clickable, at its place in one column
	 * of the two.
	 */
	private fun awaitChosen(chosen: Int) {
		val expected = ITEMS.indices.map {
			"android.widget.RadioButton, checkable true, checked ${it == chosen}, clickable ${it != chosen}, " +
				"offers a click ${it != chosen}, ${place(it, 0, it == chosen, ITEMS.size, 1)}"
		}
		awaitItems(ITEMS, expected, ::told)
	}

	/** What a service reads of a list item: what it is, whether it is checkable, checked and clickable, and its place. */
	private fun told(item: AccessibilityNodeInfo): String =
		"${item.className}, checkable ${item.isCheckable}, checked ${item.isChecked}, clickable ${item.isClickable}, " +
			"offers a click ${AccessibilityAction.ACTION_CLICK in item.actionList}, ${place(item)}"

	/** Shows the gallery's radio buttons, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Radio buttons")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	/** The ring of the radio button labelled [label], which its container holds. */
	private fun ring(activity: GpuiActivity, label: String): View = (described(activity, label) as ViewGroup).getChildAt(0)

	/** The ring of the radio button that the list item at [index] shows, the set's last canvases. */
	private fun item(activity: GpuiActivity, index: Int): View = canvases(activity).takeLast(2)[index]

	/** Whether accessibility services are told the radio button labelled [label] is selected. */
	private fun selected(activity: GpuiActivity, label: String): Boolean = described(activity, label).createAccessibilityNodeInfo().isChecked

	/** Waits until accessibility services are told the radio button labelled [label] is selected. */
	private fun awaitSelected(scenario: ActivityScenario<GpuiActivity>, label: String) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario) { selected(it, label) }) {
			check(SystemClock.uptimeMillis() < deadline) { "$label is not told selected once it is tapped" }
			SystemClock.sleep(50)
		}
	}

	/** Waits for the line that says the radio buttons and list items were clicked [clicks] times, the last on [label]. */
	private fun clicked(scenario: ActivityScenario<GpuiActivity>, clicks: Int, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Clicks: $clicks, the last on $label" } }
	}

	private companion object {
		/** The texts of the selectable list items, in order. */
		val ITEMS = listOf("First item", "Second item")

		/** The label of the selectable group that has nothing in it to select. */
		const val EMPTY = "Nothing to select"

		/** Whether each radio button starts selected, by its label. */
		val SELECTED = linkedMapOf(
			"Red" to true,
			"Green" to false,
			"Blue" to false,
			"Disabled radio button" to false,
			"Disabled selected radio button" to true,
		)

		/** Material's baseline light `surface`, which the gallery and a list item that is not chosen are drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `primary`, a selected radio button's ring and dot. */
		const val PRIMARY = 0xff6750a4.toInt()

		/** Material's baseline light `onSurfaceVariant`, an unselected radio button's ring. */
		const val ON_SURFACE_VARIANT = 0xff49454f.toInt()

		/** Material's baseline light `onSurface` at 38% over `surface`, a disabled radio button. */
		const val DISABLED = 0xffa8a3aa.toInt()

		/** The dp across from a radio button's left to the middle of its ring's 2 dp stroke, away from its antialiased edges. */
		const val RING = 1

		/** The dp across from a radio button's left to a point between its ring and its dot. */
		const val GAP = 3

		/** The dp across or down from a radio button's top left to its middle. */
		const val MIDDLE = 10
	}
}
