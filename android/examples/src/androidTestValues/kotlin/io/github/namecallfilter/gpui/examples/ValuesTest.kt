package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The scrim and the panel follow the one value that the buttons set. The app outlives the activities of earlier tests,
 * so each test closes the panel before it starts.
 */
@RunWith(AndroidJUnit4::class)
class ValuesTest {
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

			InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			await(scenario, "back closed the panel") { panel, scrim -> panel.visibility == View.INVISIBLE && scrim.alpha == 0f }
			assertEquals("back went to the panel, not to the Activity", Lifecycle.State.RESUMED, scenario.state)
		}
	}

	/** Shows the app's screen, with the panel out, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Close" } }
			onActivity(scenario) { click(it, "Close") }
			await(scenario, "the panel is out") { panel, scrim -> panel.visibility == View.INVISIBLE && scrim.alpha == 0f }
			check(scenario)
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
