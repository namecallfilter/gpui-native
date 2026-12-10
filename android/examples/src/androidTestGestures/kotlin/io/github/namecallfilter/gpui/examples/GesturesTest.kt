package io.github.namecallfilter.gpui.examples

import android.content.res.Resources
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android makes the clicks and long presses on the cards, and the host tells a double tap from two clicks and moves the
 * puck with the finger. The app outlives the activities of earlier tests, so each test clears the line of gestures, which
 * puts the puck back, and scrolls the page back before it starts.
 */
@RunWith(AndroidJUnit4::class)
class GesturesTest {
	@Test
	fun aTapIsAClickOnceNoSecondTapFollowsIt() {
		show { scenario, photo, _ ->
			tap(photo)
			val lifted = SystemClock.uptimeMillis()
			made(scenario, "Photo opened")
			val waited = SystemClock.uptimeMillis() - lifted
			assertTrue("the click was told $waited ms after the tap", waited >= ViewConfiguration.getDoubleTapTimeout() / 2)
		}
	}

	@Test
	fun twoTapsAreADoubleTapAndNoClick() {
		show { scenario, photo, _ ->
			doubleTap(photo)
			madeAndNoMore(scenario, "Photo liked")
		}
	}

	@Test
	fun aThirdTapIsAClickAfterTheDoubleTap() {
		show { scenario, photo, _ ->
			doubleTap(photo)
			SystemClock.sleep(BETWEEN_TAPS)
			tap(photo)
			madeAndNoMore(scenario, "Photo liked, Photo opened")
		}
	}

	@Test
	fun aTapOnAnotherCardFollowsTheClickThatWaited() {
		show { scenario, photo, note ->
			tap(photo)
			SystemClock.sleep(BETWEEN_TAPS)
			tap(note)
			madeAndNoMore(scenario, "Photo opened, Note opened")
		}
	}

	@Test
	fun aLongPressIsToldWhileTheFingerIsDownAndMakesNoClick() {
		show { scenario, photo, _ ->
			val down = SystemClock.uptimeMillis()
			touch(photo, MotionEvent.ACTION_DOWN, down)
			made(scenario, "Photo held by Touch")
			touch(photo, MotionEvent.ACTION_UP, down)
			madeAndNoMore(scenario, "Photo held by Touch")
		}
	}

	@Test
	fun aLongPressIsWhereItsFingerIsWhileAnotherFingerIsDownElsewhere() {
		show { scenario, photo, note ->
			val down = SystemClock.uptimeMillis()
			fingers(MotionEvent.ACTION_DOWN, down, 0 to photo)
			fingers(second(MotionEvent.ACTION_POINTER_DOWN), down, 0 to photo, 1 to note)
			val (held) = made(scenario, "Photo held by Touch")
			fingers(second(MotionEvent.ACTION_POINTER_UP), down, 0 to photo, 1 to note)
			fingers(MotionEvent.ACTION_UP, down, 0 to photo)
			assertAt(scenario, photo, held.text)
		}
	}

	@Test
	fun aWindowFromRightToLeftTellsWhereAGestureWasFromItsRight() {
		show { scenario, photo, _ ->
			onActivity(scenario) { app(it).layoutDirection = View.LAYOUT_DIRECTION_RTL }
			await("the app to be shown from right to left") {
				onActivity(scenario) { describedOrNull(it, "Photo")?.layoutDirection == View.LAYOUT_DIRECTION_RTL }
			}
			// The middle of the card is as far from either side.
			val left = photo.copy(bounds = Rect(photo.bounds).apply { right = left + width() / 4 })

			doubleTap(left)
			assertAt(scenario, left, made(scenario, "Photo liked")[0].text)

			val down = SystemClock.uptimeMillis()
			touch(left, MotionEvent.ACTION_DOWN, down)
			val (held) = made(scenario, "Photo liked, Photo held by Touch")
			touch(left, MotionEvent.ACTION_UP, down)
			assertAt(scenario, left, held.text)
		}
	}

