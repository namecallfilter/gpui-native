package io.github.namecallfilter.gpui.examples

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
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

	@Test
	fun aNewActivityShowsTheListWhereItWasScrolledTo() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			started(scenario)
			scenario.onActivity { list(it).scrollBy(0, 20_050) }
			val before = shown(scenario) { it.rows.first().text != "Row 0" }.rows

			scenario.recreate()

			val after = texts(scenario, { rowsShown(it) && !list(it).isLayoutRequested }) { it.size > 2 }.rows
			assertEquals(before, after)
		}
	}

	/** The rows among the texts of the screen, which come after what was clicked and the button's label. */
	private val List<Text>.rows: List<Text> get() = drop(2)

	/**
	 * The texts in sight with the list long and at its first row. The app keeps its state from one
	 * activity to the next, so the list is as long as the test before left it, and where that test
	 * scrolled it to. The list is scrolled to its top once it shows the rows it was left at: until
	 * then the host puts it back where the app says it is.
	 */
	private fun started(scenario: ActivityScenario<GpuiActivity>): List<Text> {
		val start = shown(scenario) { true }
		if (start[1].text != "Show 5 rows") tap(start[1])
		scenario.onActivity { list(it).scrollBy(0, -3_000_000) }
		return shown(scenario) { it[1].text == "Show 5 rows" && it.rows.first().text == "Row 0" }
	}

	/**
	 * The texts in sight once [ready] accepts them and the list has rows in sight, each of which is
	 * shown and none a blank.
	 */
	private fun shown(scenario: ActivityScenario<GpuiActivity>, ready: (List<Text>) -> Boolean): List<Text> =
		texts(scenario, ::rowsShown) { it.size > 2 && ready(it) }
}
