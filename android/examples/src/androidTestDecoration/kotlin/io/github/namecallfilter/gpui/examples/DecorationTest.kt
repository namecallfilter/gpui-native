package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.roundToInt

/**
 * Reads the screen, since a box's shadows are drawn by its parent, and a view's own drawing, as
 * [Drawn] reads it, has neither them nor its fading.
 */
@RunWith(AndroidJUnit4::class)
class DecorationTest {
	@Test
	fun theScreensShadowIsDrawnInTheWindowBesideIt() {
		show { scenario ->
			// The screen is as wide as what is in it, which can reach past the right of a narrow window.
			val height = onActivity(scenario) { activity ->
				val screen = screen(activity)
				(screen.height / screen.resources.displayMetrics.density).toInt()
			}
			awaitShown(scenario, BLUE, -3, height / 2, view = ::screen)
		}
	}

	@Test
	fun aBorderIsDrawnInsideTheRoundedCornersOfItsBox() {
		show { scenario ->
			awaitShown(scenario, WHITE, 0, 0) { element(it, "Border") }
			awaitShown(scenario, BLUE, 50, 1) { element(it, "Border") }
			awaitShown(scenario, BLUE, 98, 30) { element(it, "Border") }
			awaitShown(scenario, BLUE, 50, 58) { element(it, "Border") }
			awaitShown(scenario, BLUE, 1, 30) { element(it, "Border") }
			awaitShown(scenario, GRAY, 50, 50) { element(it, "Border") }
			// Inside the border, a corner is rounded by its radius less the border's width.
			awaitShown(scenario, GRAY, 88, 48) { element(it, "Border") }
		}
	}

	@Test
	fun aBorderIsDrawnOverWhatReachesUnderIt() {
		show { scenario ->
			awaitShown(scenario, RED, 2, 30) { element(it, "Over") }
			awaitShown(scenario, RED, 50, 38) { element(it, "Over") }
			awaitShown(scenario, GREEN, 50, 30) { element(it, "Over") }
		}
	}

	/**
	 * A gap leaves no ink along its edge, whichever edge it is on, and takes the arc of a corner it reaches, but no
	 * straight part of another edge. The bottom box's gap runs past its edge's right end, and the left box's starts at its
	 * edge's top end. The bottom box is taller than it is wide, so that its edge ends short of where a side's would.
	 */
	@Test
	fun aGapInABorderTakesItsEdgeAndTheArcOfACornerItReachesButNotTheOtherEdge() {
		show { scenario ->
			awaitShown(scenario, WHITE, 38, 16) { element(it, "Right gap") }
			awaitShown(scenario, BLUE, 38, 28) { element(it, "Right gap") }
			awaitShown(scenario, BLUE, 1, 16) { element(it, "Right gap") }
			awaitShown(scenario, WHITE, 28, 46) { element(it, "Bottom gap") }
			awaitShown(scenario, WHITE, 38, 41) { element(it, "Bottom gap") }
			awaitShown(scenario, BLUE, 38, 39) { element(it, "Bottom gap") }
			awaitShown(scenario, BLUE, 10, 46) { element(it, "Bottom gap") }
			awaitShown(scenario, WHITE, 1, 14) { element(it, "Left gap") }
			awaitShown(scenario, WHITE, 1, 6) { element(it, "Left gap") }
			awaitShown(scenario, BLUE, 8, 1) { element(it, "Left gap") }
			awaitShown(scenario, BLUE, 1, 24) { element(it, "Left gap") }
		}
	}

	/**
	 * A click slides the right box's gap 8 dp down its edge, which changes nothing but where the gap starts, and the
	 * screen shows the gap where it now is and the edge's ink where the gap was. Another click slides it back.
	 */
	@Test
	fun aGapThatSlidesAlongItsEdgeIsDrawnWhereItNowIs() {
		show { scenario ->
			// The app keeps the gap where the last activity left it. The box alone draws nothing in a gap.
			onActivity(scenario) {
				if (Drawn(element(it, "Right gap")).at(38, 28) == Color.TRANSPARENT) click(it, "Right gap")
			}
			awaitShown(scenario, BLUE, 38, 28) { element(it, "Right gap") }

			onActivity(scenario) { click(it, "Right gap") }
			awaitShown(scenario, WHITE, 38, 28) { element(it, "Right gap") }
			awaitShown(scenario, BLUE, 38, 12) { element(it, "Right gap") }

			onActivity(scenario) { click(it, "Right gap") }
			awaitShown(scenario, WHITE, 38, 12) { element(it, "Right gap") }
			awaitShown(scenario, BLUE, 38, 28) { element(it, "Right gap") }
		}
	}

