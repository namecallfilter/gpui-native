package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Taps and reads the gallery's list items: one of one line, one of two and one of three that is clicked, two
 * selectable items of which the first is chosen, a toggleable item that is not checked and a disabled one, and a line
 * that counts the clicks and names the item clicked last.
 */
@RunWith(AndroidJUnit4::class)
class ListItemsTest {
	@Test
	fun eachListItemIsAsTallAsItsLines() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				for ((item, height) in listOf("One line" to 56, "Two lines" to 72, "Three lines" to 88)) {
					// Each view's bounds are whole pixels, so a length is to within a pixel of its dp.
					assertEquals("$item's height", height * density, container(activity, item).height.toFloat(), 1f)
				}
			}
		}
	}

	@Test
	fun aTapChoosesASelectableItemAndTogglesAToggleableOneWhichAreRoundedInTheSecondaryContainerColorWhileSo() {
		inBaseline(::show) { scenario ->
			awaitShown(scenario, SECONDARY_CONTAINER, LEFT, MIDDLE) { container(it, "Small") }
			awaitShown(scenario, SURFACE, LEFT, MIDDLE) { container(it, "Large") }
			tap(text(scenario, "Large"))
			awaitShown(scenario, SECONDARY_CONTAINER, LEFT, MIDDLE) { container(it, "Large") }
			awaitShown(scenario, SURFACE, CORNER, CORNER) { container(it, "Large") }
			awaitShown(scenario, SURFACE, LEFT, MIDDLE) { container(it, "Small") }
			awaitShown(scenario, SURFACE, LEFT, MIDDLE) { container(it, "Wi-Fi") }
			tap(text(scenario, "Wi-Fi"))
			awaitShown(scenario, SECONDARY_CONTAINER, LEFT, MIDDLE) { container(it, "Wi-Fi") }
			tap(text(scenario, "Wi-Fi"))
			awaitShown(scenario, SURFACE, LEFT, MIDDLE) { container(it, "Wi-Fi") }
		}
	}

	@Test
	fun aTapOnAListItemClicksItUnlessItIsDisabled() {
		show { scenario ->
			tap(text(scenario, "Disabled"))
			tap(text(scenario, "Three lines"))
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 1, the last on Three lines" } }
		}
	}

	@Test
	fun accessibilityServicesAreToldASelectableItemIsARadioButtonAndAToggleableOneACheckbox() {
		show { scenario ->
			val (small, large, wifi, disabled) = onActivity(scenario) { activity ->
				listOf("Small", "Large", "Wi-Fi", "Disabled").map { container(activity, it).createAccessibilityNodeInfo() }
			}
			for (info in listOf(small, large)) assertEquals("android.widget.RadioButton", info.className)
			assertTrue("the chosen item is checked", small.isCheckable && small.isChecked)
			assertTrue("the other is not", large.isCheckable && !large.isChecked)
			assertEquals("android.widget.CheckBox", wifi.className)
			assertTrue(wifi.isCheckable && !wifi.isChecked)
			assertFalse(disabled.isEnabled || disabled.isClickable)
			tap(text(scenario, "Wi-Fi"))
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (!onActivity(scenario) { container(it, "Wi-Fi").createAccessibilityNodeInfo().isChecked }) {
				check(SystemClock.uptimeMillis() < deadline) { "the toggleable item is not told checked once it is tapped" }
				SystemClock.sleep(50)
			}
		}
	}

	/** Shows the gallery's list items, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "List items")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** The container of the list item whose main content is the text [item], which holds the column of that text. */
	private fun container(activity: GpuiActivity, item: String): View = element(activity, item).parent as View

	private companion object {
		/** Material's baseline light `surface`, which the gallery and a list item that is not selected are drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `secondaryContainer`, a selected list item's container. */
		const val SECONDARY_CONTAINER = 0xffe8def8.toInt()

		/** The dp across from a list item's left to a point in its container before its content. */
		const val LEFT = 8

		/** The dp down from the top of a list item of one line to its middle. */
		const val MIDDLE = 28

		/**
		 * The dp across and down from a list item's top left at which its container is drawn while its corners are
		 * 4 dp, and not while they are 16 dp, selected.
		 */
		const val CORNER = 2
	}
}
