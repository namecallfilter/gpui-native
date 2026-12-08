package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads, at each frame, how far the example's spinner is turned and how far its box has faded in. The app outlives the
 * activities of earlier tests, so a test shows or stops the spinner as it needs.
 */
@RunWith(AndroidJUnit4::class)
class AnimationTest {
	@Test
	fun theSpinnerTurnsAsFarAsTheTimeBetweenTheFramesItIsDrawnIn() {
		spinning {
			val frames = record(3_000) { element(it, "Spinner").rotation }
			assertTrue("the spinner turns on frame after frame: $frames", changes(frames).size >= 20)
			assertTrue("the spinner turns as far as the time between the frames says: $frames", offBy(frames) <= LAG)
		}
	}

	@Test
	fun theSpinnerStandsStillWhileTheAppThreadIsBlockedAndThenIsDrawnWhereTheTimeSays() {
		spinning {
			val frames = record(2_500, during = { click(it, "Block") }) { element(it, "Spinner").rotation }
			val runs = runs(frames)
			val stall = runs.maxBy { it.last().time - it.first().time }
			assertTrue(
				"the spinner stands still while the app's thread is blocked: $frames",
				stall.last().time - stall.first().time >= 700_000_000,
			)
			assertTrue(
				"the spinner is drawn where the time says once the thread is free, not where it stood: $frames",
				offBy(frames.subList(frames.indexOf(stall.first()), frames.size)) <= LAG,
			)
		}
	}

