package io.github.namecallfilter.gpui.examples

import android.animation.ValueAnimator
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.Printer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The scrim, the panel and the bar follow the one value that the buttons set and animate, the spinner turns on a looping
 * value, and the squeezed box follows the value that two buttons press. The app outlives the activities of earlier
 * tests, so each test closes the panel and stops the spinner before it starts.
 */
@RunWith(AndroidJUnit4::class)
class ValuesTest {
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
	fun aSlideMovesThePanelOnFramesWhileTheAppThreadIsBlockedAndTheAppHearsItCompleted() {
		show { scenario ->
			animations(on = true)
			val slides = slides(scenario)
			onActivity(scenario) { click(it, "Slide in") }
			// The app renders the slide only once the host has applied the batch before it, such as the one that turning
			// animations on sends, so the app thread is blocked once the slide is on its way.
			await("the panel is on its way in") { panel, _ -> panel.visibility == View.VISIBLE && panel.translationX < panel.width }
			val clicked = SystemClock.uptimeMillis()
			// The app sleeps for two seconds, which the slide takes too.
			now { click(it, "Block") }
			val width = now { element(it, "Panel").width.toFloat() }
			val shown = ArrayList<Float>()
			val across = ArrayList<Float>()
			while (SystemClock.uptimeMillis() < clicked + 1_000) {
				SystemClock.sleep(200)
				now {
					shown += element(it, "Panel").translationX
					across += barAcross(it)
				}
			}
			assertTrue("the app thread is blocked, so the app hears of no end", now { elementOrNull(it, "Slides: $slides") != null })
			assertTrue("the panel is drawn on its way in: $shown of $width", shown.all { it > 0f && it < width })
			assertTrue("the panel gets ever further in: $shown", shown.zipWithNext().all { (earlier, later) -> later < earlier })
			// Frames on a busy emulator can be further apart than the readings.
			assertTrue("the bar is laid out on its way across: $across", across.all { it > 0f && it < 1f })
			assertTrue("the bar grows: $across", across.zipWithNext().all { (earlier, later) -> later >= earlier } && across.last() > across.first())

			texts(scenario) { texts -> texts.any { it.text == "Slides: ${slides + 1}, completed at 1.00" } }
			await("the panel is in") { panel, scrim -> panel.translationX == 0f && scrim.alpha == 0.5f }
			assertEquals("the bar is all the way across", 1f, onActivity(scenario, ::barAcross), 0.005f)
		}
	}

	@Test
	fun aSetStopsASlideWhereThePanelIsAndTheAppHearsItWasInterrupted() {
		show { scenario ->
			animations(on = true)
			val slides = slides(scenario)
			onActivity(scenario) { click(it, "Slide in") }
			await("the panel is on its way in") { panel, _ ->
				panel.visibility == View.VISIBLE && panel.translationX < panel.width * 0.75f
			}
			now { click(it, "Half") }

			val prefix = "Slides: ${slides + 1}, interrupted at "
			val line = texts(scenario) { texts -> texts.any { it.text.startsWith(prefix) } }.first { it.text.startsWith(prefix) }.text
			val at = line.removePrefix(prefix).toFloat()
			assertTrue("the slide stopped on its way in: $line", at > 0.2f && at < 1f)
			await("the set has the panel half in") { panel, _ -> abs(panel.translationX - panel.width * 0.5f) < 0.5f }
		}
	}

	@Test
	fun withAnimationsTurnedOffASlideCompletesAtOnce() {
		animations(on = false)
		show { scenario ->
			val slides = slides(scenario)
			onActivity(scenario) { click(it, "Slide in") }
			texts(scenario) { texts -> texts.any { it.text == "Slides: ${slides + 1}, completed at 1.00" } }
			await("the panel is in") { panel, scrim -> panel.translationX == 0f && scrim.alpha == 0.5f }
		}
	}