	@Test
	fun aTapAndThenALongPressAreAClickAndALongPress() {
		show { scenario, photo, _ ->
			tap(photo)
			SystemClock.sleep(BETWEEN_TAPS)
			val down = SystemClock.uptimeMillis()
			touch(photo, MotionEvent.ACTION_DOWN, down)
			made(scenario, "Photo opened, Photo held by Touch")
			touch(photo, MotionEvent.ACTION_UP, down)
			madeAndNoMore(scenario, "Photo opened, Photo held by Touch")
		}
	}

	@Test
	fun aFingerThatScrollsThePageAfterATapLeavesTheTapAClick() {
		show { scenario, photo, note ->
			tap(photo)
			SystemClock.sleep(BETWEEN_TAPS)
			val down = SystemClock.uptimeMillis()
			touch(photo, MotionEvent.ACTION_DOWN, down)
			repeat(10) { step -> touch(up(photo, (step + 1) * 10), MotionEvent.ACTION_MOVE, down) }
			touch(up(photo, 100), MotionEvent.ACTION_UP, down)
			madeAndNoMore(scenario, "Photo opened")
			val scrolled = made(scenario, "Photo opened").first { it.text == "Note" }
			assertTrue("the page did not scroll: $scrolled was $note", scrolled.bounds.top < note.bounds.top)
		}
	}

	@Test
	fun aKeyClicksAtOnceAndMakesALongPressWhileItIsHeld() {
		show { scenario, _, _ ->
			leaveTouchMode(scenario)
			onActivity(scenario) { activity ->
				described(activity, "Photo").requestFocus()
				press(activity, KeyEvent.KEYCODE_ENTER)
				press(activity, KeyEvent.KEYCODE_ENTER)
			}
			made(scenario, "Photo opened, Photo opened")
			val down = SystemClock.uptimeMillis()
			onActivity(scenario) { it.dispatchKeyEvent(KeyEvent(down, down, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER, 0)) }
			made(scenario, "Photo opened, Photo opened, Photo held by Keyboard")
			onActivity(scenario) {
				it.dispatchKeyEvent(KeyEvent(down, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER, 0))
			}
			madeAndNoMore(scenario, "Photo opened, Photo opened, Photo held by Keyboard")
		}
	}

