package io.github.namecallfilter.gpui.examples

import android.animation.ValueAnimator
import android.os.Looper
import android.os.SystemClock
import android.util.Printer
import android.view.KeyEvent
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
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
 * The scrim and the panel follow the one value that the buttons set and animate, and the spinner turns on a looping
 * value. The app outlives the activities of earlier tests, so each test closes the panel and stops the spinner before it
 * starts.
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
		animations(on = true)
		show { scenario ->
			val slides = slides(scenario)
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) {
				click(it, "Slide in")
				click(it, "Block")
			}
			// The app takes the clicks, sends the slide, and then sleeps for two seconds, which the slide takes too.
			val width = onActivity(scenario) { element(it, "Panel").width.toFloat() }
			val shown = ArrayList<Float>()
			while (SystemClock.uptimeMillis() < clicked + 1_000) {
				SystemClock.sleep(200)
				shown += onActivity(scenario) { element(it, "Panel").translationX }
			}
			assertEquals("the app thread is blocked, so the app hears of no end", "Slides: $slides", slidesLine(scenario))
			assertTrue("the panel is drawn on its way in: $shown of $width", shown.all { it > 0f && it < width })
			assertTrue("the panel gets ever further in: $shown", shown.zipWithNext().all { (earlier, later) -> later < earlier })

			texts(scenario) { texts -> texts.any { it.text == "Slides: ${slides + 1}, completed at 1.00" } }
			await(scenario, "the panel is in") { panel, scrim -> panel.translationX == 0f && scrim.alpha == 0.5f }
		}
	}

	@Test
	fun aSetStopsASlideWhereThePanelIsAndTheAppHearsItWasInterrupted() {
		animations(on = true)
		show { scenario ->
			val slides = slides(scenario)
			onActivity(scenario) { click(it, "Slide in") }
			await(scenario, "the panel is on its way in") { panel, _ ->
				panel.visibility == View.VISIBLE && panel.translationX < panel.width * 0.75f
			}
			onActivity(scenario) { click(it, "Half") }

			val prefix = "Slides: ${slides + 1}, interrupted at "
			val line = texts(scenario) { texts -> texts.any { it.text.startsWith(prefix) } }.first { it.text.startsWith(prefix) }.text
			val at = line.removePrefix(prefix).toFloat()
			assertTrue("the slide stopped on its way in: $line", at > 0.2f && at < 1f)
			await(scenario, "the set has the panel half in") { panel, _ -> abs(panel.translationX - panel.width * 0.5f) < 0.5f }
		}
	}

	@Test
	fun withAnimationsTurnedOffASlideCompletesAtOnce() {
		animations(on = false)
		show { scenario ->
			val slides = slides(scenario)
			onActivity(scenario) { click(it, "Slide in") }
			texts(scenario) { texts -> texts.any { it.text == "Slides: ${slides + 1}, completed at 1.00" } }
			await(scenario, "the panel is in") { panel, scrim -> panel.translationX == 0f && scrim.alpha == 0.5f }
		}
	}

	@Test
	fun aHostThatGoesWhileThePanelSlidesBringsItInAndTheAppHearsItCompleted() {
		animations(on = true)
		show { scenario ->
			val slides = slides(scenario)
			onActivity(scenario) { click(it, "Slide in") }
			await(scenario, "the panel is on its way in") { panel, _ ->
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
			onActivity(scenario) { click(it, "Half") }
			await(scenario, "the panel is half in, over a scrim at a quarter") { panel, scrim ->
				panel.visibility == View.VISIBLE && abs(panel.translationX - panel.width * 0.5f) < 0.5f && abs(scrim.alpha - 0.25f) < 0.01f
			}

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
			await(scenario, "the panel is in, over a scrim at a half") { panel, scrim ->
				panel.visibility == View.VISIBLE && panel.translationX == 0f && scrim.alpha == 0.5f
			}
			assertTrue(
				"accessibility services are shown the panel",
				onActivity(scenario) { element(it, "Panel").createAccessibilityNodeInfo().isVisibleToUser },
			)

			// Back is sent through Android, which hands it to the app's back callbacks.
			InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			await(scenario, "back closed the panel") { panel, scrim -> panel.visibility == View.INVISIBLE && scrim.alpha == 0f }
			assertEquals("back went to the panel, not to the Activity", Lifecycle.State.RESUMED, scenario.state)
		}
	}

	@Test
	fun aSpinnerTurnsWhileTheAppThreadIsBlocked() {
		show { scenario ->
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
	fun aSpinnerStandsStillWhileTheActivityIsStopped() {
		show { scenario ->
			onActivity(scenario) { click(it, "Spin") }
			texts(scenario) { texts -> texts.any { it.text == "Stop" } }
			scenario.moveToState(Lifecycle.State.CREATED)
			val stopped = onActivity(scenario) { element(it, "Spinner").rotation }
			SystemClock.sleep(300)
			assertEquals("the spinner stands still", stopped, onActivity(scenario) { element(it, "Spinner").rotation })

			scenario.moveToState(Lifecycle.State.RESUMED)
			SystemClock.sleep(300)
			assertNotEquals("the spinner turns again", stopped, onActivity(scenario) { element(it, "Spinner").rotation })
		}
	}

	/** Shows the app's screen, with the panel out and the spinner hidden, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val texts = texts(scenario) { texts -> texts.any { it.text == "Close" } }
			onActivity(scenario) {
				click(it, "Close")
				if (texts.any { text -> text.text == "Stop" }) click(it, "Stop")
			}
			await(scenario, "the panel is out") { panel, scrim -> panel.visibility == View.INVISIBLE && scrim.alpha == 0f }
			texts(scenario) { texts -> texts.any { it.text == "Spin" } }
			awaitTold(scenario)
			check(scenario)
		}
	}

	/**
	 * Waits until the app has been told the number that the hidden spinner stands at. The "Turned" line reads the
	 * spinner's value, so each number the host tells the app of renders the screen again: those the spinner turned
	 * through before the host hid it, and the 0 that a new host starts it at.
	 */
	private fun awaitTold(scenario: ActivityScenario<GpuiActivity>) {
		val standsAt = onActivity(scenario) { element(it, "Spinner").rotation / 360f }
		texts(scenario) { texts ->
			texts.any { it.text.startsWith("Turned: ") && abs(it.text.removePrefix("Turned: ").toFloat() - standsAt) < 0.006f }
		}
	}

	/** Turns animations [on] or off, and waits until this process sees it. */
	private fun animations(on: Boolean) {
		shell("settings put global animator_duration_scale ${if (on) 1 else 0}")
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (ValueAnimator.areAnimatorsEnabled() != on) {
			check(SystemClock.uptimeMillis() < deadline) { "animations are still ${if (on) "off" else "on"}" }
			SystemClock.sleep(16)
		}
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
	private fun await(scenario: ActivityScenario<GpuiActivity>, what: String, shows: (panel: View, scrim: View) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario) { shows(element(it, "Panel"), element(it, "Scrim")) }) {
			check(SystemClock.uptimeMillis() < deadline) { "never shown: $what" }
			SystemClock.sleep(16)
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
	}
}
