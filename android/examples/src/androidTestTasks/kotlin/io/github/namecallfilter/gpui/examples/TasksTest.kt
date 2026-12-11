package io.github.namecallfilter.gpui.examples

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

/** How many places "Move" moves the top task down in `examples/tasks`. */
private const val MOVED_BY = 2

/** How many times as long as their own the list's animations take, so that a test sees them run. */
private const val SLOWER = 10

@RunWith(AndroidJUnit4::class)
class TasksTest {
	@Test
	fun aRemovedTaskFadesWhereItWasHiddenFromServicesAndThenGoes() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val tasks = started(scenario)
			val top = tasks.first()
			val slot = onActivity(scenario) { slotOf(it, top) }
			withAnimators(scenario, SLOWER) {
				onActivity(scenario) { click(it, "Remove") }

				await("$top to fade") { now { slot.alpha < 1f } }
				assertSame("$top is drawn as it fades", slot, now { slotOf(it, top) })
				assertEquals("$top fades where it was", 0, now { slot.top })
				assertFalse("services are not told of $top as it fades", top in asAScreenReader { accessibleTexts() })

				await("$top to go") { now { textViewOrNull(it, top) == null } }
			}
			await("the tasks to settle") { onActivity(scenario) { settled(it) } }
			assertEquals("the tasks below move up in its place", tasks.drop(1), onActivity(scenario) { order(it) }.take(tasks.size - 1))
		}
	}

	@Test
	fun aMovedTaskKeepsItsViewsAndSlidesToItsPlace() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val tasks = started(scenario)
			val top = tasks.first()
			val text = onActivity(scenario) { textView(it, top) }
			val place = onActivity(scenario) { slotOf(it, tasks[MOVED_BY]).top }
			withAnimators(scenario, SLOWER) {
				onActivity(scenario) { click(it, "Move") }

				await("$top to slide") { now { slotOf(it, top).translationY != 0f } }
				await("$top to come to its place") { now { slotOf(it, top).let { slot -> slot.translationY == 0f && slot.top == place } } }
			}
			await("the tasks to settle") { onActivity(scenario) { settled(it) } }
			assertSame("$top keeps its views", text, onActivity(scenario) { textView(it, top) })
			val moved = tasks.drop(1).take(MOVED_BY) + top + tasks.drop(MOVED_BY + 1)
			assertEquals("the tasks it passes move up a place", moved, onActivity(scenario) { order(it) }.take(tasks.size))
		}
	}

	@Test
	fun changesMadeWhileTheListAnimatesSettleInTheirOrder() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val tasks = started(scenario)
			withAnimators(scenario, SLOWER) {
				// The clicks come one after another, each while the list animates the changes before it.
				for (change in listOf("Add", "Move", "Remove", "Add", "Move")) now { click(it, change) }

				// The first task that "Add" adds is moved, the top task removed, and the second added task moved after it.
				await("the changes to settle") {
					now { activity -> !(list(activity) as RecyclerView).isAnimating && order(activity).let { it.size > 3 && it[0] == tasks[1] && it[3] == tasks[2] } }
				}
			}
			await("the tasks to settle") { onActivity(scenario) { settled(it) } }
			val order = onActivity(scenario) { order(it) }
			val added = order[1].removePrefix("Task ").toInt()
			assertFalse("${order[1]} was added", order[1] in tasks)
			assertEquals(
				"the tasks are in the order the changes leave them",
				(listOf(tasks[1], "Task $added", "Task ${added + 1}") + tasks.drop(2)).take(tasks.size),
				order.take(tasks.size),
			)
			assertNull("${tasks[0]} has gone", onActivity(scenario) { textViewOrNull(it, tasks[0]) })
		}
	}

	/**
	 * The tasks in sight once the list shows them at its top. The app keeps its tasks from one activity to the next, so
	 * they are as the test before left them.
	 */
	private fun started(scenario: ActivityScenario<GpuiActivity>): List<String> {
		await("the tasks to be shown") { onActivity(scenario) { rowsShown(it) } }
		scenario.onActivity { list(it).scrollBy(0, -3_000_000) }
		await("the list to be at its top") { onActivity(scenario) { settled(it) && slots(it).minOf(View::getTop) == 0 } }
		return onActivity(scenario) { order(it) }
	}

	/** Whether the list animates nothing, and shows each task in sight where its slot is laid out. */
	private fun settled(activity: GpuiActivity) =
		!(list(activity) as RecyclerView).isAnimating && rowsShown(activity) && slots(activity).all { it.alpha == 1f && it.translationY == 0f }

	/** The slot that shows [task]. */
	private fun slotOf(activity: GpuiActivity, task: String): ViewGroup {
		val list = list(activity)
		var view = textView(activity, task)
		while (view.parent !== list) view = view.parent as View
		return view as ViewGroup
	}

	/** The tasks that the list's slots show, from the top. */
	private fun order(activity: GpuiActivity): List<String> = slots(activity).sortedBy(View::getTop).mapNotNull(::taskIn)

	/** The task that [view] shows, if any. */
	private fun taskIn(view: View): String? =
		if (view is ViewGroup) {
			(0 until view.childCount).firstNotNullOfOrNull { taskIn(view.getChildAt(it)) }
		} else {
			view.createAccessibilityNodeInfo().text?.toString()
		}
}
