package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import io.github.namecallfilter.gpui.GpuiView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ListTest {
	@Test
	fun theListShowsTheRowsInSightAndHasViewsForFewOfItsRows() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val rows = started(scenario).rows

			assertEquals(rows.indices.map { "Row $it" }, rows.map { it.text })
			rows.zipWithNext { above, below ->
				assertTrue("${below.text} is under ${above.text}", above.bounds.bottom <= below.bounds.top)
			}
			val slots = onActivity(scenario) { list(it).childCount }
			assertTrue("the list has $slots views for its ten thousand rows", slots < 100)
		}
	}

	@Test
	fun aFlingGoesFarDownTheListAndEveryRowInSightIsShown() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val start = started(scenario).rows

			fling(start.last(), start.first())

			val rows = shown(scenario) { atRest(scenario) }.rows
			val first = rows.first().text.removePrefix("Row ").toInt()
			assertTrue("the list was flung to row $first", first > start.size)
			assertEquals(rows.indices.map { "Row ${first + it}" }, rows.map { it.text })
		}
	}

	@Test
	fun aRowFarDownTheListIsClicked() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			started(scenario)
			scenario.onActivity { list(it).scrollBy(0, 20_000) }
			val rows = shown(scenario) { it.rows.first().text != "Row 0" }.rows
			val row = rows[rows.size / 2]

			tap(row)

			shown(scenario) { it[0].text == "Clicked ${row.text.lowercase()}" }
			val color = onActivity(scenario) { color(it, row.text) }
			assertEquals("the row that was clicked is drawn as the last one clicked", 0xFF4752C4.toInt(), color)
		}
	}

	@Test
	fun theListLosesMostOfItsRowsAndGetsThemBack() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val start = started(scenario)

			tap(start[1])
			val few = shown(scenario) { it[1].text == "Show 10000 rows" }.rows
			assertEquals((0 until 5).map { "Row $it" }, few.map { it.text })

			tap(start[1])
			val many = shown(scenario) { it[1].text == "Show 5 rows" }.rows
			assertEquals(start.rows.map { it.text }, many.map { it.text })
		}
	}

	@Test
	fun aListThatIsScrolledFarDownShowsTheRowsItIsLeftWith() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val start = started(scenario)
			scenario.onActivity { list(it).scrollBy(0, 20_000) }
			shown(scenario) { it.rows.first().text != "Row 0" }

			tap(start[1])

			val few = shown(scenario) { it[1].text == "Show 10000 rows" }.rows
			assertEquals((0 until 5).map { "Row $it" }, few.map { it.text })
		}
	}

	@Test
	fun aNewActivityIsGivenTheRowsItShows() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val row = started(scenario).rows[2]
			tap(row)
			val clicked = "Clicked ${row.text.lowercase()}"
			shown(scenario) { it[0].text == clicked }

			scenario.recreate()

			val rows = shown(scenario) { it[0].text == clicked }.rows
			assertTrue("the list shows rows", rows.size > 5)
		}
	}

	/** The rows among the texts of the screen, which come after what was clicked and the button's label. */
	private val List<Text>.rows: List<Text> get() = drop(2)

	/**
	 * The texts in sight with the list long. The app keeps its state from one activity to the next,
	 * so the list is as long as the test before left it.
	 */
	private fun started(scenario: ActivityScenario<GpuiActivity>): List<Text> {
		val start = texts(scenario) { it.size >= 2 }
		if (start[1].text != "Show 5 rows") tap(start[1])
		return shown(scenario) { it[1].text == "Show 5 rows" }
	}

	/**
	 * The texts in sight once [ready] accepts them and the list has rows in sight, each of which is
	 * shown and none a blank.
	 */
	private fun shown(scenario: ActivityScenario<GpuiActivity>, ready: (List<Text>) -> Boolean): List<Text> =
		texts(scenario) { texts ->
			texts.size > 2 && ready(texts) && onActivity(scenario) { activity -> slots(activity).all { it.childCount > 0 } }
		}

	/** Whether the list stays where it is for a tenth of a second. */
	private fun atRest(scenario: ActivityScenario<GpuiActivity>): Boolean {
		val top = { onActivity(scenario) { activity -> slots(activity).firstOrNull()?.let { it.getChildAt(0) to it.top } } }
		val before = top()
		SystemClock.sleep(100)
		return before == top()
	}

	/** The views that the list has for the rows in sight, each of which holds the views of a row or nothing. */
	private fun slots(activity: GpuiActivity): List<ViewGroup> {
		val list = list(activity)
		return (0 until list.childCount).map { list.getChildAt(it) as ViewGroup }
	}

	/** The view of the list, which is the last in the app's root. */
	private fun list(activity: GpuiActivity): ViewGroup {
		val root = host(activity.findViewById(android.R.id.content)).getChildAt(0) as ViewGroup
		return root.getChildAt(root.childCount - 1) as ViewGroup
	}

	/** The app's view, which is [view] or the first in it at some depth. */
	private fun host(view: View): GpuiView = view as? GpuiView ?: host((view as ViewGroup).getChildAt(0))

	/**
	 * Swipes a finger from the middle of [from] to the middle of [to] and lifts it. The events say
	 * that it took a twentieth of a second, however long the app takes over each of them: a finger
	 * that has stayed where it is for a while flings nothing when it lifts.
	 */
	private fun fling(from: Text, to: Text) {
		val moves = 5
		val down = SystemClock.uptimeMillis()
		for (step in 0..moves + 1) {
			val action = when (step) {
				0 -> MotionEvent.ACTION_DOWN
				moves + 1 -> MotionEvent.ACTION_UP
				else -> MotionEvent.ACTION_MOVE
			}
			val moved = minOf(step, moves).toFloat() / moves
			val x = from.bounds.exactCenterX() + (to.bounds.exactCenterX() - from.bounds.exactCenterX()) * moved
			val y = from.bounds.exactCenterY() + (to.bounds.exactCenterY() - from.bounds.exactCenterY()) * moved
			val event = MotionEvent.obtain(down, down + 10L * step, action, x, y, 0)
			event.source = InputDevice.SOURCE_TOUCHSCREEN
			InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
			event.recycle()
		}
	}
}
