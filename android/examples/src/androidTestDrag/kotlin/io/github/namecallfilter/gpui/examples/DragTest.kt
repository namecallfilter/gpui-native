package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The host moves the sheet, the note, the level slider and each row with the finger that drags it, measured on the
 * screen, puts the volume slider where the finger is, and settles each where the app hears it ended. The app outlives
 * the activities of earlier tests, so each test resets the screen before it starts. The finger moves in dp, as the
 * screen is laid out, since the emulator that CI runs has another density.
 */
@RunWith(AndroidJUnit4::class)
class DragTest {
	/** The system's animator duration scale before the test, which it puts back after. */
	private lateinit var scale: String

	@Before
	fun rememberAnimations() {
		scale = shell("settings get global animator_duration_scale").trim()
	}

	@After
	fun restoreAnimations() {
		shell(if (scale == "null") "settings delete global animator_duration_scale" else "settings put global animator_duration_scale $scale")
	}

	@Test
	fun theSheetFollowsTheFingerOneToOneWhileTheAppThreadIsBlocked() {
		show { scenario ->
			val ends = ends(scenario)
			val handle = text(scenario, "Sheet")
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Block") }
			// The app takes the click, and then sleeps for three seconds.
			SystemClock.sleep(300)

			val finger = Finger(handle)
			// The sheet moves once the finger has moved past touch slop, and from there as far as the finger does, though
			// the sheet moves under it.
			finger.moveBy(0f, -SLOP)
			val start = sheetY(scenario)
			val from = finger.y
			repeat(6) {
				finger.moveBy(0f, -24f * DP)
				assertEquals("the sheet is as far up as the finger", start - (from - finger.y), sheetY(scenario), 0.5f)
			}
			assertTrue("the sheet followed while the app thread was blocked", SystemClock.uptimeMillis() - clicked < 3_000)
			finger.rest()
			finger.lift()

			// The finger left the sheet more than half open.
			awaitEnded(scenario, ends + 1, "Sheet settled on 1 at 1.00")
			until(scenario, "the sheet is open") { sheetY(it) == 0f }
		}
	}

	@Test
	fun aSheetLetGoWithNoFlingSettlesOnTheNearestSnapPoint() {
		show { scenario ->
			val ends = ends(scenario)
			val finger = Finger(text(scenario, "Sheet"))
			finger.moveBy(0f, -SLOP)
			finger.moveBy(0f, -80f * DP)
			finger.rest()
			finger.lift()
			awaitEnded(scenario, ends + 1, "Sheet settled on 0 at 0.00")
			until(scenario, "the sheet is closed") { sheetY(it) == closed(it) }
		}
	}