	@Test
	fun aHostThatGoesWhileThePanelSlidesBringsItInAndTheAppHearsItCompleted() {
		show { scenario ->
			animations(on = true)
			val slides = slides(scenario)
			onActivity(scenario) { click(it, "Slide in") }
			await("the panel is on its way in") { panel, _ ->
				panel.visibility == View.VISIBLE && panel.translationX > panel.width * 0.25f
			}
			scenario.recreate()

			val deadline = SystemClock.uptimeMillis() + 10_000
			var first: Float? = null
			while (first == null) {
				check(SystemClock.uptimeMillis() < deadline) { "the new host never shows the panel" }
				SystemClock.sleep(16)
				first = onActivity(scenario) { activity ->
					elementOrNull(activity, "Panel")?.takeIf { it.visibility == View.VISIBLE }?.translationX
				}
			}
			assertEquals("the new host shows the panel in from the start", 0f, first)
			texts(scenario) { texts -> texts.any { it.text == "Slides: ${slides + 1}, completed at 1.00" } }
		}
	}

	@Test
	fun aSetMovesEachPropThatFollowsTheValueWithNoRender() {
		show { scenario ->
			val renders = renders(scenario)
			assertEquals("the bar is laid out with no width while the panel is out", 0f, onActivity(scenario, ::barAcross), 0f)
			assertEquals(
				"the scrim is clear while the panel is out, short of where it starts to darken",
				0f,
				onActivity(scenario) { element(it, "Scrim").alpha },
				0f,
			)
			onActivity(scenario) { click(it, "Half") }
			await("the panel is half in, over a scrim at a quarter") { panel, scrim ->
				panel.visibility == View.VISIBLE && abs(panel.translationX - panel.width * 0.5f) < 0.5f && abs(scrim.alpha - 0.25f) < 0.01f
			}
			until("the bar is half across the stage") { abs(barAcross(it) - 0.5f) < 0.01f }

			val drawn = onActivity(scenario) { Drawn(element(it, "Panel")).at(100, 100) }
			assertTrue(
				"the panel is drawn halfway from red to blue, not #${Integer.toHexString(drawn)}",
				CHANNELS.all { abs(drawn.channel(it) - (RED.channel(it) + BLUE.channel(it)) / 2) <= 1 },
			)
			assertEquals("the app rendered nothing for the set", renders, renders(scenario))
		}
	}

