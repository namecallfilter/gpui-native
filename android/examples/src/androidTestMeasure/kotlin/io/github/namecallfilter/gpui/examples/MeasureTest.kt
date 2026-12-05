package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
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
			tap(scenario, WIDE)
			val wide = said(scenario) { it.x > 150 }
			assertEquals(narrow.x + 100f, wide.x, TOLERANCE)
			assertEquals(narrow.width - 100f, wide.width, TOLERANCE)
			assertIsFrameOfView(scenario, wide)
		}
	}

	@Test
	fun theBoxIsToldOfAFrameOnlyWhenItChanges() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			narrow(scenario)
			val told = told(scenario)
			// The count the box says is laid out again, and the box is placed in the frame it was in.
			SystemClock.sleep(500)
			assertEquals(told, told(scenario))

			tap(scenario, WIDE)
			said(scenario) { it.x > 150 }
			assertEquals(told + 1, told(scenario))
		}
	}

	@Test
	fun aBoxThatStopsMeasuringItselfSaysTheFrameItWasLastToldOf() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val narrow = narrow(scenario)
			tap(scenario, STOP)
			texts(scenario) { texts -> texts.any { it.text == MEASURE } }
			tap(scenario, WIDE)
			texts(scenario, ::laidOut) { onActivity(scenario) { Frame(element(it, narrow.text)) }.let { it.x / it.density > 150 } }
			assertEquals(narrow, said(scenario) { true })

			tap(scenario, MEASURE)
			assertIsFrameOfView(scenario, said(scenario) { it.x > 150 })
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

	/**
	 * Has the box measure itself, widens the sidebar and narrows it again, and returns what the box says then. The app
	 * keeps what the box says from one test's activity to the next, so this waits for a wide frame and then a narrow
	 * one. The narrow one, and the count of frames shown with it, are then from this activity.
	 */
	private fun narrow(scenario: ActivityScenario<GpuiActivity>): Said {
		val measuring = texts(scenario) { texts -> texts.any { it.text == STOP || it.text == MEASURE } }
		if (measuring.any { it.text == MEASURE }) {
			tap(scenario, MEASURE)
			texts(scenario) { texts -> texts.any { it.text == STOP } }
		}
		tap(scenario, WIDE)
		said(scenario) { it.x > 150 }
		tap(scenario, NARROW)
		return said(scenario) { it.x < 150 }
	}

	/** Taps the text [label] once it is shown. */
	private fun tap(scenario: ActivityScenario<GpuiActivity>, label: String) {
		tap(texts(scenario) { texts -> texts.any { it.text == label } }.first { it.text == label })
	}

	/** How many frames the app says the box was told of. */
	private fun told(scenario: ActivityScenario<GpuiActivity>): Int {
		val texts = texts(scenario, ::laidOut) { texts -> texts.any { TOLD.matches(it.text) } }
		return texts.firstNotNullOf { TOLD.matchEntire(it.text) }.groupValues[1].toInt()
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
		const val STOP = "Stop measuring"
		const val MEASURE = "Measure the box"
		val TOLD = Regex("""Frames the box was told of: (\d+)""")
		const val ROWS = 3
		val FRAME = Regex("""([\d.]+) by ([\d.]+) dp at ([\d.]+), ([\d.]+)""")

		/** The views are placed at whole pixels and the frames are said to a tenth of a dp, so a frame is within half a dp of what is said. */
		const val TOLERANCE = 0.5f
	}
}
