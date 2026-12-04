package io.github.namecallfilter.gpui.examples

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeedTest {
	@Test
	fun aNewPostComesInSightAtTheTopOfAFeedThatIsAtItsTop() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val start = started(scenario)

			tap(start[NEW])

			val rows = shown(scenario) { it.count == start.count + 1 }.rows
			assertTrue("${rows[0].text} is newer than ${start.rows[0].text}", rows[0].number > start.rows[0].number)
			assertEquals(start.rows[0].text, rows[1].text)
			assertFalse(onActivity(scenario) { list(it).canScrollVertically(-1) })
		}
	}

	@Test
	fun aNewPostLeavesAFeedThatIsScrolledALittleWhereItIs() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val start = started(scenario)
			scenario.onActivity { list(it).scrollBy(0, 30) }
			val reading = shown(scenario) { it.rows[0].bounds != start.rows[0].bounds }.rows

			tap(start[NEW])

			val after = shown(scenario) { it.count == start.count + 1 }.rows
			assertEquals(reading, after)
		}
	}

	@Test
	fun thePostAtTheTopOfThoseInSightIsHiddenAndTheOnesUnderItStayWhereTheyAre() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val start = started(scenario)
			scenario.onActivity { list(it).scrollBy(0, 2_050) }
			shown(scenario) { it.rows[0].text != start.rows[0].text }
			// The post that goes is a tall one, and the one before it is not: a feed that kept that one
			// where the tall one was would move the ones under it.
			scenario.onActivity { activity ->
				val slots = slots(activity)
				val tall = slots.maxOf { it.height }
				list(activity).scrollBy(0, slots.first { it.top > 0 && it.height == tall }.top)
			}
			val reading = shown(scenario) { true }.rows

			tap(start[HIDE])

			val after = shown(scenario) { it.count == start.count - 1 }.rows
			assertFalse("${reading[0].text} is hidden", after.any { it.text == reading[0].text })
			assertEquals(reading.drop(1), after.filter { it.bounds.top >= reading[1].bounds.top })
		}
	}

	@Test
	fun postsThatAreShownStayWhereTheyAreAsTheOnesAboveThemComeToBeShown() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val start = started(scenario)
			scenario.onActivity { list(it).scrollBy(0, 20_000) }
			shown(scenario) { it.rows[0].text != start.rows[0].text }

			// The feed has views for about as many posts above the ones in sight as it has in sight.
			val (blanks, post, top) = onActivity(scenario) { activity ->
				val list = list(activity)
				list.scrollBy(0, -list.height * 3 / 2)
				val slots = slots(activity)
				val shown = slots.first { it.childCount > 0 }
				Triple(slots.count { it.childCount == 0 }, shown.getChildAt(0), shown.top)
			}
			assertTrue("the feed shows a blank for a post it has no views for", blanks > 0)

			shown(scenario) { true }
			assertEquals(top, onActivity(scenario) { (post.parent as View).top })
		}
	}

	/** How many posts the screen says the feed has. */
	private val List<Text>.count: Int get() = this[0].text.removeSuffix(" posts").toInt()

	/** The posts among the texts of the screen, which come after the count and the labels of the buttons. */
	private val List<Text>.rows: List<Text> get() = drop(3)

	private val Text.number: Int get() = text.removePrefix("Post ").toInt()

	/**
	 * The texts in sight with the feed at its top. The app keeps its state from one activity to the
	 * next, so the feed has the posts that the test before left it, and is where that test scrolled
	 * it to. The feed is scrolled to its top once it shows the posts it was left at: until then the
	 * host puts it back where the app says it is.
	 */
	private fun started(scenario: ActivityScenario<GpuiActivity>): List<Text> {
		shown(scenario) { true }
		scenario.onActivity { list(it).scrollBy(0, -3_000_000) }
		return texts(scenario, { rowsShown(it) && !list(it).isLayoutRequested && !list(it).canScrollVertically(-1) }) {
			it.size > 3
		}
	}

	/**
	 * The texts in sight once [ready] accepts them and the feed has posts in sight, each of which is
	 * shown and none a blank, where the feed was last laid out.
	 */
	private fun shown(scenario: ActivityScenario<GpuiActivity>, ready: (List<Text>) -> Boolean): List<Text> =
		texts(scenario, { rowsShown(it) && !list(it).isLayoutRequested }) { it.size > 3 && ready(it) }

	private companion object {
		const val NEW = 1
		const val HIDE = 2
	}
}
