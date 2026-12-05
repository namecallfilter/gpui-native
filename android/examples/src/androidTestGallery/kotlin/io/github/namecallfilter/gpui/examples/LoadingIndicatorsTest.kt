package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Looks at the canvases of the gallery's loading indicators, each 48 dp square: in a row, determinate ones at none, half
 * and all of the way and an indeterminate one, and in a row under them the same, contained. Each fills its shape over
 * its middle. A determinate one is a circle at none of the way and a soft burst, whose dents dip inside a ring 14 dp from
 * the middle, at all of the way, where it is turned back half a turn. An indeterminate one's canvas morphs, in a
 * view that turns it a quarter turn with each morph, in one that turns it steadily. A contained one is on a circle.
 */
@RunWith(AndroidJUnit4::class)
class LoadingIndicatorsTest {
	@Test
	fun eachIndicatorFillsItsShapeOverItsMiddleAndAContainedOneIsOnACircle() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Loading")
			val indicators = awaitDrawn(scenario, 2 * ROW, MIDDLE)
			val shape = indicators.first().at(MIDDLE, MIDDLE)
			val onContainer = indicators[ROW].at(MIDDLE, MIDDLE)
			assertNotEquals("a contained indicator is in the color of its container's content", shape, onContainer)
			indicators.forEachIndexed { index, indicator ->
				assertEquals("indicator $index", if (index < ROW) shape else onContainer, indicator.at(MIDDLE, MIDDLE))
			}
			val (turns, roots) = onActivity(scenario) { activity ->
				val canvases = canvases(activity)
				canvases.take(PROGRESSES.size).map { it.rotation } to listOf(0, ROW).map { Drawn(canvases[it].parent as View) }
			}
			PROGRESSES.zip(turns).forEach { (progress, turned) ->
				assertEquals("the turn at $progress", -180 * progress, turned, 0.01f)
			}
			val circle = indicators.first().ring()
			val burst = indicators[PROGRESSES.size - 1].ring()
			assertTrue("the circle at none of the way covers the ring only at $circle", circle.all { it })
			assertFalse("the soft burst at all of the way covers all of the ring", burst.all { it })
			val (bare, contained) = roots
			assertEquals("past the shape of a bare indicator", Color.TRANSPARENT, bare.at(MIDDLE, 1))
			val container = contained.at(MIDDLE, 1)
			assertNotEquals("past the shape of a contained indicator", Color.TRANSPARENT, container)
			assertNotEquals("past the shape of a contained indicator", onContainer, container)
			assertEquals("outside a contained indicator's circle", Color.TRANSPARENT, contained.at(0, 0))
		}
	}

	@Test
	fun eachIndeterminateIndicatorMorphsAndTurns() = ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
		withAnimators {
			choose(scenario, "Loading")
			awaitDrawn(scenario, 2 * ROW, MIDDLE)
			for (index in listOf(ROW - 1, 2 * ROW - 1)) {
				val steps = HashSet<Float>()
				val turns = HashSet<Float>()
				val shapes = HashSet<List<Boolean>>()
				val deadline = SystemClock.uptimeMillis() + 10_000
				while (steps.size < 2 || turns.size < 2 || shapes.size < 2) {
					check(SystemClock.uptimeMillis() < deadline) {
						"indicator $index is turned to $steps with its morphs and to $turns steadily, in ${shapes.size} shapes"
					}
					val (step, turn, drawn) = onActivity(scenario) { activity ->
						val canvas = canvases(activity)[index]
						val stepping = canvas.parent as View
						Triple(stepping.rotation, (stepping.parent as View).rotation, Drawn(canvas))
					}
					steps.add(step)
					turns.add(turn)
					shapes.add(drawn.ring())
					SystemClock.sleep(50)
				}
			}
		}
	}

	/** Whether the shape covers each point of [RING]. */
	private fun Drawn.ring(): List<Boolean> = RING.map { (x, y) -> Color.alpha(at(x, y)) == 0xff }

	private companion object {
		val PROGRESSES = listOf(0f, 0.5f, 1f)

		/** The indicators in a row: the determinate ones and an indeterminate one. */
		val ROW = PROGRESSES.size + 1

		/** The middle of a canvas, in dp along either side, which each shape covers. */
		const val MIDDLE = 24

		/** Points around the middle of a canvas, 14 dp from it, where the edges of the shapes are. */
		val RING = (0 until 24).map { step ->
			val angle = 2 * PI * step / 24
			floor(MIDDLE + 14 * sin(angle)).toInt() to floor(MIDDLE - 14 * cos(angle)).toInt()
		}
	}
}
