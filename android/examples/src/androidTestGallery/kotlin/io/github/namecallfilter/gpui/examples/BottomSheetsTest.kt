package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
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

/**
 * Shows, moves and closes the gallery's modal bottom sheets: one taller than half the window, which shows partially
 * expanded, with "Hide", "Block", which blocks the app thread for three seconds, and a list of thirty items, and a short
 * one, each shown by a button, and a line that says what closed the last sheet. Where a sheet is, is where the top of
 * its drag handle is, which is the top of the sheet.
 */
@RunWith(AndroidJUnit4::class)
class BottomSheetsTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Test
	fun theSheetFollowsTheFingerWhileTheAppThreadIsBlockedAndAFlingUpExpandsIt() {
		show { scenario ->
			open(scenario, "Show bottom sheet", ::awaitPartiallyExpanded)
			val clicked = SystemClock.uptimeMillis()
			tap(text(scenario, "Block"))
			// The app takes the click, and then sleeps for three seconds.
			SystemClock.sleep(300)

			val finger = Finger(handle(scenario))
			finger.moveBy(-SLOP)
			val start = top(scenario)
			val from = finger.y
			repeat(4) {
				finger.moveBy(-24f * DP)
				assertEquals("the sheet is as far up as the finger", start - (from - finger.y), top(scenario), 1f)
			}
			assertTrue("the sheet followed while the app thread was blocked", SystemClock.uptimeMillis() - clicked < 3_000)
			finger.fling(-8f * DP, 3)
			awaitExpanded("the sheet that the finger flings up expands")
		}
	}

	@Test
	fun aListAtItsTopDragsTheSheetUpToExpandedDownFromThereAndAwayToClose() {
		show { scenario ->
			open(scenario, "Show bottom sheet", ::awaitPartiallyExpanded)
			val first = onActivity(scenario) { firstItem(it) }

			var finger = Finger(text(scenario, "Item 3"))
			finger.moveBy(-SLOP)
			var start = top(scenario)
			var from = finger.y
			repeat(4) { finger.moveBy(-20f * DP) }
			assertEquals("a move up on the list moves the sheet up", start - (from - finger.y), top(scenario), NESTED)
			assertEquals("and does not scroll the list", first, onActivity(scenario) { firstItem(it) }, 1f)
			finger.fling(-8f * DP, 3)
			awaitExpanded("the sheet that the list flings up expands")
			assertEquals("and the list does not fling", first, onActivity(scenario) { firstItem(it) }, 1f)

			finger = Finger(text(scenario, "Item 3"))
			finger.moveBy(SLOP)
			start = top(scenario)
			from = finger.y
			repeat(4) { finger.moveBy(20f * DP) }
			assertEquals("a move down on the list at its top moves the sheet down", start + (finger.y - from), top(scenario), NESTED)
			assertEquals("and does not scroll the list", first, onActivity(scenario) { firstItem(it) }, 1f)
			finger.rest()
			finger.lift()
			awaitExpanded("the sheet that the finger lets go of at rest settles on the nearest value")

			finger = Finger(text(scenario, "Item 3"))
			finger.moveBy(SLOP)
			finger.fling(20f * DP, 4)
			awaitPartiallyExpanded("the sheet that the list flings down partially expands")

			finger = Finger(text(scenario, "Item 3"))
			finger.moveBy(SLOP)
			finger.fling(20f * DP, 4)
			closed(scenario, "a drag")
		}
	}

	@Test
	fun aListThatLetsTheExpandedSheetGoMovingSlowlyPartiallyExpandsItOnceItMovedIt56Dp() {
		show { scenario ->
			open(scenario, "Show bottom sheet", ::awaitPartiallyExpanded)
			tap(handle(scenario))
			awaitExpanded("the drag handle expands the sheet")

			val flings = ViewConfiguration.get(instrumentation.targetContext).scaledMinimumFlingVelocity / DP
			assertTrue("the list does not fling at 40 dp a second, so the lift ends its nested scroll: $flings", flings > 40f)
			val finger = Finger(text(scenario, "Item 3"))
			finger.moveBy(SLOP)
			finger.drift(70f * DP, 40f)
			awaitPartiallyExpanded("the sheet that the list lets go of moving slowly, 70 dp down, partially expands")
		}
	}

	@Test
	fun backMovesAnExpandedSheetToPartiallyExpandedAndThenClosesIt() {
		show { scenario ->
			open(scenario, "Show bottom sheet", ::awaitPartiallyExpanded)
			tap(handle(scenario))
			awaitExpanded("the drag handle expands the sheet")

			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			awaitPartiallyExpanded("back partially expands the sheet")
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			closed(scenario, "back")
		}
	}

	@Test
	fun aTapOnTheScrimAboveASheetItsDragHandleWhileItIsExpandedAndHideCloseIt() {
		show { scenario ->
			open(scenario, "Show bottom sheet", ::awaitPartiallyExpanded)
			tapAbove(scenario)
			closed(scenario, "a tap outside")

			open(scenario, "Show bottom sheet", ::awaitPartiallyExpanded)
			tap(handle(scenario))
			awaitExpanded("the drag handle expands the sheet")
			tap(handle(scenario))
			closed(scenario, "the drag handle")

			open(scenario, "Show short sheet", ::awaitExpanded)
			tapAbove(scenario)
			closed(scenario, "a tap outside")

			open(scenario, "Show bottom sheet", ::awaitPartiallyExpanded)
			tap(text(scenario, "Hide"))
			closed(scenario, "Hide")
		}
	}

	/** Shows the gallery's bottom sheets, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Bottom sheets")
			texts(scenario) { texts -> texts.any { it.text == "Closed by: nothing yet" } }
			check(scenario)
		}
	}

	/** Taps the button labelled [button] and waits until the sheet it shows rests, as [rest] waits for it. */
	private fun open(scenario: ActivityScenario<GpuiActivity>, button: String, rest: (String) -> Unit) {
		tap(text(scenario, button))
		rest("$button shows a sheet")
	}

	/** Taps the scrim halfway between the top of the screen and the top of the shown sheet. */
	private fun tapAbove(scenario: ActivityScenario<GpuiActivity>) {
		val (x, y) = onActivity(scenario) { activity -> onScreen(checkNotNull(handleView(activity))).let { it.centerX() to it.top / 2 } }
		tap(x, y)
	}

	/** Waits until the line says [by] closed the sheet last, and no sheet is shown. */
	private fun closed(scenario: ActivityScenario<GpuiActivity>, by: String) {
		texts(scenario, { handleView(it) == null }) { texts -> texts.any { it.text == "Closed by: $by" } }
	}

	/** Waits until the shown sheet rests partially expanded, half the window up from its bottom, which is [what]. */
	private fun awaitPartiallyExpanded(what: String) =
		awaitRest(what, expandable = true) { activity ->
			val content = activity.findViewById<View>(android.R.id.content)
			onScreen(content).bottom - content.height / 2f
		}

	/** Waits until the shown sheet rests expanded, all of it up from the window's bottom, which is [what]. */
	private fun awaitExpanded(what: String) =
		awaitRest(what, expandable = false) { activity ->
			onScreen(activity.findViewById(android.R.id.content)).bottom - pane(activity).height.toFloat()
		}

	/**
	 * Waits until the top of the shown sheet is where [top] says, which is [what], and the app has the sheet there: its
	 * drag handle offers to expand it if [expandable], as it does once the app has the sheet partially expanded and not
	 * before. The app declares the sheet's drag once it has the sheet shown, so a touch before then would miss it. It reads
	 * the activity [now], as the sheet moves.
	 */
	private fun awaitRest(what: String, expandable: Boolean, top: (GpuiActivity) -> Float) =
		await(what) {
			now { activity ->
				val handle = handleView(activity) ?: return@now false
				val offered = AccessibilityAction.ACTION_EXPAND in handle.createAccessibilityNodeInfo().actionList
				abs(onScreen(handle).top - top(activity)) <= 1.5f && offered == expandable
			}
		}

	/** Where the top of the shown sheet is on the screen, in pixels. */
	private fun top(scenario: ActivityScenario<GpuiActivity>): Float =
		onActivity(scenario) { activity -> onScreen(checkNotNull(handleView(activity)) { "no sheet is shown" }).top.toFloat() }

	/** How far below the top of the shown sheet its list's first item is, in pixels. */
	private fun firstItem(activity: GpuiActivity): Float =
		(onScreen(element(activity, "Item 1")).top - onScreen(checkNotNull(handleView(activity))).top).toFloat()

	/** Where the drag handle of the shown sheet is on the screen, which a touch goes to the middle of. */
	private fun handle(scenario: ActivityScenario<GpuiActivity>): Text =
		onActivity(scenario) { activity -> Text("", onScreen(checkNotNull(handleView(activity)) { "no sheet is shown" })) }

	/** The view of the shown sheet's drag handle, if a sheet is shown. */
	private fun handleView(activity: GpuiActivity): View? {
		val found = ArrayList<View>()
		activity.findViewById<View>(android.R.id.content).findViewsWithText(found, HANDLE, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
		return found.firstOrNull { it.contentDescription?.toString() == HANDLE }
	}

	/** The view of the shown sheet, which is the pane of its title, and as tall as the sheet. */
	private fun pane(activity: GpuiActivity): View =
		views(activity.findViewById(android.R.id.content)).single { it.accessibilityPaneTitle?.toString() == "Sheet" }

	private fun text(scenario: ActivityScenario<GpuiActivity>, text: String): Text =
		texts(scenario) { texts -> texts.any { it.text == text } }.first { it.text == text }

	/** A finger that comes down at ([x], [y]) on the screen and moves up and down it, sent through Android as a finger's events are. */
	private class Finger(private val x: Float, y: Float) {
		constructor(text: Text) : this(text.bounds.exactCenterX(), text.bounds.exactCenterY())

		private val down = SystemClock.uptimeMillis()

		var y = y
			private set

		init {
			send(MotionEvent.ACTION_DOWN)
		}

		/**
		 * Moves the finger [dy] pixels. Android resamples the moves of a finger that come less than 20 ms apart to the time
		 * of the frame they are drawn in, which can put the finger past where it is, so this comes 25 ms after the event
		 * before.
		 */
		fun moveBy(dy: Float) {
			y += dy
			SystemClock.sleep(25)
			send(MotionEvent.ACTION_MOVE)
		}

		/** Holds still for long enough that Android sees the finger stopped, so that it lifts with no speed. */
		fun rest() {
			SystemClock.sleep(150)
			send(MotionEvent.ACTION_MOVE)
		}

		fun lift() = send(MotionEvent.ACTION_UP)

		/**
		 * Moves [dy] pixels at [dpPerSecond] and lifts still moving, as a finger that lets go slowly does: in moves 25 ms
		 * apart in the events' times, which Android neither resamples nor takes for a finger that stopped, each sent once
		 * its time has come.
		 */
		fun drift(dy: Float, dpPerSecond: Float) {
			val steps = (abs(dy) / (dpPerSecond * DP * DRIFT_STEP / 1000)).roundToInt()
			var time = SystemClock.uptimeMillis()
			fun next(action: Int) {
				time += DRIFT_STEP
				SystemClock.sleep(maxOf(0L, time - SystemClock.uptimeMillis()))
				send(action, time)
			}
			repeat(steps) {
				y += dy / steps
				next(MotionEvent.ACTION_MOVE)
			}
			next(MotionEvent.ACTION_UP)
		}

		/**
		 * Moves [dy] pixels [steps] times and lifts, as a fling does: sixteen milliseconds apart in the events' times,
		 * however long Android takes to deliver them, which can be long enough that it would see the finger stop.
		 */
		fun fling(dy: Float, steps: Int) {
			var time = SystemClock.uptimeMillis()
			repeat(steps) {
				y += dy
				time += 16
				send(MotionEvent.ACTION_MOVE, time)
			}
			send(MotionEvent.ACTION_UP, time + 16)
		}

		private fun send(action: Int, time: Long = SystemClock.uptimeMillis()) {
			val event = MotionEvent.obtain(down, time, action, x, y, 0)
			event.source = InputDevice.SOURCE_TOUCHSCREEN
			InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
			event.recycle()
		}
	}

	private companion object {
		/** What accessibility services are told the drag handle is. */
		const val HANDLE = "Drag handle"

		/**
		 * How far in pixels a sheet that a list moves can be from where the finger puts it: the 1.5 that the list's nested
		 * scrolls can be off by, as DragTest allows, and a pixel for reading two places on the screen, each rounded.
		 */
		const val NESTED = 2.5f

		/** How far apart in time, in milliseconds, the moves of a [Finger.drift] are. */
		const val DRIFT_STEP = 25L

		/** Further than Android's touch slop, in pixels. */
		val SLOP = ViewConfiguration.get(InstrumentationRegistry.getInstrumentation().targetContext).scaledTouchSlop * 1.5f

		/** How many pixels a dp is on the screen the tests run on. */
		val DP = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
	}
}
