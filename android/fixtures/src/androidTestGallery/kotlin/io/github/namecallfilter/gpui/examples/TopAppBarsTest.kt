package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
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
	fun theMediumBarCollapsesToItsTopRowAndScreenReadersReadItAsOneLabelHoweverFarItHasCollapsed() {
		show("Medium, exit until collapsed") {
			awaitBar("the medium bar with a subtitle is expanded, its lower title whole", 136f, ::lowerTitleWhole)
			asAScreenReader {
				awaitLabel("a screen reader reads the bar as its title and subtitle")
				scroll(48f) { page(it) }
				awaitBar("the lower row collapses as far as the page scrolled", 88f)
				awaitLabel("and still does past half way")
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
	fun aMediumBarOverAListThatOpensAtItsEndIsCollapsedFromItsFirstFrameAndExpandsAsTheListComesBackToItsStart() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Top app bars")
			val button = texts(scenario) { texts -> texts.any { it.text == CHAT } }.first { it.text == CHAT }
			// How tall the bar is under the safe area, in px, on each frame drawn with it.
			val drawn = ArrayList<Int>()
			now { activity ->
				activity.window.decorView.viewTreeObserver.addOnDrawListener {
					val closes = ArrayList<View>()
					activity.findViewById<View>(android.R.id.content)
						.findViewsWithText(closes, "Close", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
					if (closes.isNotEmpty()) drawn += bar(activity).let { it.height - insets(it, SAFE).top }
				}
			}
			tap(button)
			texts(scenario, { activity -> elementOrNull(activity, "Line $LINES") != null }) { true }
			awaitBar("the bar over the list at its last line is collapsed", 64f)
			val frames = now { drawn.toList() }
			check(frames.isNotEmpty() && frames.all { abs(it - 64f * DP) <= 1.5f }) {
				"the bar is drawn ${frames.joinToString()} px tall under the safe area, not ${64f * DP} px"
			}
			now { list(it).scrollBy(0, -3_000_000) }
			texts(scenario, { activity -> elementOrNull(activity, "Line 1") != null }) { true }
			awaitBar("the bar expands as the list comes back to its first line", 112f, ::underTheBar)
			scroll(STEP) { list(it) }
			awaitBar("the bar collapses as far as the list scrolled from its start", 112f - STEP)
		}
	}

	@Test
	fun aListThatOpensShowsEachRowInSightFromItsFirstFrame() {
		for (screen in listOf("List, enter always", CHAT)) {
			ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
				choose("Top app bars")
				val button = texts(scenario) { texts -> texts.any { it.text == screen } }.first { it.text == screen }
				// For each frame drawn with the screen: whether its list shows each row in sight.
				val drawn = ArrayList<Boolean>()
				now { activity ->
					activity.window.decorView.viewTreeObserver.addOnDrawListener {
						if (describedOrNull(activity, "Close") != null) drawn += rows(activity).let { it.isNotEmpty() && it.all { row -> row.childCount > 0 } }
					}
				}
				tap(button)
				await("the list of $screen shows its rows") { now { activity -> drawn.lastOrNull() == true } }
				val frames = now { drawn.toList() }
				check(frames.isNotEmpty() && frames.all { it }) { "the list of $screen showed blanks in the frames $frames" }
			}
		}
	}

	@Test
	fun aMediumBarOverAListFollowsTheRoomUnderItAsTheRoomsViewsComeAfterAJumpToTheListsStart() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Top app bars")
			val button = texts(scenario) { texts -> texts.any { it.text == CHAT } }.first { it.text == CHAT }
			tap(button)
			texts(scenario, { activity -> elementOrNull(activity, "Line $LINES") != null }) { true }
			now { list(it).scrollBy(0, -3_000_000) }
			awaitBar("the bar expands as the list comes back to its first line, every row shown", 112f) { activity ->
				rows(activity).all { it.childCount > 0 }
			}
			// A screen and a half on, the list lets go of the views of the room and the first lines, and keeps those of the
			// lines after them, so a jump back shows blanks for the room and the first lines over lines that are shown.
			now { list(it).let { list -> list.scrollBy(0, list.height * 3 / 2) } }
			now { activity ->
				list(activity).scrollBy(0, -3_000_000)
				val rows = rows(activity)
				check(rows.first().childCount == 0 && rows.last().childCount > 0) {
					"right after the jump, the room is a blank over lines that are shown"
				}
			}
			// The lines that are shown stay where they are as the views of the room come, taller than its blank, so the room
			// grows up past the list's top and the list is further into it than the bar collapses, with no scroll.
			awaitBar("the bar collapses as far as the room's views take the list into it", 64f) {
				elementOrNull(it, "Line 1") != null
			}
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
					val tall = abs(bar.height() - top - rows * DP) <= 1.5f && bar.top == 0
					last = if (tall) {
						"the bar is as tall as that, but the rest does not hold"
					} else {
						"the bar is ${bar.height()} px tall under a safe area $top px tall, not ${rows * DP} px under it"
					}
					tall && also(activity)
				}
			}
		} catch (failed: IllegalStateException) {
			throw AssertionError("$what: $last", failed)
		}
	}

	/** Waits until the tests' own service reads [LABEL] on a node as large as the bar, and neither row's title. */
	private fun awaitLabel(what: String) {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		await(what) {
			val read = automation.rootInActiveWindow?.let(::nodes).orEmpty()
			val labelled = read.filter { it.contentDescription?.toString() == LABEL }
			val bar = now { activity -> onScreen(bar(activity)) }
			labelled.size == 1 && Rect().also(labelled.single()::getBoundsInScreen) == bar &&
				read.none { it.text?.toString() == MEDIUM_TITLE }
		}
	}

	private fun nodes(node: AccessibilityNodeInfo): List<AccessibilityNodeInfo> =
		listOf(node) + (0 until node.childCount).flatMap { index -> node.getChild(index)?.let(::nodes).orEmpty() }

	/** The view of the bar: the one around its close button that is in the screen, which is as large as the window. */
	private fun bar(activity: GpuiActivity): View {
		val screen = activity.findViewById<View>(android.R.id.content).height
		return generateSequence(described(activity, "Close")) { it.parent as? View }.takeWhile { it.height < screen }.last()
	}

	/** The view of the screen's page, which is beside the bar. */
	private fun page(activity: GpuiActivity): View = views(bar(activity).parent as View).single { it is NestedScrollView }

	/** The view of the screen's list, which is beside the bar. */
	private fun list(activity: GpuiActivity): View = views(bar(activity).parent as View).single { it is RecyclerView }

	/**
	 * The views that the list has for the rows in sight, from the top, each holding the views of its row or, as a blank,
	 * none.
	 */
	private fun rows(activity: GpuiActivity): List<ViewGroup> =
		(list(activity) as ViewGroup).let { list -> (0 until list.childCount).map { list.getChildAt(it) as ViewGroup } }

	/**
	 * Whether the lower row's title starts no higher than the row, under the safe area's top and the top row's 64 dp,
	 * give or take a pixel, so that none of it is cut off.
	 */
	private fun lowerTitleWhole(activity: GpuiActivity): Boolean {
		val bar = bar(activity)
		val titles = views(bar).filter { it !is ViewGroup && it.createAccessibilityNodeInfo().text?.toString() == MEDIUM_TITLE }
		val row = onScreen(bar).top + insets(bar, SAFE).top + 64f * DP
		return onScreen(titles.maxBy { onScreen(it).top }).top >= row - 1
	}

	/** Whether the screen's first line, whose text is in its middle, starts where the bar ends, give or take the pixel that each rounds to. */
	private fun underTheBar(activity: GpuiActivity): Boolean =
		abs(onScreen(textView(activity, "Line 1")).exactCenterY() - LINE / 2 * DP - onScreen(bar(activity)).bottom) <= 1.5f

	private companion object {
		/** How far each step of a scroll goes, in dp. */
		const val STEP = 16f

		/** How tall each line is, in dp. */
		const val LINE = 48f

		const val MEDIUM_TITLE = "Exit until collapsed"

		const val CHAT = "Chat, exit until collapsed"

		/** How many lines the chat's list has under the room for the bar. */
		const val LINES = 60

		/** What the medium bar is labelled for accessibility services: its title and its subtitle. */
		const val LABEL = "$MEDIUM_TITLE, Medium"

		/** What the bar is under at the top of the window. */
		val SAFE = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()

		/** How many pixels a dp is on the screen the tests run on. */
		val DP = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
	}
}