	@Test
	fun aPanelThatItsValueHidesTakesNoBackAndIsHiddenFromAccessibilityServices() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val panel = element(activity, "Panel")
				assertEquals("the panel is hidden while it is out", View.INVISIBLE, panel.visibility)
				assertFalse("accessibility services are not shown the panel", panel.createAccessibilityNodeInfo().isVisibleToUser)
				click(activity, "Open")
			}
			await("the panel is in, over a scrim at a half") { panel, scrim ->
				panel.visibility == View.VISIBLE && panel.translationX == 0f && scrim.alpha == 0.5f
			}
			assertTrue(
				"accessibility services are shown the panel",
				onActivity(scenario) { element(it, "Panel").createAccessibilityNodeInfo().isVisibleToUser },
			)

			// Back is sent through Android, which hands it to the app's back callbacks.
			InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			await("back closed the panel") { panel, scrim -> panel.visibility == View.INVISIBLE && scrim.alpha == 0f }
			assertEquals("back went to the panel, not to the Activity", Lifecycle.State.RESUMED, scenario.state)
		}
	}

	@Test
	fun aSpinnerTurnsWhileTheAppThreadIsBlocked() {
		show { scenario ->
			animations(on = true)
			onActivity(scenario) { click(it, "Spin") }
			val turned = turned(scenario)
			texts(scenario) { texts -> texts.any { it.text.startsWith("Turned: ") && it.text != turned } }

			onActivity(scenario) { click(it, "Block") }
			// The app takes the click, and then sleeps for two seconds.
			SystemClock.sleep(300)
			val before = onActivity(scenario) { element(it, "Spinner").rotation }
			val blocked = turned(scenario)
			SystemClock.sleep(300)
			assertEquals("the app thread is blocked, so the app is told of no turn", blocked, turned(scenario))
			assertNotEquals("the spinner turns on", before, onActivity(scenario) { element(it, "Spinner").rotation })
			texts(scenario) { texts -> texts.any { it.text.startsWith("Turned: ") && it.text != blocked } }
		}
	}

	@Test
	fun aHiddenSpinnerAndAValueThatStandsStillAskForNoFrames() {
		show { scenario ->
			animations(on = true)
			// The line reads the hidden spinner's value, so the app observes a value that stands still.
			val still = messages(scenario)
			onActivity(scenario) { click(it, "Spin") }
			texts(scenario) { texts -> texts.any { it.text == "Stop" } }
			val spinning = messages(scenario)
			assertTrue("the main thread handled $still messages in a second with the spinner hidden", still < 10)
			assertTrue("the main thread handled only $spinning messages in a second with the spinner turning", spinning > 30)
		}
	}

	@Test
	fun aSpinnerStandsStillWhileTheActivityIsStoppedAndGoesOnFromThereOnceItStartsAgain() {
		show { scenario ->
			animations(on = true)
			onActivity(scenario) { click(it, "Spin") }
			texts(scenario) { texts -> texts.any { it.text == "Stop" } }
			// The spinner turns once a second. Were the loop's time to pass while the activity is stopped, it would go on from
			// as far further round as the activity was stopped for, and the two stops are half a turn apart, so for one of
			// them it would go on at least half a turn. The loop stands once the activity has stopped, which can be 200 ms
			// after the last frame, so the spinner goes on a little from where it was last drawn.
			for (stop in listOf(1_250L, 1_750L)) {
				scenario.moveToState(Lifecycle.State.CREATED)
				val stopped = onActivity(scenario) { element(it, "Spinner").rotation }
				SystemClock.sleep(stop)
				assertEquals("the spinner stands still", stopped, onActivity(scenario) { element(it, "Spinner").rotation })

				// It is read as it is first drawn turned: a read once the activity is resumed would add how long resuming took.
				val first = onActivity(scenario) { firstTurn(it, stopped) }
				scenario.moveToState(Lifecycle.State.RESUMED)
				until("the spinner turns again") { !first[0].isNaN() }
				val turned = (first[0] - stopped + 360f) % 360f
				assertTrue("the spinner went on $turned degrees round from where it stood", turned < 150f)
			}
		}
	}

	@Test
	fun aSpinnerStandsAtAWholeTurnWhileAnimationsAreOffAndTurnsWhileTheyAreOn() {
		// The host that the test shows starts the spinner's value while animations are off.
		animations(on = false)
		show { scenario ->
			onActivity(scenario) { click(it, "Spin") }
			texts(scenario) { texts -> texts.any { it.text == "Stop" } }
			awaitStandsAtAWholeTurn(scenario)

			animations(on = true)
			texts(scenario) { texts -> texts.any { it.text.startsWith("Turned: ") && it.text != "Turned: 1.00" } }

			animations(on = false)
			awaitStandsAtAWholeTurn(scenario)
		}
	}

	@Test
	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
	fun aSpinnerTurnsAsManyTimesAsSlowlyAsTheDurationScaleSays() {
		show { scenario ->
			animations(on = true)
			onActivity(scenario) { click(it, "Spin") }
			texts(scenario) { texts -> texts.any { it.text == "Stop" } }
			scale(SLOW)
			val start = SystemClock.uptimeMillis()
			val from = onActivity(scenario) { element(it, "Spinner").rotation }
			SystemClock.sleep(500)
			val to = onActivity(scenario) { element(it, "Spinner").rotation }
			val took = SystemClock.uptimeMillis() - start
			// A turn a second, ten times as slowly, is 36 degrees a second. The spinner is read as the last frame showed
			// it, which an emulator that stalls can leave half a second behind.
			val turned = (to - from + 360) % 360
			assertTrue("the spinner turned $turned degrees in $took ms", turned > 0 && turned < (took + 500) * 0.036f)
		}
	}

	@Test
	fun aHeldButtonSqueezesTheBoxAndLetsItOutWhileTheAppThreadIsBlocked() {
		show { scenario ->
			val left = texts(scenario) { true }.first { it.text == "Left" }
			val resting = now(::apart)
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Block") }
			// The app takes the click, and then sleeps.
			SystemClock.sleep(300)
			val down = SystemClock.uptimeMillis()
			touch(left, MotionEvent.ACTION_DOWN, down)
			awaitSqueezed(0.5f, "Left is held")
			assertEquals("the box is laid out further from the buttons", resting + PUSH, now(::apart), 1f)
			assertEquals("Right is faded", 0.5f, onActivity(scenario) { element(it, "Right").alpha }, 0.01f)
			touch(left, MotionEvent.ACTION_UP, down)
			awaitSqueezed(1f, "Left is lifted")
			assertEquals("the box is laid out where it was", resting, now(::apart), 1f)
			assertTrue("the press ended while the app thread was blocked", SystemClock.uptimeMillis() - clicked < 2_000)
		}
	}

	@Test
	fun theBoxStaysSqueezedWhileEitherButtonIsHeld() {
		show { scenario ->
			val texts = texts(scenario) { true }
			val left = 0 to texts.first { it.text == "Left" }
			val right = 1 to texts.first { it.text == "Right" }
			val down = SystemClock.uptimeMillis()
			fingers(MotionEvent.ACTION_DOWN, down, left)
			fingers(second(MotionEvent.ACTION_POINTER_DOWN), down, left, right)
			awaitSqueezed(0.5f, "both are held")
			fingers(MotionEvent.ACTION_POINTER_UP, down, left, right)
			// The box would be most of the way back out by now if Left's lift let it go.
			SystemClock.sleep(300)
			assertEquals("Right is still held", 0.5f, onActivity(scenario) { element(it, "Squeezed").scaleX }, 0.01f)
			fingers(MotionEvent.ACTION_UP, down, right)
			awaitSqueezed(1f, "neither is held")
		}
	}

	@Test
	fun aButtonThatStopsPressingOrGoesWhileItIsHeldLetsTheBoxOut() {
		show { scenario ->
			for ((stop, undo) in listOf("Unhook" to "Hook", "Hide" to "Show")) {
				val right = texts(scenario) { texts -> texts.any { it.text == "Right" } }.first { it.text == "Right" }
				val down = SystemClock.uptimeMillis()
				touch(right, MotionEvent.ACTION_DOWN, down)
				awaitSqueezed(0.5f, "Right is held")
				onActivity(scenario) { click(it, stop) }
				awaitSqueezed(1f, "Right is held after \"$stop\"")
				touch(right, MotionEvent.ACTION_CANCEL, down)
				onActivity(scenario) { click(it, undo) }
			}
		}
	}

	@Test
	fun aHeldButtonThatStopsAndStartsPressingMovesTheBoxAndKeepsItsOtherProps() {
		show { scenario ->
			animations(on = false)
			val right = texts(scenario) { true }.first { it.text == "Right" }
			val resting = now(::apart)
			val down = SystemClock.uptimeMillis()
			touch(right, MotionEvent.ACTION_DOWN, down)
			awaitSqueezed(0.5f, "Right is held")
			// The box goes back out at once, while the props that round Right's corners, and the box's own margin, are yet
			// to be read.
			onActivity(scenario) { click(it, "Unhook") }
			awaitSqueezed(1f, "Right is held after \"Unhook\"")
			until("the box is laid out where its own margin puts it") { abs(apart(it) - (resting + PUSH / 2)) < 1f }
			awaitShown(scenario, WHITE, 1, 1) { element(it, "Right") }
			awaitShown(scenario, RED, 1, 1) { element(it, "Squeezed") }
			onActivity(scenario) { click(it, "Hook") }
			awaitSqueezed(0.5f, "Right is held after \"Hook\"")
			touch(right, MotionEvent.ACTION_CANCEL, down)
			awaitSqueezed(1f, "Right is let go")
		}
	}

	@Test
	fun aButtonAndABoxThatTheValueNoLongerMovesKeepTheirOwnPropsAsTheValueMoves() {
		show { scenario ->
			val left = texts(scenario) { true }.first { it.text == "Left" }
			val resting = now(::apart)
			onActivity(scenario) { click(it, "Unhook") }
			until("the box is laid out where its own margin puts it") { abs(apart(it) - (resting + PUSH / 2)) < 1f }
			val down = SystemClock.uptimeMillis()
			touch(left, MotionEvent.ACTION_DOWN, down)
			awaitSqueezed(0.5f, "Left is held after \"Unhook\"")
			assertEquals("the box is laid out where its own margin puts it", resting + PUSH / 2, now(::apart), 1f)
			assertEquals("Right is drawn at its own opacity", 1f, onActivity(scenario) { element(it, "Right").alpha }, 0f)
			touch(left, MotionEvent.ACTION_UP, down)
			awaitSqueezed(1f, "Left is lifted")
		}
	}

	@Test
	fun aMarginBoundWhileItsTransitionRunsFollowsTheValueAndNotTheTransition() {
		show { scenario ->
			animations(on = true)
			val resting = now(::apart)
			onActivity(scenario) { click(it, "Unhook") }
			texts(scenario) { texts -> texts.any { it.text == "Hook" } }
			onActivity(scenario) { click(it, "Further") }
			texts(scenario) { texts -> texts.any { it.text == "Nearer" } }
			onActivity(scenario) { click(it, "Hook") }
			val left = texts(scenario) { texts -> texts.any { it.text == "Unhook" } }.first { it.text == "Left" }
			// "Further" moves the box by the margin's transition, of two seconds, and "Hook" binds the margin while it runs.
			// Were the transition to run on, it would take the box to 0, where the value holds it at rest, or on to its own
			// margin, so the value is held to put the box where neither does.
			val down = SystemClock.uptimeMillis()
			touch(left, MotionEvent.ACTION_DOWN, down)
			SystemClock.sleep(2_500)
			val held = now(::apart)
			touch(left, MotionEvent.ACTION_UP, down)
			assertEquals("the box is laid out where the pressed value puts it", resting + PUSH, held, 1f)
		}
	}

	@Test
	fun aBarThatGrowsWithThePressNoLongerGrowsWithThePanel() {
		show { scenario ->
			onActivity(scenario) { click(it, "Follow press") }
			texts(scenario) { texts -> texts.any { it.text == "Follow panel" } }
			onActivity(scenario) { click(it, "Open") }
			await("the panel is in") { panel, _ -> panel.visibility == View.VISIBLE && panel.translationX == 0f }
			// The bar would be laid out across the stage by now if the panel's value still moved it.
			SystemClock.sleep(300)
			assertEquals("the bar is laid out with no width while nothing is pressed", 0f, now(::barAcross), 0f)
			val left = texts(scenario) { true }.first { it.text == "Left" }
			val down = SystemClock.uptimeMillis()
			touch(left, MotionEvent.ACTION_DOWN, down)
			until("the bar is across the stage while Left is held") { abs(barAcross(it) - 1f) < 0.01f }
			touch(left, MotionEvent.ACTION_UP, down)
		}
	}

	@Test
	fun withAnimationsOffAHeldButtonSqueezesTheBoxAtOnceAndTheAppIsTold() {
		show { scenario ->
			animations(on = false)
			val left = texts(scenario) { true }.first { it.text == "Left" }
			val down = SystemClock.uptimeMillis()
			touch(left, MotionEvent.ACTION_DOWN, down)
			awaitSqueezed(0.5f, "Left is held")
			texts(scenario) { texts -> texts.any { it.text == "Pressed: 1.00" } }
			touch(left, MotionEvent.ACTION_UP, down)
			awaitSqueezed(1f, "Left is lifted")
			texts(scenario) { texts -> texts.any { it.text == "Pressed: 0.00" } }
		}
	}

	@Test
	fun aHostThatAttachesWhileAButtonIsHeldHasTheBoxOut() {
		show { scenario ->
			animations(on = true)
			val left = texts(scenario) { true }.first { it.text == "Left" }
			val down = SystemClock.uptimeMillis()
			touch(left, MotionEvent.ACTION_DOWN, down)
			awaitSqueezed(0.5f, "Left is held")
			texts(scenario) { texts -> texts.any { it.text == "Pressed: 1.00" } }
			// The activity loses focus as it goes, which lifts Left, and the app is told of the box on its way out until
			// the host detaches.
			scenario.recreate()
			awaitSqueezed(1f, "nothing is held on the new host")
			texts(scenario) { texts -> texts.any { it.text == "Pressed: 0.00" } }
			touch(left, MotionEvent.ACTION_CANCEL, down)
		}
	}

	/**
	 * Shows the app's screen, with the panel out, the spinner hidden, "Right" pressing the value, the box to rest nearer
	 * the buttons while it does not, and the bar growing with the panel's value, to [check], and turns animations off before the screen closes. Launching and closing
	 * the screen wait for the main thread to be idle, which a turning spinner, drawn every frame, can keep it from being,
	 * so a test turns animations on in [check].
	 */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val texts = texts(scenario) { texts -> texts.any { it.text == "Close" } }
			onActivity(scenario) {
				click(it, "Close")
				for (other in listOf("Stop", "Hook", "Nearer", "Show", "Follow panel")) {
					if (texts.any { text -> text.text == other }) click(it, other)
				}
			}
			texts(scenario) { texts ->
				listOf("Unhook", "Further", "Hide", "Follow press").all { shown -> texts.any { it.text == shown } }
			}
			await("the panel is out") { panel, scrim -> panel.visibility == View.INVISIBLE && scrim.alpha == 0f }
			texts(scenario) { texts -> texts.any { it.text == "Spin" } }
			awaitTold(scenario)
			try {
				check(scenario)
			} finally {
				animations(on = false)
			}
		}
	}

	/**
	 * Waits until the app has been told the number that the hidden spinner stands at. The "Turned" line reads the
	 * spinner's value, so each number the host tells the app of renders the screen again: those the spinner turned
	 * through before the host hid it, and the 0 that a new host starts it at, or 1 while animations are off.
	 */
	private fun awaitTold(scenario: ActivityScenario<GpuiActivity>) {
		val standsAt = onActivity(scenario) { element(it, "Spinner").rotation / 360f }
		texts(scenario) { texts ->
			texts.any { it.text.startsWith("Turned: ") && abs(it.text.removePrefix("Turned: ").toFloat() - standsAt) < 0.006f }
		}
	}

	/** Waits until the spinner stands at a whole turn, as it does while animations are off, and stays there. */
	private fun awaitStandsAtAWholeTurn(scenario: ActivityScenario<GpuiActivity>) {
		texts(scenario) { texts -> texts.any { it.text == "Turned: 1.00" } }
		assertEquals("the spinner stands at a whole turn", 360f, onActivity(scenario) { element(it, "Spinner").rotation }, 0f)
		SystemClock.sleep(300)
		assertEquals("the spinner stands still", 360f, onActivity(scenario) { element(it, "Spinner").rotation }, 0f)
	}

	/** Sets the animator duration scale to [scale], and waits until this process sees it. */
	@RequiresApi(Build.VERSION_CODES.TIRAMISU)
	private fun scale(scale: Float) {
		shell("settings put global animator_duration_scale $scale")
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (ValueAnimator.getDurationScale() != scale) {
			check(SystemClock.uptimeMillis() < deadline) { "the scale is still ${ValueAnimator.getDurationScale()}" }
			SystemClock.sleep(16)
		}
	}

	/** Turns animations [on] or off, and waits until this process sees it. */
	private fun animations(on: Boolean) {
		shell("settings put global animator_duration_scale ${if (on) 1 else 0}")
		awaitAnimators(on)
	}

	private fun slidesLine(scenario: ActivityScenario<GpuiActivity>): String =
		texts(scenario) { true }.first { it.text.startsWith("Slides: ") }.text

	/** How many slides of the panel the app has heard the end of. */
	private fun slides(scenario: ActivityScenario<GpuiActivity>): Int =
		slidesLine(scenario).removePrefix("Slides: ").substringBefore(',').toInt()

	private fun turned(scenario: ActivityScenario<GpuiActivity>): String =
		texts(scenario) { true }.first { it.text.startsWith("Turned: ") }.text

	/**
	 * How many messages the main thread handles in a second once the screen settles: one for each frame, and one for
	 * each other thing it is asked to do.
	 */
	private fun messages(scenario: ActivityScenario<GpuiActivity>): Int {
		SystemClock.sleep(500)
		var messages = 0
		// The looper prints a line as it starts each message and another as it finishes it.
		val count = Printer { if (it.startsWith(">>>>> Dispatching")) messages++ }
		onActivity(scenario) { Looper.myLooper()!!.setMessageLogging(count) }
		SystemClock.sleep(1000)
		return onActivity(scenario) {
			Looper.myLooper()!!.setMessageLogging(null)
			messages
		}
	}

	/** Waits until [shows] accepts the panel and the scrim, and fails with [what] if they are not so in ten seconds. */
	private fun await(what: String, shows: (panel: View, scrim: View) -> Boolean) =
		until(what) { shows(element(it, "Panel"), element(it, "Scrim")) }

	/** Waits until the squeezed box is drawn at [scale] of its width, and fails with [what] if it is not in ten seconds. */
	private fun awaitSqueezed(scale: Float, what: String) =
		until("the box is at $scale of its width as $what") { activity ->
			elementOrNull(activity, "Squeezed")?.let { abs(it.scaleX - scale) < 0.01f } ?: false
		}

	/** Waits until [shows] accepts the activity, and fails with [what] if it does not in ten seconds. */
	private fun until(what: String, shows: (GpuiActivity) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!now(shows)) {
			check(SystemClock.uptimeMillis() < deadline) { "never shown: $what" }
			SystemClock.sleep(16)
		}
	}

	/** How much of the stage's width the bar is laid out across, from 0 to 1. */
	private fun barAcross(activity: GpuiActivity): Float {
		val bar = element(activity, "Bar")
		return bar.width.toFloat() / (bar.parent as View).width
	}

	/** How far the squeezed box is laid out from the button beside it, in dp. */
	private fun apart(activity: GpuiActivity): Float {
		val box = element(activity, "Squeezed")
		val row = box.parent as ViewGroup
		val beside = row.getChildAt(row.indexOfChild(box) - 1)
		return (box.left - beside.right) / activity.resources.displayMetrics.density
	}

	/** Keeps the first rotation other than [from] that the spinner is drawn at from here on, in its one element. */
	private fun firstTurn(activity: GpuiActivity, from: Float): FloatArray = FloatArray(1) { Float.NaN }.also { first ->
		activity.window.decorView.viewTreeObserver.addOnPreDrawListener {
			val rotation = element(activity, "Spinner").rotation
			if (first[0].isNaN() && rotation != from) first[0] = rotation
			true
		}
	}

	private fun renders(scenario: ActivityScenario<GpuiActivity>): Int =
		texts(scenario) { true }.first { it.text.startsWith("Renders: ") }.text.removePrefix("Renders: ").toInt()

	private fun Int.channel(shift: Int): Int = (this shr shift) and 0xff

	private companion object {
		/** The shifts of a color's red, green and blue. */
		val CHANNELS = listOf(16, 8, 0)

		val RED = 0xffc03030.toInt()
		val BLUE = 0xff3b6ea5.toInt()
		val WHITE = 0xffffffff.toInt()

		/** An animator duration scale that has animations take ten times as long. */
		const val SLOW = 10f

		/** How much further from the buttons, in dp, the box is laid out while they are held. */
		const val PUSH = 16f
	}
}
