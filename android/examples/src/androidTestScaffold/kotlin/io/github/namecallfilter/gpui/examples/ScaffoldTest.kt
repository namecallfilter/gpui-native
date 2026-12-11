package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class ScaffoldTest {
	@Test
	fun aSwipeFromStartToEndArchivesAMessageAndOneFromEndToStartDeletesAnother() = show { scenario ->
		dragSlowly(text(scenario, "Message 1"), now { dp(it, 240) })
		texts(scenario) { texts -> texts.any { it.text == "7 in the inbox, 1 archived" } }
		dragSlowly(text(scenario, "Message 2"), -now { dp(it, 240) })
		texts(scenario) { texts -> texts.any { it.text == "6 in the inbox, 1 archived" } }

		tap(text(scenario, "Archived"))
		val archived = texts(scenario) { texts -> texts.any { it.text == "Message 1" } }
		assertTrue("only message 1 is archived", archived.none { it.text == "Message 2" })
	}

	@Test
	fun aShortSwipeLetsTheMessageBackIntoItsRow() = show { scenario ->
		val before = text(scenario, "Message 1").bounds
		val dx = now { dp(it, 40) }
		// The row takes the finger at its first move past touch slop.
		val slop = now { ViewConfiguration.get(it).scaledTouchSlop }
		val taken = (1..DRAG_STEPS).map { dx * it / DRAG_STEPS }.first { it > slop }
		dragSlowly(text(scenario, "Message 1"), dx) {
			val moved = text(scenario, "Message 1").bounds.left - before.left
			assertEquals("the row follows the finger one to one", (dx - taken).toFloat(), moved.toFloat(), 2f)
		}
		await("message 1 to be back in its row") { text(scenario, "Message 1").bounds == before }
		SystemClock.sleep(500)
		assertTrue("message 1 is still in the inbox", texts(scenario) { true }.any { it.text == INBOX })
	}

	@Test
	fun aClickOnATabScrollsThePagesToItsPageAndASwipeAlongThemSelectsTheTabOfTheOneTheySettleOn() = show { scenario ->
		tap(text(scenario, "About"))
		await("the about page to fill the pager") { left(scenario, ABOUT) == now { dp(it, 16) } }
		assertTrue("the row selects the about tab", now { selected(it, "About") })

		// More than half the page, so a finger that lets go at rest settles on the page before. The drag starts clear
		// of the edge that the back gesture takes.
		val y = text(scenario, ABOUT).bounds.centerY()
		val x = now { dp(it, 60) }
		dragSlowly(Text("", Rect(x, y, x, y)), now { dp(it, 300) })
		await("the archived page to fill the pager") { left(scenario, NONE_ARCHIVED) == now { dp(it, 16) } }
		// The host settles the pages and then tells the app, which selects the tab.
		await("the row to select the archived tab") { now { selected(it, "Archived") } }
	}

	@Test
	fun onAPhoneTheNavigationIsABarUnderTheContentWithTheButtonAndItsSnackbarAboveIt() = show { scenario ->
		val mail = text(scenario, "Mail").bounds
		val layout = text(scenario, "Layout").bounds
		assertEquals("the bar's items are side by side", mail.top, layout.top)
		assertTrue("the items share the bar's width", layout.left > now { it.window.decorView.width } / 2)
		// The selected item is as tall as the bar.
		val bar = now { bounds(generateSequence(textView(it, "Mail")) { view -> view.parent as? View }.first { view -> view.createAccessibilityNodeInfo().isSelected }) }
		val button = now { bounds(described(it, "New message")) }
		assertEquals("the button is 16 dp above the bar", (bar.top - now { dp(it, 16) }).toFloat(), button.bottom.toFloat(), 1f)

		tap(Text("", button))
		val snackbar = texts(scenario) { texts -> texts.any { it.text == "Message 9 came in" } }.first { it.text == "Message 9 came in" }
		assertTrue("the snackbar is 12 dp above the button", snackbar.bounds.bottom <= button.top - now { dp(it, 12) })
		texts(scenario) { texts -> texts.any { it.text == "9 in the inbox, 0 archived" } }
	}

	/**
	 * A window 900 dp wide, as a lower density makes the screen, is of expanded width: the navigation is a rail, and the
	 * open message is beside the list. Back at the phone's density the message takes the list's place, and back closes it.
	 */
	@Test
	fun inAWideWindowTheNavigationIsARailAndAMessageIsBesideTheListWhichItReplacesOnAPhone() = show { scenario ->
		val density = shell("wm density").lineSequence().firstOrNull { it.startsWith("Override density: ") }?.substringAfter(": ")?.trim()
		try {
			shell("wm density ${now { it.resources.displayMetrics.widthPixels } * 160 / WIDE}")
			await("the navigation to be a rail") {
				val mail = text(scenario, "Mail").bounds
				val layout = text(scenario, "Layout").bounds
				abs(mail.centerX() - layout.centerX()) <= 1 && layout.top > mail.bottom
			}
			tap(text(scenario, "Layout"))
			texts(scenario) { texts -> texts.any { it.text == "This window is expanded wide and expanded tall." } }
			tap(text(scenario, "Mail"))

			tap(text(scenario, "Message 1"))
			val message = texts(scenario) { texts -> texts.any { it.text == "This is message 1." } }.first { it.text == "This is message 1." }
			assertTrue("the message is beside the 96 dp rail and the 360 dp list", message.bounds.left >= now { dp(it, 96 + 360 + 24) })
			assertTrue("the list is in sight", now { textView(it, "Message 2").isShown })
		} finally {
			shell(density?.let { "wm density $it" } ?: "wm density reset")
		}

		// The host builds its views again for the new density.
		await("the message to take the list's place") {
			now { textViewOrNull(it, "Message 2")?.isShown == false && textViewOrNull(it, "This is message 1.")?.isShown == true }
		}
		assertEquals("the navigation is a bar again", text(scenario, "Mail").bounds.top, text(scenario, "Layout").bounds.top)
		InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
		await("back to close the message") {
			now { textViewOrNull(it, "Message 2")?.isShown == true && textViewOrNull(it, "This is message 1.") == null }
		}
	}

	/** Shows the inbox with every message in it, at its first page, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			// The app keeps its messages from one activity to the next.
			tap(text(scenario, "Reset"))
			texts(scenario) { texts -> texts.any { it.text == INBOX } && texts.any { it.text == "Message 1" } }
			check(scenario)
		}
	}

	/** Moves a finger from the middle of [from] [dx] pixels along, a little at a time, runs [held], and lifts it at rest. */
	private fun dragSlowly(from: Text, dx: Int, held: () -> Unit = {}) {
		val down = SystemClock.uptimeMillis()
		val at = { moved: Int -> Text("", Rect(from.bounds).apply { offset(moved, 0) }) }
		touch(at(0), MotionEvent.ACTION_DOWN, down)
		for (step in 1..DRAG_STEPS) {
			SystemClock.sleep(25)
			touch(at(dx * step / DRAG_STEPS), MotionEvent.ACTION_MOVE, down)
		}
		SystemClock.sleep(150)
		touch(at(dx), MotionEvent.ACTION_MOVE, down)
		held()
		touch(at(dx), MotionEvent.ACTION_UP, down)
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, label: String): Text =
		texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label }

	/** Where the text [label] starts on the screen, in pixels, if it is in sight. */
	private fun left(scenario: ActivityScenario<GpuiActivity>, label: String): Int? =
		texts(scenario) { true }.firstOrNull { it.text == label }?.bounds?.left

	/** Whether accessibility services are told that the tab [label] is selected. */
	private fun selected(activity: GpuiActivity, label: String): Boolean = element(activity, label).createAccessibilityNodeInfo().isSelected

	private fun dp(activity: GpuiActivity, dp: Int): Int = (dp * activity.resources.displayMetrics.density).roundToInt()

	/** Where [view] is on the screen. */
	private fun bounds(view: View): Rect = Rect().also { view.getGlobalVisibleRect(it) }

	private companion object {
		/** The line above the pager with every message in the inbox. */
		const val INBOX = "8 in the inbox, 0 archived"

		/** The text of the about page. */
		const val ABOUT = "Swipe along the pages, or click a tab, to go through them."

		/** What the archived page shows with nothing archived. */
		const val NONE_ARCHIVED = "Nothing is archived."

		/** How wide the screen is made, in dp, to be of Material's expanded width. */
		const val WIDE = 900

		/** How many moves a slow drag takes. */
		const val DRAG_STEPS = 20
	}
}