	@Test
	fun aFlungSheetSettlesOnTheNextSnapPointOnTheFramesAfterTheLift() {
		animations(on = true)
		show { scenario ->
			val ends = ends(scenario)
			val handle = text(scenario, "Sheet")
			// The finger leaves the sheet nearer closed than open, moving up fast. Its events go straight to the activity,
			// which reads the sheet as the finger lifts: a settle with animations off jumps then, and this one waits for
			// the next frame, which the emulator can draw so late that the settle is over by then.
			val letGo = onActivity(scenario) { activity ->
				val down = SystemClock.uptimeMillis()
				val at = Point(handle.bounds.exactCenterX(), handle.bounds.exactCenterY())
				activity.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, down, down, 0 to at))
				for (step in 1..4) {
					at.y -= if (step == 1) SLOP else 16f * DP
					activity.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, down, down + step * 16L, 0 to at))
				}
				activity.dispatchTouchEvent(event(MotionEvent.ACTION_UP, down, down + 5 * 16L, 0 to at))
				sheetY(activity)
			}
			val closed = onActivity(scenario, ::closed)
			assertEquals("the sheet is where the finger left it until a frame moves it", closed - 48f * DP, letGo, 0.5f)

			awaitEnded(scenario, ends + 1, "Sheet settled on 1 at 1.00")
			assertEquals("the sheet is open", 0f, sheetY(scenario))
		}
	}

	@Test
	fun aCommandEndsADragOfTheSheetWhichStaysWhereTheCommandPutsIt() {
		show { scenario ->
			val ends = ends(scenario)
			val finger = Finger(text(scenario, "Sheet"))
			finger.moveBy(0f, -SLOP)
			finger.moveBy(0f, -80f * DP)
			onActivity(scenario) { click(it, "Open") }

			val prefix = "Ended ${ends + 1}: Sheet cancelled at "
			val line = texts(scenario) { texts -> texts.any { it.text.startsWith(prefix) } }.first { it.text.startsWith(prefix) }
			val at = line.text.removePrefix(prefix).toFloat()
			assertEquals("the command ended the drag where the finger had moved the sheet", 80f * DP / travel(scenario), at, 0.01f)
			until(scenario, "the command opened the sheet") { sheetY(it) == 0f }

			finger.moveBy(0f, 40f * DP)
			finger.lift()
			SystemClock.sleep(300)
			assertEquals("the finger moves the sheet no more", 0f, sheetY(scenario))
			assertEquals("and its lift ends no drag", ends + 1, ends(scenario))
		}
	}

	@Test
	fun aSecondFingerNeitherMovesNorEndsTheDrag() {
		show { scenario ->
			val ends = ends(scenario)
			val handle = text(scenario, "Sheet")
			val down = SystemClock.uptimeMillis()
			val first = Point(handle.bounds.exactCenterX(), handle.bounds.exactCenterY())
			val other = Point(first.x - 80f * DP, first.y - 230f * DP)
			send(MotionEvent.ACTION_DOWN, down, 0 to first)
			first.y -= SLOP + 40f * DP
			send(MotionEvent.ACTION_MOVE, down, 0 to first)
			val held = sheetY(scenario)

			send(second(MotionEvent.ACTION_POINTER_DOWN), down, 0 to first, 1 to other)
			other.y += 115f * DP
			send(MotionEvent.ACTION_MOVE, down, 0 to first, 1 to other)
			send(second(MotionEvent.ACTION_POINTER_UP), down, 0 to first, 1 to other)
			assertEquals("the second finger does not move the sheet", held, sheetY(scenario))
			SystemClock.sleep(300)
			assertEquals("its lift ends no drag", ends, ends(scenario))

			first.y -= 40f * DP
			send(MotionEvent.ACTION_MOVE, down, 0 to first)
			assertEquals("the first finger still moves the sheet", held - 40f * DP, sheetY(scenario), 0.5f)
			send(MotionEvent.ACTION_UP, down, 0 to first)
			awaitEnded(scenario, ends + 1, "Sheet settled on 0 at 0.00")
		}
	}

	@Test
	fun theLevelSliderHasNoSnapPointsSoItStaysWhereItIsFlungAndTheAppHearsAtOnce() {
		animations(on = true)
		show { scenario ->
			open(scenario)
			val ends = ends(scenario)
			val track = bounds(scenario) { level(it).parent as View }
			val finger = Finger(track.left + 10f, track.exactCenterY())
			finger.moveBy(SLOP, 0f)
			finger.moveBy(track.width() / 4f, 0f)
			assertEquals("the note stays put", 0f, onActivity(scenario) { element(it, "Note").translationX })
			finger.fling(track.width() / 8f, 0f, 2)
			val letGo = onActivity(scenario) { level(it).translationX }
			assertTrue("the slider is about half full: $letGo of ${track.width()}", letGo < -track.width() / 4f && letGo > -track.width() * 3f / 4f)

			val drawn = ArrayList<Float>()
			repeat(20) {
				SystemClock.sleep(16)
				drawn += onActivity(scenario) { level(it).translationX }
			}
			assertTrue("the slider stays where the finger left it, at $letGo: $drawn", drawn.all { it == letGo })
			awaitEnded(scenario, ends + 1, "Level settled at ${"%.2f".format(1f + letGo / track.width())}")
			assertEquals("the note stays put", 0f, onActivity(scenario) { element(it, "Note").translationX })
			assertEquals("the sheet stays open", 0f, sheetY(scenario))
		}
	}

	@Test
	fun theNoteAndTheLevelSliderTakeAMoveSidewaysAndTheSheetOneUpOrDown() {
		show { scenario ->
			open(scenario)
			val ends = ends(scenario)

			val note = Finger(text(scenario, "Note"))
			note.moveBy(SLOP, 0f)
			note.moveBy(100f, 0f)
			assertEquals("the note moves with the finger", 100f, onActivity(scenario) { element(it, "Note").translationX }, 0.5f)
			assertEquals("the sheet stays open", 0f, sheetY(scenario))
			note.rest()
			note.lift()
			awaitEnded(scenario, ends + 1, "Note settled on 0 at 0.00")

			for ((what, at) in listOf("the note" to text(scenario, "Note").bounds, "the slider" to bounds(scenario) { level(it).parent as View })) {
				val finger = Finger(at.exactCenterX(), at.exactCenterY())
				finger.moveBy(0f, SLOP)
				finger.moveBy(0f, 100f)
				assertEquals("a move down on $what moves the sheet", 100f, sheetY(scenario), 0.5f)
				assertEquals("and not the note", 0f, onActivity(scenario) { element(it, "Note").translationX })
				finger.rest()
				finger.lift()
				until(scenario, "the sheet is open again") { sheetY(it) == 0f }
			}
		}
	}

	@Test
	fun aRowFollowsTheFingerWhileTheAppThreadIsBlockedAndOneSwipedPastHalfwayIsDismissedWithNoClick() {
		show { scenario ->
			val ends = ends(scenario)
			val row = text(scenario, "Row 2")
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Block") }
			SystemClock.sleep(300)

			val finger = Finger(row)
			finger.moveBy(SLOP, 0f)
			val width = onActivity(scenario) { element(it, "Row 2").width.toFloat() }
			repeat(6) {
				finger.moveBy(width / 10f, 0f)
				val moved = (it + 1) * width / 10f
				assertEquals("the row moves with the finger", moved, onActivity(scenario) { element(it, "Row 2").translationX }, 0.5f)
			}
			assertTrue("the row followed while the app thread was blocked", SystemClock.uptimeMillis() - clicked < 3_000)
			finger.rest()
			finger.lift()

			awaitEnded(scenario, ends + 1, "Row 2 settled on 2 at 1.00")
			texts(scenario) { texts -> texts.none { it.text == "Row 2" } }
			assertEquals("the swipe made no click", "Clicked: nothing", line(scenario, "Clicked: "))

			tap(text(scenario, "Row 3"))
			texts(scenario) { texts -> texts.any { it.text == "Clicked: Row 3" } }
		}
	}

	@Test
	fun aRowThatStopsDraggingTheValueTheFingerHoldsLetsItGo() {
		show { scenario ->
			val ends = ends(scenario)
			val finger = Finger(text(scenario, "Row 2"))
			finger.moveBy(SLOP, 0f)
			finger.moveBy(100f, 0f)
			assertEquals("the row moves with the finger", 100f, onActivity(scenario) { element(it, "Row 2").translationX }, 0.5f)

			// "Reset" gives each row a new value, which the app drops the old one for.
			onActivity(scenario) { click(it, "Reset") }
			until(scenario, "Row 2 is back in place") { element(it, "Row 2").translationX == 0f }
			finger.moveBy(100f, 0f)
			finger.lift()
			SystemClock.sleep(300)
			assertEquals("the finger moves the row no more", 0f, onActivity(scenario) { element(it, "Row 2").translationX })
			assertEquals("the app hears no end of the value it dropped", ends, ends(scenario))
			assertEquals("the swipe made no click", "Clicked: nothing", line(scenario, "Clicked: "))
		}
	}

	@Test
	fun aHostThatGoesWhileTheSheetIsHeldSettlesItAndTheNextHostShowsItThere() {
		show { scenario ->
			val ends = ends(scenario)
			val finger = Finger(text(scenario, "Sheet"))
			finger.moveBy(0f, -SLOP)
			finger.moveBy(0f, -travel(scenario) * 0.7f)
			// The host lets go of the sheet as it goes, nearer open than closed, and settles it before the app hears it
			// is gone.
			scenario.recreate()
			awaitEnded(scenario, ends + 1, "Sheet settled on 1 at 1.00")
			until(scenario, "the new host shows the sheet open") { sheetY(it) == 0f }
			finger.cancel()
		}
	}

	@Test
	fun aMoveUpOnARowScrollsTheRowsAndNoDragTakesIt() {
		show { scenario ->
			val ends = ends(scenario)
			val finger = Finger(text(scenario, "Row 2"))
			repeat(10) { finger.moveBy(0f, -12f * DP) }
			val scrolled = onActivity(scenario) { activity ->
				generateSequence(element(activity, "Row 2")) { it.parent as? View }.first { it is ScrollView }.scrollY
			}
			assertTrue("the rows scrolled up, by $scrolled", scrolled > 50f * DP)
			// Further across than the finger has moved up, which a drag would take if the rows had not taken the touch.
			finger.moveBy(150f * DP, 0f)
			finger.moveBy(20f * DP, 0f)
			assertEquals("the row stays in place across once the rows took the touch", 0f, onActivity(scenario) { element(it, "Row 2").translationX })
			finger.lift()
			SystemClock.sleep(300)
			assertEquals("no drag ended", ends, ends(scenario))
			assertEquals("the scroll made no click", "Clicked: nothing", line(scenario, "Clicked: "))
		}
	}

	@Test
	fun aSwipeThatWaitsForATapToSettleFlingsFromItsEventTimesAndMakesNoClick() {
		show { scenario ->
			val ends = ends(scenario)
			val tapped = text(scenario, "Row 1")
			val swiped = text(scenario, "Row 2")
			// The swipe comes down as the tap lifts, before the tap's click is reported, so the host's view holds the
			// swipe's events until then and replays them all at once. They are made in the past, sixteen milliseconds
			// apart, so the swipe's speed is in their times alone: it is let go near where it started, flung right.
			onActivity(scenario) { activity ->
				val start = SystemClock.uptimeMillis() - 1_000
				val tap = Point(tapped.bounds.exactCenterX(), tapped.bounds.exactCenterY())
				val at = Point(swiped.bounds.exactCenterX(), swiped.bounds.exactCenterY())
				activity.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, start, start, 0 to tap))
				activity.dispatchTouchEvent(event(MotionEvent.ACTION_UP, start, start + 16, 0 to tap))
				val down = start + 32
				activity.dispatchTouchEvent(event(MotionEvent.ACTION_DOWN, down, down, 0 to at))
				for (step in 1..4) {
					at.x += SLOP
					activity.dispatchTouchEvent(event(MotionEvent.ACTION_MOVE, down, down + step * 16L, 0 to at))
				}
				activity.dispatchTouchEvent(event(MotionEvent.ACTION_UP, down, down + 5 * 16L, 0 to at))
			}

			texts(scenario) { texts -> texts.any { it.text == "Clicked: Row 1" } }
			awaitEnded(scenario, ends + 1, "Row 2 settled on 2 at 1.00")
			assertEquals("the swipe made no click", "Clicked: Row 1", line(scenario, "Clicked: "))
		}
	}

	@Test
	fun aTapOnTheVolumeSliderPutsTheVolumeWhereTheFingerIsAndSettlesItOnTheNearestTenth() {
		show { scenario ->
			val ends = ends(scenario)
			val track = bounds(scenario) { volume(it).parent as View }
			Finger(track.left + track.width() * 0.32f, track.exactCenterY()).lift()
			awaitEnded(scenario, ends + 1, "Volume settled on 3 at 0.30")
			until(scenario, "the slider is three tenths full") { abs(filled(it) - (track.left + track.width() * 0.3f)) < 1f }
			texts(scenario) { texts -> texts.any { it.text == "Volume: 0.30" } }
		}
	}

	@Test
	fun aDragOnTheVolumeSliderPutsItUnderTheFingerAndFollowsItWhileTheAppThreadIsBlocked() {
		show { scenario ->
			val ends = ends(scenario)
			val track = bounds(scenario) { volume(it).parent as View }
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Block") }
			// The app takes the click, and then sleeps for three seconds.
			SystemClock.sleep(300)

			val finger = Finger(track.left + track.width() * 0.22f, track.exactCenterY())
			finger.moveBy(SLOP, 0f)
			assertEquals("once the finger moves past slop, the slider is full as far as the finger", finger.x, onActivity(scenario, ::filled), 1f)
			repeat(3) {
				finger.moveBy(track.width() * 0.15f, 0f)
				assertEquals("the slider is full as far as the finger", finger.x, onActivity(scenario, ::filled), 1f)
			}
			assertTrue("the slider followed while the app thread was blocked", SystemClock.uptimeMillis() - clicked < 3_000)
			finger.rest()
			finger.lift()

			val tenth = ((finger.x - track.left) / track.width() * 10).roundToInt()
			awaitEnded(scenario, ends + 1, "Volume settled on $tenth at ${"%.2f".format(tenth / 10f)}")
		}
	}

	@Test
	fun theAppHearsTheVolumeAsTheFingerMovesIt() {
		show { scenario ->
			val ends = ends(scenario)
			val track = bounds(scenario) { volume(it).parent as View }
			val finger = Finger(track.left + track.width() * 0.1f, track.exactCenterY())
			finger.moveBy(SLOP, 0f)
			repeat(3) {
				finger.moveBy(track.width() * 0.2f, 0f)
				val at = (finger.x - track.left) / track.width()
				texts(scenario) { texts -> texts.any { it.text.startsWith("Volume: ") && abs(it.text.removePrefix("Volume: ").toFloat() - at) < 0.01f } }
			}
			finger.rest()
			finger.lift()
			texts(scenario) { texts -> texts.any { it.text.startsWith("Ended ${ends + 1}: Volume settled on ") } }
		}
	}

	@Test
	fun aVolumeFlungAsTheFingerLiftsSettlesOnTheTenthNearestToWhereItWasLetGo() {
		show { scenario ->
			val ends = ends(scenario)
			val track = bounds(scenario) { volume(it).parent as View }
			val finger = Finger(track.left + track.width() * 0.2f, track.exactCenterY())
			finger.moveBy(SLOP, 0f)
			finger.moveBy(track.left + track.width() * 0.37f - finger.x, 0f)
			// Let go at 0.41, moving right fast enough to fling, which would take a drag that follows movement on to 0.5.
			finger.fling(track.width() * 0.02f, 0f, 2)
			awaitEnded(scenario, ends + 1, "Volume settled on 4 at 0.40")
		}
	}

	@Test
	fun aFingerThatMovesUpOrDownOnTheVolumeSliderAndLiftsWhereItCameDownSetsNothing() {
		show { scenario ->
			val ends = ends(scenario)
			val track = bounds(scenario) { volume(it).parent as View }
			val finger = Finger(track.exactCenterX(), track.exactCenterY())
			finger.moveBy(0f, SLOP)
			finger.moveBy(0f, -SLOP)
			finger.lift()
			SystemClock.sleep(300)
			assertEquals("no drag ended", ends, ends(scenario))
			assertEquals("Volume: 0.00", line(scenario, "Volume: "))
		}
	}

	@Test
	fun aFingerThatLiftsFromTheVolumeSliderAfterASecondCameDownSetsNothing() {
		show { scenario ->
			val ends = ends(scenario)
			val track = bounds(scenario) { volume(it).parent as View }
			val down = SystemClock.uptimeMillis()
			val first = Point(track.exactCenterX(), track.exactCenterY())
			val other = Point(track.exactCenterX(), track.top - 40f * DP)
			send(MotionEvent.ACTION_DOWN, down, 0 to first)
			send(second(MotionEvent.ACTION_POINTER_DOWN), down, 0 to first, 1 to other)
			send(second(MotionEvent.ACTION_POINTER_UP), down, 0 to first, 1 to other)
			send(MotionEvent.ACTION_UP, down, 0 to first)
			SystemClock.sleep(300)
			assertEquals("no drag ended", ends, ends(scenario))
			assertEquals("Volume: 0.00", line(scenario, "Volume: "))
		}
	}

	/** Shows the app's screen, reset, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Reset" } }
			val renders = line(scenario, "Renders: ")
			onActivity(scenario) { click(it, "Reset") }
			// The reset's commands come with the render it asks for. One that came after a drag started would end it.
			texts(scenario) { texts -> texts.none { it.text == renders } && texts.any { it.text == "Clicked: nothing" } && texts.any { it.text == "Row 1" } }
			until(scenario, "the sheet is closed") { sheetY(it) == closed(it) }
			check(scenario)
		}
	}

	/** Opens the sheet with "Open", and waits until it is. */
	private fun open(scenario: ActivityScenario<GpuiActivity>) {
		onActivity(scenario) { click(it, "Open") }
		until(scenario, "the sheet is open") { sheetY(it) == 0f }
		texts(scenario) { texts -> texts.any { it.text == "Note" } }
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, text: String): Text =
		texts(scenario) { texts -> texts.any { it.text == text } }.first { it.text == text }

	private fun line(scenario: ActivityScenario<GpuiActivity>, prefix: String): String = texts(scenario) { true }.first { it.text.startsWith(prefix) }.text

	/** How many drags the app has heard the end of. */
	private fun ends(scenario: ActivityScenario<GpuiActivity>): Int = line(scenario, "Ended ").removePrefix("Ended ").substringBefore(':').toInt()

	/** Waits until the app has heard of [count] drags' ends, the last of which it shows as [ended]. */
	private fun awaitEnded(scenario: ActivityScenario<GpuiActivity>, count: Int, ended: String) {
		texts(scenario) { texts -> texts.any { it.text == "Ended $count: $ended" } }
	}

	/** Where the view of [find] is on the screen. */
	private fun bounds(scenario: ActivityScenario<GpuiActivity>, find: (GpuiActivity) -> View): Rect =
		onActivity(scenario) { Rect().also { bounds -> find(it).getGlobalVisibleRect(bounds) } }

	/** How far down the sheet is drawn from where it is open. */
	private fun sheetY(scenario: ActivityScenario<GpuiActivity>): Float = onActivity(scenario, ::sheetY)

	private fun sheetY(activity: GpuiActivity): Float = (element(activity, "Sheet").parent as View).translationY

	/** How far down the sheet is drawn while it is closed. */
	private fun closed(activity: GpuiActivity): Float = CLOSED * activity.resources.displayMetrics.density

	/** How far the finger moves the sheet from closed to open, in pixels. */
	private fun travel(scenario: ActivityScenario<GpuiActivity>): Float = onActivity(scenario, ::closed)

	/** The part of the level slider that fills it as far as its value. */
	private fun level(activity: GpuiActivity): View = element(activity, "Level")

	/** The part of the volume slider that fills it as far as its value. */
	private fun volume(activity: GpuiActivity): View = element(activity, "Volume")

	/** Where on the screen the volume slider is filled to. */
	private fun filled(activity: GpuiActivity): Float {
		val fill = volume(activity)
		val track = IntArray(2).also { (fill.parent as View).getLocationOnScreen(it) }
		return track[0] + fill.width + fill.translationX
	}

	/** Turns animations [on] or off, and waits until this process sees it. */
	private fun animations(on: Boolean) {
		shell("settings put global animator_duration_scale ${if (on) 1 else 0}")
		awaitAnimators(on)
	}

	/** Waits until [shows] accepts the activity, and fails with [what] if it does not in ten seconds. */
	private fun until(scenario: ActivityScenario<GpuiActivity>, what: String, shows: (GpuiActivity) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario, shows)) {
			check(SystemClock.uptimeMillis() < deadline) { "never shown: $what" }
			SystemClock.sleep(16)
		}
	}

	/** A point on the screen, in pixels. */
	private class Point(var x: Float, var y: Float)

	/** A finger that comes down at ([x], [y]) on the screen, and sends what it does through Android as a finger does. */
	private class Finger(x: Float, y: Float) {
		constructor(text: Text) : this(text.bounds.exactCenterX(), text.bounds.exactCenterY())

		private val at = Point(x, y)
		private val down = SystemClock.uptimeMillis()

		val x get() = at.x
		val y get() = at.y

		init {
			send(MotionEvent.ACTION_DOWN, down, 0 to at)
		}

		fun moveBy(dx: Float, dy: Float) {
			at.x += dx
			at.y += dy
			send(MotionEvent.ACTION_MOVE, down, 0 to at)
		}

		/**
		 * Moves by ([dx], [dy]) [steps] times and lifts, as a fling does: sixteen milliseconds apart in the events'
		 * times, however long Android takes to deliver them, which can be long enough that it would see the finger stop.
		 */
		fun fling(dx: Float, dy: Float, steps: Int) {
			var time = SystemClock.uptimeMillis()
			repeat(steps) {
				at.x += dx
				at.y += dy
				time += 16
				inject(event(MotionEvent.ACTION_MOVE, down, time, 0 to at))
			}
			inject(event(MotionEvent.ACTION_UP, down, time + 16, 0 to at))
		}

		/** Holds still for long enough that Android sees the finger stopped, so that it lifts with no speed. */
		fun rest() {
			SystemClock.sleep(150)
			send(MotionEvent.ACTION_MOVE, down, 0 to at)
		}

		fun lift() = send(MotionEvent.ACTION_UP, down, 0 to at)

		fun cancel() = send(MotionEvent.ACTION_CANCEL, down, 0 to at)
	}

	private companion object {
		/** Further than Android's touch slop, in pixels. */
		val SLOP = ViewConfiguration.get(InstrumentationRegistry.getInstrumentation().targetContext).scaledTouchSlop * 1.5f

		/** How many pixels a dp is on the screen the tests run on. */
		val DP = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

		/** How far down the sheet is drawn while it is closed, in dp. */
		const val CLOSED = 256f

		/**
		 * Sends the event of a touch that went down at [downTime] in which a finger does [action] now, as [event] makes
		 * it. Android resamples the moves of a finger that come less than 20 ms apart to the time of the frame they are
		 * drawn in, which can put the finger past where it is, so this comes 25 ms after the event before.
		 */
		fun send(action: Int, downTime: Long, vararg fingers: Pair<Int, Point>) {
			SystemClock.sleep(25)
			inject(event(action, downTime, SystemClock.uptimeMillis(), *fingers))
		}

		/** Sends [event] through Android, as the screen does a finger's. */
		fun inject(event: MotionEvent) {
			InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
			event.recycle()
		}

		/**
		 * The event at [eventTime] of a touch that went down at [downTime] in which a finger does [action]. Each of
		 * [fingers] is the id of a finger that is down and where it is on the screen.
		 */
		fun event(action: Int, downTime: Long, eventTime: Long, vararg fingers: Pair<Int, Point>): MotionEvent {
			val properties = Array(fingers.size) { index ->
				MotionEvent.PointerProperties().also {
					it.id = fingers[index].first
					it.toolType = MotionEvent.TOOL_TYPE_FINGER
				}
			}
			val coords = Array(fingers.size) { index ->
				MotionEvent.PointerCoords().also {
					it.x = fingers[index].second.x
					it.y = fingers[index].second.y
					it.pressure = 1f
					it.size = 1f
				}
			}
			return MotionEvent.obtain(downTime, eventTime, action, fingers.size, properties, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
		}
	}
}