	@Test
	fun anAccessibilityServiceClicksAndMakesALongPress() {
		show { scenario, _, _ ->
			onActivity(scenario) { activity ->
				val photo = described(activity, "Photo")
				assertTrue(photo.createAccessibilityNodeInfo().isLongClickable)
				click(photo, "Photo")
				click(photo, "Photo")
				assertTrue(photo.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null))
				assertTrue(!described(activity, "Note").createAccessibilityNodeInfo().isLongClickable)
			}
			madeAndNoMore(scenario, "Photo opened, Photo opened, Photo held by Accessibility")
		}
	}

	@Test
	fun aFingerMovesThePuckBothWaysAtOnceAndDoesNotScrollThePage() {
		show { scenario, _, _ ->
			val before = puck(scenario)
			val finger = Finger(before.centerX(), before.centerY())
			// Straight down is the way the page scrolls.
			finger.moveBy(0f, SLOP)
			val taken = puck(scenario)
			for (step in 1..5) {
				finger.moveBy(20f * DP, 10f * DP)
				val now = puck(scenario)
				assertEquals("across at step $step", step * 20f * DP, now.left - taken.left, 1f)
				assertEquals("down at step $step", step * 10f * DP, now.top - taken.top, 1f)
			}
			assertEquals(0, onActivity(scenario) { page(it).scrollY })
			finger.rest()
			finger.lift()
			// It was nearer to the side it came from, and settles only across.
			val down = ((puck(scenario).top - field(scenario).top) / DP).roundToInt()
			assertEnded(scenario, "Puck across to 0", "Puck down to $down")
		}
	}

	@Test
	fun aFlingTakesThePuckToTheSideAndLeavesItAsFarDownAsTheFingerDid() {
		show { scenario, _, _ ->
			val before = puck(scenario)
			Finger(before.centerX(), before.centerY()).fling(8f * DP, 4f * DP, 8)
			val down = await(scenario, "Puck down to ")
			assertTrue("the puck was left $down dp down", down in 8..32)
			assertEnded(scenario, "Puck across to 240", "Puck down to $down")
			val (puck, field) = puck(scenario) to field(scenario)
			assertEquals(field.right, puck.right, 1f)
			assertEquals(down * DP, puck.top - field.top, DP)
		}
	}

	@Test
	fun aTapOnTheFieldPutsThePuckThereBothWays() {
		show { scenario, _, _ ->
			val field = field(scenario)
			tap((field.left + 120 * DP).roundToInt(), (field.top + 80 * DP).roundToInt())
			assertEnded(scenario, "Puck across to 120", "Puck down to 80")
			val puck = puck(scenario)
			assertEquals(120 * DP, puck.left - field.left, DP)
			assertEquals(80 * DP, puck.top - field.top, DP)
		}
	}

	@Test
	fun aValueThatTheAppTakesOverLeavesTheOtherWithTheFinger() {
		show { scenario, _, _ ->
			val field = field(scenario)
			val before = puck(scenario)
			val finger = Finger(before.centerX(), before.centerY())
			finger.moveBy(SLOP, 0f)
			val taken = puck(scenario)
			finger.moveBy(20 * DP, 20 * DP)
			onActivity(scenario) { click(it, "Center") }
			made(scenario, "Puck stopped across")
			finger.moveBy(20 * DP, 20 * DP)
			val now = puck(scenario)
			assertEquals("the app put it halfway across", 120 * DP, now.left - field.left, 1f)
			assertEquals("the finger moved it on down", 40 * DP, now.top - taken.top, 1f)
			finger.rest()
			finger.lift()
			madeAndNoMore(scenario, "Puck stopped across, Puck down to ${((now.top - field.top) / DP).roundToInt()}")
		}
	}

	/** Runs [test] with the texts of the two cards, once no gesture is shown. */
	private fun show(test: (ActivityScenario<GpuiActivity>, Text, Text) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val line = texts(scenario) { it.isNotEmpty() }[0].text
			onActivity(scenario) {
				click(it, line)
				page(it).scrollTo(0, 0)
			}
			val (_, photo, note) = texts(scenario) { it.size == 5 && it[0].text == "No gesture yet" }
			await("the puck to be at its corner") { puck(scenario).left == field(scenario).left }
			test(scenario, photo, note)
		}
	}

	/** Checks that the last gesture that [line] names was in the middle of [text], from the edge that the window starts at. */
	private fun assertAt(scenario: ActivityScenario<GpuiActivity>, text: Text, line: String) {
		val (x, y) = AT.findAll(line).last().destructured
		val (app, rtl, density) = onActivity(scenario) { activity ->
			val app = app(activity)
			val (left, top) = IntArray(2).also(app::getLocationOnScreen)
			Triple(
				Rect(left, top, left + app.width, top + app.height),
				app.layoutDirection == View.LAYOUT_DIRECTION_RTL,
				activity.resources.displayMetrics.density,
			)
		}
		val across = if (rtl) app.right - text.bounds.exactCenterX() else text.bounds.exactCenterX() - app.left
		assertEquals(across / density, x.toFloat(), 1f)
		assertEquals((text.bounds.exactCenterY() - app.top) / density, y.toFloat(), 1f)
	}

	/** The view that shows the app. */
	private fun app(activity: GpuiActivity): View = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)

	/** The view of the page that the cards scroll in. */
	private fun page(activity: GpuiActivity): NestedScrollView =
		generateSequence(described(activity, "Note").parent) { it.parent }.firstNotNullOf { it as? NestedScrollView }

	/** Where the puck is drawn on the screen. */
	private fun puck(scenario: ActivityScenario<GpuiActivity>): RectF = drawn(scenario, "Puck")

	/** Where the puck's field is drawn on the screen. */
	private fun field(scenario: ActivityScenario<GpuiActivity>): RectF = drawn(scenario, "Field")

	/** Where the element labelled [label] is drawn on the screen, to a part of a pixel. */
	private fun drawn(scenario: ActivityScenario<GpuiActivity>, label: String): RectF = onActivity(scenario) { activity ->
		val view = described(activity, label)
		val toScreen = Matrix()
		view.transformMatrixToGlobal(toScreen)
		RectF(0f, 0f, view.width.toFloat(), view.height.toFloat()).also(toScreen::mapRect)
	}

	/** Waits until the line names [ends], in either order, and nothing else. */
	private fun assertEnded(scenario: ActivityScenario<GpuiActivity>, vararg ends: String) {
		val expected = ends.sorted()
		texts(scenario) { it.isNotEmpty() && it[0].text.split(", ").sorted() == expected }
	}

	/** The number that the line gives after [what], once it names it. */
	private fun await(scenario: ActivityScenario<GpuiActivity>, what: String): Int {
		val number = Regex("${Regex.escape(what)}(\\d+)")
		val (line) = texts(scenario) { it.isNotEmpty() && number.containsMatchIn(it[0].text) }
		return number.find(line.text)!!.groupValues[1].toInt()
	}

	private fun doubleTap(text: Text) {
		tap(text)
		SystemClock.sleep(BETWEEN_TAPS)
		tap(text)
	}

	/** A point [dp] above the middle of [text]. */
	private fun up(text: Text, dp: Int): Text {
		val px = (dp * DP).toInt()
		return text.copy(bounds = Rect(text.bounds).apply { offset(0, -px) })
	}

	/** The texts on screen, once the line says that [gestures] were made, wherever each was. */
	private fun made(scenario: ActivityScenario<GpuiActivity>, gestures: String): List<Text> =
		texts(scenario) { it.isNotEmpty() && it[0].text.replace(AT, "") == gestures }

	/** Waits until the line says that [gestures] were made, and checks that no other is told late. */
	private fun madeAndNoMore(scenario: ActivityScenario<GpuiActivity>, gestures: String) {
		made(scenario, gestures)
		SystemClock.sleep(2L * ViewConfiguration.getDoubleTapTimeout())
		assertEquals(gestures, texts(scenario) { it.isNotEmpty() }[0].text.replace(AT, ""))
	}
}

