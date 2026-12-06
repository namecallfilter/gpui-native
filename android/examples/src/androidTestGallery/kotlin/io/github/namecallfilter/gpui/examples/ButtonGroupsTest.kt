package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.min

/**
 * Taps, holds and reads the gallery's button groups: three filled buttons, a tonal button with an icon before an
 * outlined and a filled button, and three tonal buttons whose middle one is disabled, over a line that counts the
 * clicks and names the button clicked last.
 */
@RunWith(AndroidJUnit4::class)
class ButtonGroupsTest {
	@Test
	fun aTapOnAGroupsButtonClicksItAndOneOnADisabledButtonDoesNot() {
		show { scenario ->
			tap(text(scenario, "Disabled"))
			for ((index, label) in (FILLED + MIXED + listOf("Back", "Next")).withIndex()) {
				tap(text(scenario, label))
				clicked(scenario, index + 1, label)
			}
		}
	}

	@Test
	fun aHeldButtonBetweenTwoWidensIntoEachAndTheyNarrowByAsMuch() {
		show { scenario ->
			val rest = sides(scenario, FILLED)
			val growth = min(RATIO * width(rest[1]) / 2, LIMIT * density(scenario))
			held(scenario, "Two") {
				awaitSides(scenario, FILLED, listOf(
					rest[0].first to rest[0].second - growth,
					rest[1].first - growth to rest[1].second + growth,
					rest[2].first + growth to rest[2].second,
				))
			}
			awaitSides(scenario, FILLED, rest)
		}
	}

	@Test
	fun aHeldButtonAtAnEndWidensIntoItsOneNeighbor() {
		show { scenario ->
			val rest = sides(scenario, MIXED)
			val growth = min(RATIO * width(rest[0]), LIMIT * density(scenario))
			held(scenario, "Add") {
				awaitSides(scenario, MIXED, listOf(
					rest[0].first to rest[0].second + growth,
					rest[1].first + growth to rest[1].second,
					rest[2],
				))
			}
			awaitSides(scenario, MIXED, rest)
		}
	}

	@Test
	fun aDisabledButtonDoesNotWidenButNarrowsForItsNeighbor() {
		show { scenario ->
			val rest = sides(scenario, WITH_DISABLED)
			held(scenario, "Disabled") {
				SystemClock.sleep(HELD)
				assertEquals("the disabled button and its neighbors stay as they are", rest, sides(scenario, WITH_DISABLED))
			}
			val growth = min(RATIO * width(rest[2]), LIMIT * density(scenario))
			held(scenario, "Next") {
				awaitSides(scenario, WITH_DISABLED, listOf(
					rest[0],
					rest[1].first to rest[1].second - growth,
					rest[2].first - growth to rest[2].second,
				))
			}
		}
	}

	@Test
	fun aHeldButtonAndItsNarrowedNeighborsKeepTheirLabelsInTheirMiddles() {
		show { scenario ->
			val rest = sides(scenario, FILLED)
			val growth = min(RATIO * width(rest[1]) / 2, LIMIT * density(scenario))
			held(scenario, "Two") {
				awaitSides(scenario, FILLED, listOf(
					rest[0].first to rest[0].second - growth,
					rest[1].first - growth to rest[1].second + growth,
					rest[2].first + growth to rest[2].second,
				))
				onActivity(scenario) { activity ->
					for (label in FILLED) {
						val container = onScreen(container(activity, label))
						val text = onScreen(element(activity, label))
						assertTrue("$label's text $text is in the middle of $container", abs(container.exactCenterX() - text.exactCenterX()) <= 2)
					}
				}
			}
		}
	}

	@Test
	fun accessibilityServicesAreToldEachButtonIsOneInItsBoxAndWhichIsDisabled() {
		show { scenario ->
			val density = density(scenario)
			for (label in FILLED + MIXED + WITH_DISABLED) {
				val info = onActivity(scenario) { container(it, label).createAccessibilityNodeInfo() }
				assertEquals("android.widget.Button", info.className)
				val bounds = Rect().also { info.getBoundsInScreen(it) }
				assertTrue("$label's bounds are 48 dp tall: $bounds", abs(bounds.height() - 48 * density) <= 1)
				val enabled = label != "Disabled"
				assertEquals("$label is enabled and clickable unless disabled", enabled to enabled, info.isEnabled to info.isClickable)
			}
			assertFalse(onActivity(scenario) { container(it, "Disabled").isClickable })
		}
	}

