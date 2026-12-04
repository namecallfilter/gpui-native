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
			assertIsFrameOfView(scenario, said)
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
			assertIsFrameOfView(scenario, wide)
		}
	}

	@Test
	fun eachRowSaysTheFrameItIsLaidOutInWithinItsRow() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			var rows = emptyList<Said>()
			texts(scenario, ::laidOut) { texts ->
				rows = texts.filter { it.text.startsWith("Row") }.mapNotNull { parse(it.text) }
				rows.size == ROWS
			}
			for (row in rows) {
				assertEquals("x of ${row.text}", 16f, row.x, TOLERANCE)
				assertEquals("y of ${row.text}", 0f, row.y, TOLERANCE)
				assertIsFrameOfView(scenario, row)
			}
		}
	}

	/** What an element says: the frame it was last told of, in dp. */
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
			said = texts.filterNot { it.text.startsWith("Row") }.firstNotNullOfOrNull { parse(it.text) }?.takeIf(ready)
			said != null
		}
		return said!!
	}

	private fun parse(text: String): Said? {
		val (width, height, x, y) = FRAME.find(text)?.destructured ?: return null
		return Said(text, x.toFloat(), y.toFloat(), width.toFloat(), height.toFloat())
	}

	/** Checks that [said] is the frame that the view of the element that says it is laid out in. */
	private fun assertIsFrameOfView(scenario: ActivityScenario<GpuiActivity>, said: Said) {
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
		const val ROWS = 3
		val FRAME = Regex("""([\d.]+) by ([\d.]+) dp at ([\d.]+), ([\d.]+)""")

		/** The views are placed at whole pixels and the frames are said to a tenth of a dp, so a frame is within half a dp of what is said. */
		const val TOLERANCE = 0.5f
	}
}
