package io.github.namecallfilter.gpui.examples

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeasureTest {
	@Test
	fun theBoxSaysTheFrameItIsLaidOutIn() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val said = narrow(scenario)
			assertEquals(108f, said.x, TOLERANCE)
			assertEquals(0f, said.y, TOLERANCE)
			assertEquals(80f, said.height, TOLERANCE)
			assertIsFrameOfBox(scenario, said)
		}
	}

	@Test
	fun theBoxSaysItsNewFrameOnceTheSidebarIsWidened() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val narrow = narrow(scenario)
			tap(texts(scenario) { texts -> texts.any { it.text == WIDE } }.first { it.text == WIDE })
			val wide = said(scenario) { it.x > 150 }
			assertEquals(narrow.x + 100f, wide.x, TOLERANCE)
			assertEquals(narrow.width - 100f, wide.width, TOLERANCE)
			assertIsFrameOfBox(scenario, wide)
		}
	}

	/** What the box says: the frame it was last told of, in dp. */
	private data class Said(val text: String, val x: Float, val y: Float, val width: Float, val height: Float)

	/** Narrows the sidebar, which the app keeps from one test's activity to the next, and returns what the box says then. */
	private fun narrow(scenario: ActivityScenario<GpuiActivity>): Said {
		tap(texts(scenario) { texts -> texts.any { it.text == NARROW } }.first { it.text == NARROW })
		return said(scenario) { it.x < 150 }
	}

	/** What the box says once it says a frame that [ready] accepts and the app's views are laid out. */
	private fun said(scenario: ActivityScenario<GpuiActivity>, ready: (Said) -> Boolean): Said {
		var said: Said? = null
		texts(scenario, ::laidOut) { texts ->
			said = texts.firstNotNullOfOrNull { parse(it.text) }?.takeIf(ready)
			said != null
		}
		return said!!
	}

	private fun parse(text: String): Said? {
		val (width, height, x, y) = FRAME.matchEntire(text)?.destructured ?: return null
		return Said(text, x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat())
	}

	/** Checks that [said] is the frame that the box's view is laid out in. */
	private fun assertIsFrameOfBox(scenario: ActivityScenario<GpuiActivity>, said: Said) {
		val frame = onActivity(scenario) { Frame(element(it, said.text)) }
		val density = frame.density
		assertEquals("x of $frame", frame.x / density, said.x, TOLERANCE)
		assertEquals("y of $frame", frame.y / density, said.y, TOLERANCE)
		assertEquals("width of $frame", frame.width / density, said.width, TOLERANCE)
		assertEquals("height of $frame", frame.height / density, said.height, TOLERANCE)
	}

	private fun laidOut(activity: GpuiActivity): Boolean = !activity.findViewById<View>(android.R.id.content).isLayoutRequested

	private companion object {
		const val NARROW = "Narrow sidebar"
		const val WIDE = "Wide sidebar"
		val FRAME = Regex("""([\d.]+) by ([\d.]+) dp at ([\d.]+), ([\d.]+)""")

		/** The views are placed at whole pixels and the box says a tenth of a dp, so a frame is within half a dp of what is said. */
		const val TOLERANCE = 0.5f
	}
}