	@Test
	fun roundedCornersCutWhatIsInTheirBox() {
		show { scenario ->
			awaitShown(scenario, WHITE, 2, 2) { element(it, "Round") }
			awaitShown(scenario, WHITE, 77, 2) { element(it, "Round") }
			awaitShown(scenario, WHITE, 77, 77) { element(it, "Round") }
			awaitShown(scenario, WHITE, 2, 77) { element(it, "Round") }
			awaitShown(scenario, GREEN, 40, 60) { element(it, "Round") }
			awaitShown(scenario, WHITE, 3, 3) { element(it, "Corner") }
			// A corner is rounded by no more than half of the shorter side of its box.
			awaitShown(scenario, GREEN, 14, 14) { element(it, "Corner") }
			awaitShown(scenario, GREEN, 77, 3) { element(it, "Corner") }
			awaitShown(scenario, GREEN, 3, 77) { element(it, "Corner") }
		}
	}

	@Test
	fun aShadowIsTheBoxMovedAndGrownUnderIt() {
		show { scenario ->
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Sharp") }
			awaitShown(scenario, GRAY, 20, 50) { element(it, "Sharp") }
			awaitShown(scenario, GRAY, 45, 20) { element(it, "Sharp") }
			awaitShown(scenario, Color.BLACK, -2, 20) { element(it, "Spread") }
			awaitShown(scenario, Color.BLACK, 20, 42) { element(it, "Spread") }
			awaitShown(scenario, GRAY, -6, 20) { element(it, "Spread") }
		}
	}

	/**
	 * The middles of the second and the sixth dp past the left edge of a shadow blurred with a standard deviation of
	 * 4 dp may be any gray, out of [GRAY]'s 221, from what API 29 draws there to what API 37 draws, and a few levels
	 * past them. API 37 blurs the edge by a Gaussian, and API 29 draws the same blur about half a pixel further out.
	 * At density 2.625 the pixels read are a little off the middles. Wrong standard deviations fall outside the
	 * ranges: the narrowest at both dp, and the others at the sixth.
	 *
	 * | Blur                                                          | Density 1 | Density 2.625 |
	 * |---------------------------------------------------------------|-----------|---------------|
	 * | API 37                                                        | 143, 202  | 140, 203      |
	 * | API 29                                                        | 130, 195  | not measured  |
	 * | Taken as Android's radius: 2.81 dp at density 1, 2.5 at 2.625 | 156, 215  | 156, 218      |
	 * | 3.5 dp                                                        | 147, 208  | 143, 208      |
	 * | 5 dp                                                          | 137, 191  | 134, 191      |
	 */
	@Test
	fun aBlurredShadowFadesOverThreeOfItsStandardDeviations() {
		show { scenario ->
			awaitGray(scenario, 127..146, -2, 20) { element(it, "Blurred") }
			awaitGray(scenario, 193..206, -6, 20) { element(it, "Blurred") }
			awaitShown(scenario, GRAY, -14, 20, tolerance = 2) { element(it, "Blurred") }
		}
	}

	@Test
	fun aShadowIsDrawnUnderABoxWithNothingElse() {
		show { scenario ->
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Bare") }
		}
	}

	@Test
	fun aShadowThatTheAppTakesAwayAndGivesBackGoesAndComesBack() {
		show { scenario ->
			// The button is outside the gray area: a new label in the area would lay it out, which
			// draws it again whether or not the shadow's change does.
			if (texts(scenario) { true }.any { it.text == "Raise" }) toggle(scenario, "Raise", "Lower")
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Raised") }

			toggle(scenario, "Lower", "Raise")
			awaitShown(scenario, GRAY, 20, 45) { element(it, "Raised") }

			toggle(scenario, "Raise", "Lower")
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Raised") }
		}
	}

	@Test
	fun aShadowIsDrawnPastWhereItsBoxsParentEnds() {
		show { scenario ->
			// The box is 30 dp tall, and its parent ends 40 dp below its top and the shadow 50 dp below it.
			awaitShown(scenario, Color.BLACK, 20, 35) { element(it, "Past") }
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Past") }
			awaitShown(scenario, WHITE, 20, 53) { element(it, "Past") }
		}
	}

	@Test
	fun aShadowPastTheEndOfWhatScrollsItIsCutWhereItsScrollingBoxEnds() {
		show { scenario ->
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Scrolled") }
			awaitShown(scenario, GRAY, 20, 50) { element(it, "Scrolled") }
		}
	}

