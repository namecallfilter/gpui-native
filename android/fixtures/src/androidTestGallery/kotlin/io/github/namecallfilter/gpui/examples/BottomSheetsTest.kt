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

	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Bottom sheets")
			texts(scenario) { texts -> texts.any { it.text == "Closed by: nothing yet" } }
			check(scenario)
		}
	}

	private fun open(scenario: ActivityScenario<GpuiActivity>, button: String, rest: (String) -> Unit) {
		tap(text(scenario, button))
		rest("$button shows a sheet")
	}

	private fun tapAbove(scenario: ActivityScenario<GpuiActivity>) {
		val (x, y) = onActivity(scenario) { activity -> onScreen(checkNotNull(handleView(activity))).let { it.centerX() to it.top / 2 } }
		tap(x, y)
	}

	private fun closed(scenario: ActivityScenario<GpuiActivity>, by: String) {
		texts(scenario, { handleView(it) == null }) { texts -> texts.any { it.text == "Closed by: $by" } }
	}

	private fun awaitPartiallyExpanded(what: String) =
		awaitRest(what, expandable = true) { activity ->
			val content = activity.findViewById<View>(android.R.id.content)
			onScreen(content).bottom - content.height / 2f
		}

	private fun awaitExpanded(what: String) =
		awaitRest(what, expandable = false) { activity ->
			onScreen(activity.findViewById(android.R.id.content)).bottom - pane(activity).height.toFloat()
		}

	// Drag is declared only once the sheet is shown; uses now() while the sheet animates.
	private fun awaitRest(what: String, expandable: Boolean, top: (GpuiActivity) -> Float) =
		await(what) {
			now { activity ->
				val handle = handleView(activity) ?: return@now false
				val offered = AccessibilityAction.ACTION_EXPAND in handle.createAccessibilityNodeInfo().actionList
				abs(onScreen(handle).top - top(activity)) <= 1.5f && offered == expandable
			}
		}

	private fun top(scenario: ActivityScenario<GpuiActivity>): Float =
		onActivity(scenario) { activity -> onScreen(checkNotNull(handleView(activity)) { "no sheet is shown" }).top.toFloat() }

	private fun firstItem(activity: GpuiActivity): Float =
		(onScreen(element(activity, "Item 1")).top - onScreen(checkNotNull(handleView(activity))).top).toFloat()

	private fun handle(scenario: ActivityScenario<GpuiActivity>): Text =
		onActivity(scenario) { activity -> Text("", onScreen(checkNotNull(handleView(activity)) { "no sheet is shown" })) }

	private fun handleView(activity: GpuiActivity): View? {
		val found = ArrayList<View>()
		activity.findViewById<View>(android.R.id.content).findViewsWithText(found, HANDLE, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
		return found.firstOrNull { it.contentDescription?.toString() == HANDLE }
	}

	private fun pane(activity: GpuiActivity): View =
		views(activity.findViewById(android.R.id.content)).single { it.accessibilityPaneTitle?.toString() == "Bottom Sheet" }

	private fun text(scenario: ActivityScenario<GpuiActivity>, text: String): Text =
		texts(scenario) { texts -> texts.any { it.text == text } }.first { it.text == text }

	private class Finger(private val x: Float, y: Float) {
		constructor(text: Text) : this(text.bounds.exactCenterX(), text.bounds.exactCenterY())

		private val down = SystemClock.uptimeMillis()

		var y = y
			private set

		init {
			send(MotionEvent.ACTION_DOWN)
		}

		// Moves are spaced 25 ms apart to stay above Android's 20 ms touch-resampling window.
		fun moveBy(dy: Float) {
			y += dy
			SystemClock.sleep(25)
			send(MotionEvent.ACTION_MOVE)
		}

		fun rest() {
			SystemClock.sleep(150)
			send(MotionEvent.ACTION_MOVE)
		}

		fun lift() = send(MotionEvent.ACTION_UP)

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

		// Synthetic 16 ms timestamps preserve fling velocity even if event dispatch stalls on a slow device.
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
			inject(event)
			event.recycle()
		}
	}

	private companion object {
		const val HANDLE = "Drag handle"

		// 1.5 px nested-scroll tolerance (as in DragTest) + 1 px for screen-coordinate rounding.
		const val NESTED = 2.5f

		const val DRIFT_STEP = 25L

		val SLOP = ViewConfiguration.get(InstrumentationRegistry.getInstrumentation().targetContext).scaledTouchSlop * 1.5f

		val DP = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
	}
}
