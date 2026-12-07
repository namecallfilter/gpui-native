package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens the screens of the gallery's top app bars, each a modal overlay with a bar over a page of lines, or a list of
 * them, that starts under the bar. Each bar has a close button and a search action, whose clicks a line under the
 * gallery's buttons counts. A test scrolls the page or the list a step at a time and waits until the bar is as tall as
 * that leaves it, which is the safe area's top and the rows of the bar that are left.
 */
@RunWith(AndroidJUnit4::class)
class TopAppBarsTest {
	@Test
	fun aBarThatEntersAlwaysLeavesAsFarAsThePageScrollsDownAndComesBackAsSoonAsItScrollsUp() {
		show("Centered, enter always") {
			awaitBar("the page's first line starts under the bar", 64f, ::underTheBar)
			for (step in 1..3) {
				scroll(STEP) { page(it) }
				awaitBar("the bar is out as far as the page scrolled down", 64f - step * STEP)
			}
			scroll(-STEP) { page(it) }
			awaitBar("the bar comes back as soon as the page scrolls up", 64f - 2 * STEP)
			scroll(5 * STEP) { page(it) }
			awaitBar("the bar is all out", 0f)
		}
	}

	@Test
	fun theMediumBarCollapsesToItsTopRowAndScreenReadersReadItsTopTitleFromHalfWay() {
		show("Medium, exit until collapsed") {
			awaitBar("the medium bar with a subtitle is expanded", 136f)
			asAScreenReader {
				awaitTitle("a screen reader reads the title of the lower row", inTopRow = false)
				scroll(24f) { page(it) }
				awaitBar("the lower row collapses as far as the page scrolled", 112f)
				awaitTitle("before the bar has collapsed half way", inTopRow = false)
				scroll(24f) { page(it) }
				awaitBar("and on", 88f)
				awaitTitle("and the title of the top row once it has", inTopRow = true)
			}
			scroll(5 * STEP) { page(it) }
			awaitBar("the bar keeps its top row", 64f)
		}
	}

	@Test
	fun aBarOverAListLeavesAsTheListScrollsDownAndComesBackAsSoonAsItScrollsUp() {
		show("List, enter always") {
			awaitBar("the bar over the list is in", 64f, ::underTheBar)
			for (step in 1..2) {
				scroll(STEP) { list(it) }
				awaitBar("the bar is out as far as the list scrolled down", 64f - step * STEP)
			}
			scroll(-STEP) { list(it) }
			awaitBar("the bar comes back as soon as the list scrolls up", 64f - STEP)
		}
	}

	@Test
	fun theBarsSearchActionTakesATouchAndItsCloseButtonClosesTheScreen() {
		show("Small, pinned") { scenario ->
			tap(onScreen(scenario, "Search"))
			texts(scenario) { texts -> texts.any { it.text == "Searches: 2" } }
			tap(onScreen(scenario, "Close"))
			texts(scenario, { activity -> elementOrNull(activity, "Pinned") == null }) { true }
		}
	}

	/**
	 * Chooses the gallery's top app bars, opens the screen that the button labelled [button] opens, clicks its search
	 * action once as an accessibility service does and has [check] the screen. The app links the value that a bar that
	 * enters always collapses by to the page in the batch after the one that shows the bar, as it renders that one, and
	 * takes the click after both, so the host has the value once it shows the click counted.
	 */
	private fun show(button: String, check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Top app bars")
			tap(texts(scenario) { texts -> texts.any { it.text == button } }.first { it.text == button })
			texts(scenario, { activity -> elementOrNull(activity, "Line 1") != null }) { true }
			now { activity -> described(activity, "Search").performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null) }
			texts(scenario) { texts -> texts.any { it.text == "Searches: 1" } }
			check(scenario)
		}
	}

	/** Scrolls the view that [scrolled] finds by [dp] on the main thread, as a finger would. */
	private fun scroll(dp: Float, scrolled: (GpuiActivity) -> View) {
		now { activity -> scrolled(activity).scrollBy(0, (dp * DP).roundToInt()) }
	}

	/**
	 * Waits until the bar is as tall as the safe area's top and [rows] dp under it, which is [what], and [also] holds. It
	 * reads the activity [now], as a bar that a scroll moves is laid out on the frames that follow.
	 */
	private fun awaitBar(what: String, rows: Float, also: (GpuiActivity) -> Boolean = { true }) {
		var last = ""
		try {
			await(what) {
				now { activity ->
					val bar = onScreen(bar(activity))
					val top = insets(bar(activity), SAFE).top
					last = "the bar is ${bar.height()} px tall under a safe area ${top} px tall"
					abs(bar.height() - top - rows * DP) <= 1.5f && bar.top == 0 && also(activity)
				}
			}
		} catch (failed: IllegalStateException) {
			throw AssertionError("$what: $last, not ${rows * DP} px under it", failed)
		}
	}

	/** Waits until the one title that the tests' own service reads is the top row's if [inTopRow], or the lower row's. */
	private fun awaitTitle(what: String, inTopRow: Boolean) {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		await(what) {
			val read = automation.rootInActiveWindow?.let { titles(it) }.orEmpty()
			val rowBottom = now { activity -> insets(bar(activity), SAFE).top + 64f * DP }
			read.size == 1 && (read.single().centerY() < rowBottom) == inTopRow
		}
	}

	/** Where each node at or under [node] that shows the medium bar's title is on the screen. */
	private fun titles(node: AccessibilityNodeInfo): List<Rect> {
		val here = if (node.text?.toString() == MEDIUM_TITLE) listOf(Rect().also(node::getBoundsInScreen)) else emptyList()
		return here + (0 until node.childCount).flatMap { index -> node.getChild(index)?.let(::titles).orEmpty() }
	}

	/** The view of the bar: the one around its close button that is in the screen, which is as large as the window. */
	private fun bar(activity: GpuiActivity): View {
		val screen = activity.findViewById<View>(android.R.id.content).height
		return generateSequence(described(activity, "Close")) { it.parent as? View }.takeWhile { it.height < screen }.last()
	}

	/** The view of the screen's page, which is beside the bar. */
	private fun page(activity: GpuiActivity): View = views(bar(activity).parent as View).single { it is NestedScrollView }

	/** The view of the screen's list, which is beside the bar. */
	private fun list(activity: GpuiActivity): View = views(bar(activity).parent as View).single { it is RecyclerView }

	/** Whether the screen's first line starts where the bar ends, give or take the pixel that each rounds to. */
	private fun underTheBar(activity: GpuiActivity): Boolean =
		abs(onScreen(element(activity, "Line 1")).top - onScreen(bar(activity)).bottom) <= 1

	private companion object {
		/** How far each step of a scroll goes, in dp. */
		const val STEP = 16f

		const val MEDIUM_TITLE = "Exit until collapsed"

		/** What the bar is under at the top of the window. */
		val SAFE = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()

		/** How many pixels a dp is on the screen the tests run on. */
		val DP = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
	}
}