	@Test
	fun aViewInABoxThatScrollsButHasNothingToScrollKeepsATouchThatMovesUpAndDown() {
		show { scenario ->
			val actions = mutableListOf<Int>()
			// The box takes the touch, as a view that a finger presses or drags does.
			scenario.onActivity { activity -> element(activity, "Scrolled").setOnTouchListener { _, event -> actions += event.actionMasked; true } }
			val text = texts(scenario) { true }.single { it.text == "Scrolled" }
			val slop = onActivity(scenario) { ViewConfiguration.get(it).scaledTouchSlop }
			val moved = text.copy(bounds = Rect(text.bounds).apply { offset(0, 2 * slop) })
			val down = SystemClock.uptimeMillis()
			touch(text, MotionEvent.ACTION_DOWN, down)
			touch(moved, MotionEvent.ACTION_MOVE, down)
			touch(moved, MotionEvent.ACTION_UP, down)
			assertEquals(
				listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP),
				onActivity(scenario) { actions.toList() },
			)
		}
	}

	@Test
	fun aBorderStaysOnItsBoxWhileTheBoxScrollsWhatIsInIt() {
		show { scenario ->
			val scrolled = onActivity(scenario) { activity ->
				val scrolling = bordered(activity)
				scrolling.scrollTo(0, (20 * activity.resources.displayMetrics.density).roundToInt())
				scrolling.scrollY
			}
			assertTrue("the box scrolled $scrolled pixels", scrolled > 0)
			// The green band at the top of what the box scrolls leaves this dp once the scroll is shown.
			awaitShown(scenario, GRAY, 150, 10, view = ::bordered)
			awaitShown(scenario, BLUE, 150, 1, view = ::bordered)
			awaitShown(scenario, BLUE, 150, 58, view = ::bordered)
		}
	}

	@Test
	fun aListRowTakesUpItsMarginAndCastsItsShadowIntoIt() {
		show { scenario ->
			val next = onActivity(scenario) { Frame(element(it, "Next row").parent as View) }
			assertTrue("the next row's frame in the list is $next", next.isDp(0, 52, 300, 52))
			awaitShown(scenario, Color.BLACK, 20, 45) { element(it, "Top row") }
			awaitShown(scenario, GRAY, 20, 50) { element(it, "Top row") }
		}
	}

	@Test
	fun aListsRowsTurnBlueWhileAKeyboardFocusesTheList() {
		show { scenario ->
			leaveTouchMode(scenario)
			try {
				scenario.onActivity { activity ->
					val list = element(activity, "Top row").parent.parent as View
					assertTrue("the list takes focus", list.requestFocus())
				}
				awaitShown(scenario, BLUE, 290, 20) { element(it, "Top row") }
			} finally {
				// Out of touch mode, the next test's window would focus its first view that takes focus and draw
				// Android's highlight over it.
				InstrumentationRegistry.getInstrumentation().setInTouchMode(true)
			}
		}
	}

	@Test
	fun aFadedBoxIsDrawnWithItsShadowAtHalfAndAClickShowsThemWhole() {
		show { scenario ->
			val faded = texts(scenario) { true }.any { it.text == "Faded" }
			if (!faded) toggle(scenario, "Solid", "Faded")
			awaitShown(scenario, HALF, 20, 30, ANTIALIASED) { element(it, "Faded") }
			awaitShown(scenario, HALF, 20, 64, ANTIALIASED) { element(it, "Faded") }

			toggle(scenario, "Faded", "Solid")
			awaitShown(scenario, Color.BLACK, 20, 30) { element(it, "Solid") }
			awaitShown(scenario, Color.BLACK, 20, 64) { element(it, "Solid") }

			if (faded) toggle(scenario, "Solid", "Faded")
		}
	}

	/** Shows the app's boxes, once each has been laid out and the window shown, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { it.size == BOXES }
			check(scenario)
		}
	}

	/** Clicks the box labelled [label], and waits until it is labelled [other]. */
	private fun toggle(scenario: ActivityScenario<GpuiActivity>, label: String, other: String) {
		onActivity(scenario) { click(it, label) }
		texts(scenario) { texts -> texts.any { it.text == other } }
	}

	/** The app's root, whose shadow the host's view draws around it. */
	private fun screen(activity: GpuiActivity): View = element(activity, "Border").parent as View

	/** The box with a border that scrolls the box labelled "Bordered". */
	private fun bordered(activity: GpuiActivity): View = element(activity, "Bordered").parent.parent as View

	/** Waits until the screen shows a gray whose level is in [levels], where [awaitShown] would wait for its color. */
	private fun awaitGray(scenario: ActivityScenario<GpuiActivity>, levels: IntRange, x: Int, y: Int, view: (GpuiActivity) -> View) =
		awaitScreen(scenario, x, y, "a gray of $levels, #${levels.first.toString(16)} to #${levels.last.toString(16)},", view) { shown ->
			(0 until 24 step 8).all { (shown shr it and 0xff) in levels }
		}

	private companion object {
		const val BOXES = 19

		/** How far a color can be from what is drawn where an edge or a half covers part of a pixel. */
		const val ANTIALIASED = 2

		val WHITE = Color.WHITE
		val GRAY = 0xffdddddd.toInt()
		val BLUE = 0xff3b6ea5.toInt()
		val RED = 0xffc03030.toInt()
		val GREEN = 0xff30a050.toInt()

		/** Black at half over [GRAY]. */
		val HALF = 0xff6e6e6e.toInt()
	}
}