/** A finger that comes down at ([x], [y]) on the screen. */
private class Finger(private var x: Float, private var y: Float) {
	private val down = SystemClock.uptimeMillis()

	init {
		send(MotionEvent.ACTION_DOWN, down)
	}

	/**
	 * Moves by ([dx], [dy]). Android resamples the moves of a finger that come less than 20 ms apart to the time of the
	 * frame they are in, which puts the finger past where it is, so this waits before it moves.
	 */
	fun moveBy(dx: Float, dy: Float) {
		SystemClock.sleep(25)
		move(dx, dy, SystemClock.uptimeMillis())
	}

	private fun move(dx: Float, dy: Float, time: Long) {
		x += dx
		y += dy
		send(MotionEvent.ACTION_MOVE, time)
	}

	/**
	 * Moves by ([dx], [dy]) [steps] times and lifts still moving: sixteen milliseconds apart in the events' times, however
	 * long Android takes to deliver them.
	 */
	fun fling(dx: Float, dy: Float, steps: Int) {
		val start = SystemClock.uptimeMillis()
		repeat(steps) { move(dx, dy, start + 16L * it) }
		send(MotionEvent.ACTION_UP, start + 16L * steps)
	}

	/** Holds still for long enough that Android sees the finger stopped. */
	fun rest() {
		SystemClock.sleep(150)
		moveBy(0f, 0f)
	}

	fun lift() = send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis())

	private fun send(action: Int, time: Long) {
		val event = MotionEvent.obtain(down, time, action, x, y, 0)
		event.source = InputDevice.SOURCE_TOUCHSCREEN
		inject(event)
		event.recycle()
	}
}

/** A dp in pixels. */
private val DP = Resources.getSystem().displayMetrics.density

/** Further than Android's touch slop, in pixels. */
private val SLOP = ViewConfiguration.get(InstrumentationRegistry.getInstrumentation().targetContext).scaledTouchSlop * 1.5f

/** What the line says of where a gesture was, in dp. */
private val AT = Regex(" at (\\d+) (\\d+)")

/** How long after one tap the next comes, in ms, which is longer than a touch bounces and shorter than a double tap waits. */
private const val BETWEEN_TAPS = 60L