	/** Shows the gallery's button groups, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Button groups")
			texts(scenario) { texts -> texts.any { it.text == "Clicks: 0" } }
			check(scenario)
		}
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/**
	 * The container of the button labelled [label]: the element of that label is in the button's content, which is in
	 * the element that the button's next neighbor narrows, which is in the container.
	 */
	private fun container(activity: GpuiActivity, label: String): View = element(activity, label).parent.parent.parent as View

	private fun density(scenario: ActivityScenario<GpuiActivity>): Float = onActivity(scenario) { it.resources.displayMetrics.density }

	/** Where [view] is on the screen. */
	private fun onScreen(view: View): Rect {
		val at = IntArray(2).also(view::getLocationOnScreen)
		return Rect(at[0], at[1], at[0] + view.width, at[1] + view.height)
	}

	/** The left and right of the container of each button labelled one of [labels], in pixels on the screen. */
	private fun sides(scenario: ActivityScenario<GpuiActivity>, labels: List<String>): List<Pair<Float, Float>> =
		onActivity(scenario) { activity ->
			labels.map { onScreen(container(activity, it)) }.map { it.left.toFloat() to it.right.toFloat() }
		}

	private fun width(sides: Pair<Float, Float>): Float = sides.second - sides.first

	/**
	 * Waits until the containers of the buttons labelled [labels] have had the sides [expected], to 2 pixels, for
	 * [STILL] ms, so that a spring that only passes them on its way is not taken for them.
	 */
	private fun awaitSides(scenario: ActivityScenario<GpuiActivity>, labels: List<String>, expected: List<Pair<Float, Float>>) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		var since: Long? = null
		while (true) {
			val now = SystemClock.uptimeMillis()
			val sides = sides(scenario, labels)
			val at = sides.zip(expected).all { (side, want) -> abs(side.first - want.first) <= 2 && abs(side.second - want.second) <= 2 }
			since = if (at) since ?: now else null
			if (since != null && now - since >= STILL) return
			check(now < deadline) { "the buttons $labels are at $sides, not $expected" }
			SystemClock.sleep(50)
		}
	}

	/** Holds the button labelled [label] down while [check] runs, and then lets it go. */
	private fun held(scenario: ActivityScenario<GpuiActivity>, label: String, check: () -> Unit) {
		val down = SystemClock.uptimeMillis()
		val text = text(scenario, label)
		touch(text, MotionEvent.ACTION_DOWN, down)
		try {
			check()
		} finally {
			touch(text, MotionEvent.ACTION_UP, down)
		}
	}

	/** Waits for the line that says the buttons were clicked [clicks] times, the last on [label]. */
	private fun clicked(scenario: ActivityScenario<GpuiActivity>, clicks: Int, label: String) {
		texts(scenario) { texts -> texts.any { it.text == "Clicks: $clicks, the last on $label" } }
	}

	private companion object {
		/** The labels of the group of filled buttons. */
		val FILLED = listOf("One", "Two", "Three")

		/** The labels of the group of a tonal button with an icon, an outlined button and a filled button. */
		val MIXED = listOf("Add", "Edit", "Share")

		/** The labels of the group whose middle button is disabled. */
		val WITH_DISABLED = listOf("Back", "Disabled", "Next")

		/** The fraction of its width by which a held button widens. */
		const val RATIO = 0.15f

		/** The most dp by which a button widens into a neighbor, the neighbor's trailing space. */
		const val LIMIT = 16

		/** How long, in ms, the sides of the buttons stay where they are awaited. */
		const val STILL = 300L

		/** How long, in ms, a disabled button is held to see that nothing widens. */
		const val HELD = 1_000L
	}
}
