package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Looks at the canvases of the gallery's wavy progress indicators: linear ones 240 dp wide and 10 dp tall at none, a
 * quarter, half, three quarters and all of the way and an indeterminate one, then circular ones 48 dp square at the
 * same progresses and an indeterminate one. Each strokes its progress in one color as waves 4 dp wide that move along
 * it, and its track the rest of the way in another, with a gap between them. A wave is flat near either end of the
 * progress: a flat line covers the middle 4 dp of a linear indicator, and its waves reach out to its edges.
 */
@RunWith(AndroidJUnit4::class)
class WavyProgressIndicatorsTest {
	@Test
	fun eachLinearIndicatorStrokesItsProgressAsAWaveFromItsLeftAndItsTrackApartFromItToAStop() {
		ActivityScenario.launch(GpuiActivity::class.java).use {
			choose("Wavy progress")
			val indicators = awaitIndicators().take(PROGRESSES.size)
			val track = indicators.first().at(WIDTH / 2, MIDDLE)
			val progress = indicators.last().at(WIDTH / 2, MIDDLE)
			assertNotEquals("the track and the progress are one color", track, progress)
			indicators.zip(PROGRESSES).forEach { (indicator, shown) ->
				val end = (shown * WIDTH).toInt()
				if (shown > 0) assertTrue("the progress of $shown", progress in indicator.column(end / 2))
				if (shown < 1) assertEquals("the track of $shown", track, indicator.at((end + WIDTH) / 2, MIDDLE))
				assertEquals("the stop of $shown", progress, indicator.at(STOP, MIDDLE))
			}
		}
	}