	@Test
	fun aFadeEndsAndOnceTheSpinnerStopsTheScreenIsRenderedNoMore() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Stop" } }
			onActivity(scenario) { click(it, "Stop") }
			await("the spinner to go") { now { elementOrNull(it, "Spinner") == null } }
			withAnimators(scenario) {
				// The app hears the scale a few ms after the process's animators turn on, and times the fade with the scale it has.
				texts(scenario) { texts -> texts.any { it.text == "Duration scale: 1" } }
				val frames = record(1_800, during = { click(it, "Fade") }) { elementOrNull(it, "Fade box")?.alpha ?: -1f }
				val fading = frames.map { it.value }.dropWhile { it < 0f || it > 0.05f }
				assertTrue("the box fades in on frame after frame: $frames", fading.count { it > 0.05f && it < 0.95f } >= 5)
				assertTrue("the box only fades in: $frames", fading.zipWithNext().all { (earlier, later) -> later >= earlier })
				assertEquals("the box ends faded in: $frames", 1f, fading.last())
				val rendered = onActivity(scenario, ::renders)
				SystemClock.sleep(500)
				assertEquals("the screen is not rendered again once nothing on it moves", rendered, onActivity(scenario, ::renders))
			}
		}
	}

	@Test
	fun theAppHasTheDurationScaleOfAnimatorsThatTakeLongerThanTheirOwn() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text.startsWith("Duration scale: ") } }
			withAnimators(scenario, durationScale = 5) {
				texts(scenario) { texts -> texts.any { it.text == "Duration scale: 5" } }
			}
		}
	}

	@Test
	fun whileAnimatorsAreOffTheSpinnerStandsStillAndTheScreenIsRenderedNoMoreUntilTheyAreOnAgain() {
		spinning { scenario ->
			animations(scenario, on = false)
			// A frame that was asked for before the app heard of the scale can still come.
			SystemClock.sleep(300)
			val rendered = onActivity(scenario, ::renders)
			val still = record(700) { element(it, "Spinner").rotation }
			assertEquals("the spinner stands still: $still", 1, changes(still).size)
			assertEquals("the screen is not rendered while animators are off", rendered, onActivity(scenario, ::renders))

			animations(scenario, on = true)
			val turning = record(1_000) { element(it, "Spinner").rotation }
			assertTrue("the spinner turns again once animators are on: $turning", changes(turning).size >= 10)
		}
	}

	/**
	 * Below Android 13 Android can tell the app that battery saver is on or off before the window manager turns
	 * animators off or on, so the app hears of that only by looking for it after. The spinner is stopped first, as the
	 * view also tells the app of the scale at each layout of the window.
	 */
	@Test
	fun batterySaverTurningAnimatorsOffAndOnReachesTheApp() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Stop" } }
			onActivity(scenario) { click(it, "Stop") }
			await("the spinner to go") { now { elementOrNull(it, "Spinner") == null } }
			withAnimators(scenario) {
				// Battery saver goes back first, as putting the scale back waits for animators, which it keeps off.
				val batterySaver = BatterySaver()
				try {
					texts(scenario) { texts -> texts.any { it.text == "Duration scale: 1" } }
					batterySaver.set(scenario, on = true)
					texts(scenario) { texts -> texts.any { it.text == "Duration scale: 0" } }
					batterySaver.set(scenario, on = false)
					texts(scenario) { texts -> texts.any { it.text == "Duration scale: 1" } }
				} finally {
					batterySaver.restore()
				}
			}
		}
	}

	@Test
	fun theScreenIsNotRenderedForFramesWhileTheActivityIsStopped() {
		spinning { scenario ->
			val stopped = whileStopped {
				// A frame that was asked for before the Activity stopped can still come.
				SystemClock.sleep(300)
				val rendered = onActivity(scenario, ::renders)
				SystemClock.sleep(700)
				assertEquals("the spinner is not rendered while the Activity is stopped", rendered, onActivity(scenario, ::renders))
				rendered
			}
			await("the spinner to be rendered again") { now(::renders) > stopped }
		}
	}

	/** What a frame showed of what a test reads, at the frame's time in nanoseconds. */
	private data class Frame(val time: Long, val value: Float)

	/**
	 * Shows the app with its spinner turning, with animators on, to [check]. They are on only inside the scenario, which
	 * launches and closes with the spinner standing still where they are off.
	 */
	private fun spinning(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			withAnimators(scenario) {
				await("the Spin button") { now { elementOrNull(it, "Spin") != null } }
				now { click(it, "Spin") }
				await("the spinner") { now { elementOrNull(it, "Spinner") != null } }
				// While the Activity starts, the app's thread can take longer to render a frame.
				SystemClock.sleep(1_000)
				check(scenario)
			}
		}
	}

	/** What [read] reads at each frame for [millis] from now, during which [during] runs on the main thread. */
	private fun record(
		millis: Long,
		during: (GpuiActivity) -> Unit = {},
		read: (GpuiActivity) -> Float,
	): List<Frame> {
		val frames = ArrayList<Frame>()
		var recording = true
		now { activity ->
			Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
				override fun doFrame(time: Long) {
					if (!recording) return
					frames.add(Frame(time, read(activity)))
					Choreographer.getInstance().postFrameCallback(this)
				}
			})
			activity.window.decorView.post { during(activity) }
		}
		SystemClock.sleep(millis)
		return now {
			recording = false
			frames.toList()
		}
	}

	/** The frames that show another value than the frame before. */
	private fun changes(frames: List<Frame>): List<Frame> = frames.filterIndexed { index, frame -> index == 0 || frame.value != frames[index - 1].value }

	/** The runs of frames that show one value. */
	private fun runs(frames: List<Frame>): List<List<Frame>> = frames.fold(mutableListOf<MutableList<Frame>>()) { runs, frame ->
		if (runs.lastOrNull()?.last()?.value == frame.value) runs.last().add(frame) else runs.add(mutableListOf(frame))
		runs
	}

	/** How far the spinner turned from [earlier] to [later], in degrees from 0 to 360. */
	private fun turned(earlier: Frame, later: Frame): Float = ((later.value - earlier.value) % 360f + 360f) % 360f

	/**
	 * How far, in nanoseconds, the time between the first of [frames] and the last is from the time that the spinner
	 * turned through between them, either way. The spinner turns less than once between two frames.
	 */
	private fun offBy(frames: List<Frame>): Long {
		val turned = frames.zipWithNext().sumOf { (earlier, later) -> turned(earlier, later).toDouble() }
		return abs(frames.last().time - frames.first().time - (turned / 360 * TURN).toLong())
	}

	/** How many times the screen has been rendered, as it says. */
	private fun renders(activity: GpuiActivity): Int {
		val line = find(activity.findViewById(android.R.id.content)) { it.text()?.startsWith("Renders: ") == true }
		return checkNotNull(line) { "nothing says how many times the screen was rendered" }.text()!!.removePrefix("Renders: ").toInt()
	}

	private fun find(view: View, wanted: (View) -> Boolean): View? = when {
		wanted(view) -> view
		view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), wanted) }
		else -> null
	}

	private fun View.text(): String? = createAccessibilityNodeInfo().text?.toString()

	private companion object {
		/** How long the spinner takes to turn once, in nanoseconds. */
		const val TURN = 2_000_000_000L

		/**
		 * How much further, in nanoseconds, one frame can be drawn behind the frame it was rendered for than another: the
		 * app's thread renders for a frame once the host has told of it, and the host applies the batch at a later frame.
		 */
		const val LAG = 400_000_000L
	}
}
