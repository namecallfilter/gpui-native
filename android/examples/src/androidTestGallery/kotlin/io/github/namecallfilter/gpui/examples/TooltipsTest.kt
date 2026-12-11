package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Presses, hovers over, focuses and reads the gallery's tooltips: an icon button, Add, which counts the notes it adds, with a
 * plain tooltip, "Add a note", that hides itself after a while, and a button that shows it, and an icon button, Search,
 * with a persistent rich tooltip titled Search, whose action Got it dismisses it. A line above them says how many notes
 * were added and whether each tooltip is shown.
 */
@RunWith(AndroidJUnit4::class)
class TooltipsTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Test
	fun aLongPressOnTheAddButtonShowsItsPlainTooltipAboveItForAWhileAndMakesNoClick() = show { scenario ->
		val add = button(scenario, "Add")
		longPress(scenario, add, PLAIN_SHOWN)
		await("the tooltip has grown to its size") { now { activity -> tooltip(activity, PLAIN)?.let(::entered) == true } }
		now { activity ->
			val pane = checkNotNull(tooltip(activity, PLAIN))
			val tooltip = onScreen((pane as ViewGroup).getChildAt(0))
			// The button's 40 dp container is centered in its 48 dp box, which the tooltip is 4 dp above.
			val above = 8 * activity.resources.displayMetrics.density
			assertTrue(
				"the tooltip ends ${add.bounds.top - tooltip.bottom} px above the button",
				abs(add.bounds.top - tooltip.bottom - above) <= 2,
			)
			assertTrue("the tooltip is centered over the button", abs(tooltip.centerX() - add.bounds.centerX()) <= 1)
			assertEquals("the tooltip is a pane titled Tooltip", "Tooltip", pane.accessibilityPaneTitle?.toString())
		}
		awaitHidden(scenario)
	}

	@Test
	fun aMouseOverTheAddButtonShowsItsPlainTooltipUntilItLeaves() = show { scenario ->
		val add = button(scenario, "Add").bounds
		hover(scenario, MotionEvent.ACTION_HOVER_ENTER, add.centerX(), add.centerY())
		hover(scenario, MotionEvent.ACTION_HOVER_MOVE, add.centerX(), add.centerY())
		line(scenario, PLAIN_SHOWN)
		// Longer than a tooltip that a long press shows stays.
		SystemClock.sleep(2_000)
		line(scenario, PLAIN_SHOWN)
		hover(scenario, MotionEvent.ACTION_HOVER_EXIT, add.centerX(), add.centerY())
		awaitHidden(scenario)
	}

	@Test
	fun theButtonShowsThePlainTooltipWhichHidesItselfAfterAWhile() = show { scenario ->
		tap(text(scenario, "Show the plain tooltip"))
		line(scenario, PLAIN_SHOWN)
		SystemClock.sleep(800)
		line(scenario, PLAIN_SHOWN)
		awaitHidden(scenario)
	}

	@Test
	fun theRichTooltipStaysUntilATapOutsideBackOrItsActionDismissesIt() = show { scenario ->
		val search = button(scenario, "Search")
		longPress(scenario, search, RICH_SHOWN)
		text(scenario, "Find notes by their words.")
		SystemClock.sleep(2_000)
		line(scenario, RICH_SHOWN)
		// The tooltip takes the tap outside it, so Add adds no note.
		tap(button(scenario, "Add"))
		awaitHidden(scenario)

		longPress(scenario, search, RICH_SHOWN)
		instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
		awaitHidden(scenario)

		longPress(scenario, search, RICH_SHOWN)
		tap(text(scenario, "Got it"))
		awaitHidden(scenario)
	}

	@Test
	fun showingTheRichTooltipHidesThePlainOne() = show { scenario ->
		// A mouse's hover shows the plain tooltip for as long as the mouse stays, so only the rich one hides it.
		val add = button(scenario, "Add").bounds
		hover(scenario, MotionEvent.ACTION_HOVER_ENTER, add.centerX(), add.centerY())
		line(scenario, PLAIN_SHOWN)
		longPress(scenario, button(scenario, "Search"), RICH_SHOWN)
		instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
		awaitHidden(scenario)
		hover(scenario, MotionEvent.ACTION_HOVER_EXIT, add.centerX(), add.centerY())
	}

	@Test
	fun keyboardFocusOnTheAddButtonShowsItsPlainTooltipUntilFocusLeavesOrEscapeDismissesIt() = show { scenario ->
		// The first key leaves touch mode, out of which a button keeps the focus that it is given.
		instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
		now { activity -> assertTrue("Add takes focus", described(activity, "Add").requestFocus()) }
		line(scenario, PLAIN_SHOWN)
		// Longer than a tooltip that a long press shows stays.
		SystemClock.sleep(2_000)
		line(scenario, PLAIN_SHOWN)
		instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
		awaitHidden(scenario)
		now { activity -> assertTrue("Tab moved focus to Search", described(activity, "Search").isFocused) }

		now { activity -> assertTrue("Add takes focus", described(activity, "Add").requestFocus()) }
		line(scenario, PLAIN_SHOWN)
		instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_ESCAPE)
		awaitHidden(scenario)
		// Escape went to the tooltip and not on to Android as back, which would leave the gallery's tooltips.
		SystemClock.sleep(500)
		line(scenario, HIDDEN)
	}

	@Test
	fun aServicesLongClickOnTheAddButtonIsLabelledShowTooltipAndShowsItsTooltip() = show { scenario ->
		now { activity ->
			val add = described(activity, "Add")
			val info = add.createAccessibilityNodeInfo()
			assertTrue("services are offered a long click", info.isLongClickable)
			val longClick = info.actionList.single { it.id == AccessibilityNodeInfo.ACTION_LONG_CLICK }
			assertEquals("Show tooltip", longClick.label?.toString())
			assertTrue(add.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null))
		}
		line(scenario, PLAIN_SHOWN)
		awaitHidden(scenario)
	}

	/** Shows the gallery's tooltips, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Tooltips")
			line(scenario, HIDDEN)
			check(scenario)
		}
	}

	/** Touches [button] until the line says [shown], and lifts. */
	private fun longPress(scenario: ActivityScenario<GpuiActivity>, button: Text, shown: String) {
		val down = SystemClock.uptimeMillis()
		touch(button, MotionEvent.ACTION_DOWN, down)
		line(scenario, shown)
		touch(button, MotionEvent.ACTION_UP, down)
	}

	/** Waits until both tooltips are hidden, their texts gone, and no note was added. */
	private fun awaitHidden(scenario: ActivityScenario<GpuiActivity>) {
		texts(scenario, { tooltip(it, PLAIN) == null && tooltip(it, RICH) == null }) { texts -> texts.any { it.text == HIDDEN } }
	}

	/** Waits until the line says [said]. */
	private fun line(scenario: ActivityScenario<GpuiActivity>, said: String) {
		texts(scenario) { texts -> texts.any { it.text == said } }
	}

	/** Where the icon button described as [label] is. */
	private fun button(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		Text("", onActivity(scenario) { onScreen(described(it, label)) })

	/** The pane of the tooltip that shows [text], if it is shown. */
	private fun tooltip(activity: GpuiActivity, text: String): View? {
		val view = textViewOrNull(activity, text) ?: return null
		return generateSequence(view) { it.parent as? View }.firstOrNull { it.accessibilityPaneTitle != null }?.takeIf { it.isShown }
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	private companion object {
		/** The texts of the tooltips. */
		const val PLAIN = "Add a note"
		const val RICH = "Find notes by their words."

		/** The line while no note was added, with both tooltips hidden, and with one of them shown. */
		const val HIDDEN = "Notes: 0, the plain tooltip hidden, the rich tooltip hidden"
		const val PLAIN_SHOWN = "Notes: 0, the plain tooltip shown, the rich tooltip hidden"
		const val RICH_SHOWN = "Notes: 0, the plain tooltip hidden, the rich tooltip shown"
	}
}