	@Test
	fun eachCircularIndicatorStrokesItsProgressClockwiseFromItsTopAndItsTrackApartFromIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use {
			choose("Wavy progress")
			val indicators = awaitIndicators().drop(PROGRESSES.size + 1).take(PROGRESSES.size)
			val track = indicators.first().on(0.5f)
			val progress = indicators.last().on(0.5f)
			assertNotEquals("the track and the progress are one color", track, progress)
			indicators.zip(PROGRESSES).forEach { (indicator, shown) ->
				if (shown > 0) assertTrue("the progress of $shown", progress in indicator.across(shown / 2))
				if (shown < 1) assertEquals("the track of $shown", track, indicator.on((1 + shown) / 2))
				if (shown > 0 && shown < 1) {
					for (gap in listOf(shown + GAP / 2, 1 - GAP / 2)) {
						assertEquals("the gap at $gap of $shown", Color.TRANSPARENT, indicator.on(gap))
					}
				}
			}
		}
	}

	@Test
	fun theWavesMoveAlongEachIndicatorAndAreFlatAtTheFullProgress() = ActivityScenario.launch(GpuiActivity::class.java).use {
		withAnimators(it) {
			choose("Wavy progress")
			val progress = awaitIndicators()[PROGRESSES.size - 1].at(WIDTH / 2, MIDDLE)
			val linear = HashSet<Int>()
			val circular = HashSet<Int>()
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (!linear.containsAll(listOf(progress, Color.TRANSPARENT)) || !circular.containsAll(listOf(progress, Color.TRANSPARENT))) {
				check(SystemClock.uptimeMillis() < deadline) {
					"the waves show only ${linear.map(Integer::toHexString)} near the top of the linear indicator and " +
						"${circular.map(Integer::toHexString)} inside the circular one"
				}
				val drawn = now { activity -> canvases(activity).map(::Drawn) }
				val (half, full) = drawn[2] to drawn[PROGRESSES.size - 1]
				val (circularHalf, circularFull) = drawn[PROGRESSES.size + 3] to drawn[2 * PROGRESSES.size]
				for (x in 0 until WIDTH) {
					assertEquals("the full line at $x", listOf(Color.TRANSPARENT, Color.TRANSPARENT), full.at(x to EDGE, x to HEIGHT - 1 - EDGE))
				}
				for (step in 0 until 64) {
					assertEquals("the full circle at $step / 64", Color.TRANSPARENT, circularFull.on(step / 64f, INSIDE))
				}
				linear.add(half.at(WIDTH / 4, EDGE))
				circular.add(circularHalf.on(0.25f, INSIDE))
				SystemClock.sleep(50)
			}
		}
	}

	@Test
	fun theIndeterminateIndicatorsMoveTheirWavesOverTheirTracks() = ActivityScenario.launch(GpuiActivity::class.java).use {
		withAnimators(it) {
			choose("Wavy progress")
			val indicators = awaitIndicators()
			val shades = listOf(indicators.first().at(WIDTH / 2, MIDDLE), indicators[PROGRESSES.size - 1].at(WIDTH / 2, MIDDLE))
			val linear = HashSet<Int>()
			val circular = HashSet<Int>()
			val turns = HashSet<Float>()
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (!linear.containsAll(shades) || !circular.containsAll(shades) || turns.size < 2) {
				check(SystemClock.uptimeMillis() < deadline) {
					"the linear indicator shows only ${linear.map(Integer::toHexString)} down its middle, the circular one " +
						"${circular.map(Integer::toHexString)} halfway around and is turned to $turns degrees"
				}
				now { activity ->
					val canvases = canvases(activity)
					linear.addAll(Drawn(canvases[PROGRESSES.size]).column(WIDTH / 2))
					val turning = canvases.last()
					turns.add((turning.parent as View).rotation)
					circular.addAll(Drawn(turning).across(0.5f))
				}
				SystemClock.sleep(50)
			}
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
	@Test
	fun theLinearIndicatorsAreTurnedHalfATurnInAnAppShownFromRightToLeftAndTheCircularOnesAreNot() = inArabic {
		ActivityScenario.launch(GpuiActivity::class.java).use {
			choose("Wavy progress")
			awaitIndicators()
			val turns = now { activity -> canvases(activity).map(View::getRotation) }
			assertEquals(List(PROGRESSES.size + 1) { 180f } + List(PROGRESSES.size + 1) { 0f }, turns)
		}
	}

	@Test
	fun accessibilityServicesAreToldThatTheIndeterminateIndicatorsAreInProgress() {
		ActivityScenario.launch(GpuiActivity::class.java).use {
			choose("Wavy progress")
			awaitIndicators()
			val labels = listOf("Linear", "Linear indeterminate", "Circular", "Circular indeterminate")
			val states = now { activity -> labels.map { stateDescription(described(activity, it).createAccessibilityNodeInfo()) } }
			assertEquals(listOf(null, "In progress", null, "In progress"), states)
		}
	}

	/** What the canvas of each indicator draws, once each draws something. */
	private fun awaitIndicators(): List<Drawn> = awaitDrawn(2 * (PROGRESSES.size + 1)) { it.opaque() != null }

	/** The colors from 17 dp to 23 dp from the middle of a circular indicator, [fraction] of the way around it. */
	private fun Drawn.across(fraction: Float): List<Int> = (17..23).map { on(fraction, it.toDouble()) }

	/** The colors down the column [x] dp from the left of a linear indicator. */
	private fun Drawn.column(x: Int): List<Int> = (0 until HEIGHT).map { at(x, it) }

	/**
	 * The color [radius] dp from the middle of a circular indicator, [fraction] of the way around it clockwise from its
	 * top.
	 */
	private fun Drawn.on(fraction: Float, radius: Double = CIRCLE): Int {
		val angle = 2 * PI * fraction
		return at(floor(CENTER + radius * sin(angle)).toInt(), floor(CENTER - radius * cos(angle)).toInt())
	}

	private companion object {
		val PROGRESSES = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

		/** The width of a linear indicator, in dp. */
		const val WIDTH = 240

		/** The height of a linear indicator, in dp. */
		const val HEIGHT = 10

		/** A row of dp in the middle of a linear indicator. */
		const val MIDDLE = 5

		/** A row of dp out of the flat line and in the crests of the waves, 1 dp from the edge of a linear indicator. */
		const val EDGE = 1

		/** A dp in the stop of a linear indicator, a circle 4 dp across whose middle is 2 dp from the right end. */
		const val STOP = 237

		/** The middle of a circular indicator, in dp along either side. */
		const val CENTER = 24.0

		/**
		 * The radius of the middle of a circular indicator's track, and of its waves where they are flat, in dp: a little
		 * less than 22 dp, as Compose fits the box around the circle's curves and their controls into the 44 dp across the
		 * middle of the stroke. The middle of the waves goes in to about 19 dp, so their strokes are from 17 dp to 23.5 dp
		 * out.
		 */
		const val CIRCLE = 21.45

		/** A radius in the troughs of a circular indicator's waves and inside its circle, in dp. */
		const val INSIDE = 18.0

		/**
		 * How much of the way around a circular indicator a gap is, with the round caps on either side of it: 4 dp, and
		 * half the 4 dp stroke on each side, around a circle about 43 dp across.
		 */
		val GAP = (8 / (PI * 42.9)).toFloat()
	}
}
