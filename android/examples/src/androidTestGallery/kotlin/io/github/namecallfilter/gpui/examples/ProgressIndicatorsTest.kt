package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * Looks at the canvases of the gallery's circular progress indicators, each 40 dp square, at none, a quarter, half,
 * three quarters and all of the way. Each strokes its progress clockwise from its top in one color and its track the
 * rest of the way around in another, with a gap between them at each end of the progress.
 */
@RunWith(AndroidJUnit4::class)
class ProgressIndicatorsTest {
	@Test
	fun eachIndicatorStrokesItsProgressClockwiseFromItsTopAndItsTrackApartFromIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Progress")
			val indicators = awaitDrawn(scenario, PROGRESSES.size, ON_EACH)
			val track = indicators.first().on(0.5f)
			val progress = indicators.last().on(0.5f)
			assertNotEquals("the track and the progress are one color", track, progress)
			indicators.zip(PROGRESSES).forEach { (indicator, shown) ->
				if (shown > 0) assertEquals("the progress of $shown", progress, indicator.on(shown / 2))
				if (shown < 1) assertEquals("the track of $shown", track, indicator.on((1 + shown) / 2))
				if (shown > 0 && shown < 1) {
					for (gap in listOf(shown + GAP / 2, 1 - GAP / 2)) {
						assertEquals("the gap at $gap of $shown", Color.TRANSPARENT, indicator.on(gap))
					}
				}
			}
		}
	}

	/** The color in the middle of the stroke [fraction] of the way around the indicator, clockwise from its top. */
	private fun Drawn.on(fraction: Float): Int {
		val angle = 2 * PI * fraction
		return at(floor(CENTER + RADIUS * sin(angle)).toInt(), floor(CENTER - RADIUS * cos(angle)).toInt())
	}

	private companion object {
		val PROGRESSES = listOf(0f, 0.25f, 0.5f, 0.75f, 1f)

		/** The dp of a canvas, along either side, that the stroke of each indicator covers. */
		const val ON_EACH = 7

		/** The middle of a canvas, in dp along either side. */
		const val CENTER = 20.0

		/** The radius of the middle of the stroke, in dp. */
		const val RADIUS = 18.0

		/**
		 * How much of the way around an indicator a gap is, with the round caps on either side of it: 4 dp, and half the
		 * 4 dp stroke on each side, around a circle 40 dp across.
		 */
		val GAP = (8 / (PI * 40)).toFloat()
	}
}
