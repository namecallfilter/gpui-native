package io.github.namecallfilter.gpui

import org.junit.Assert.assertArrayEquals
import org.junit.Test

/** A gradient's line is x and y of its start and then of its end, about the middle of its box. */
class GradientsTest {
	@Test
	fun aGradientAlongASideSpansTheBoxFromThatSideToTheOther() {
		assertLine(floatArrayOf(60f, 60f, 60f, 0f), 0f)
		assertLine(floatArrayOf(0f, 30f, 120f, 30f), 90f)
		assertLine(floatArrayOf(60f, 0f, 60f, 60f), 180f)
		assertLine(floatArrayOf(120f, 30f, 0f, 30f), 270f)
		assertLine(floatArrayOf(0f, 30f, 120f, 30f), 450f)
	}

	@Test
	fun aGradientTowardACornerIsTurnedAsItsBoxIsStretched() {
		assertLine(floatArrayOf(6.334f, 56.833f, 113.666f, 3.167f), 45f)
		assertLine(floatArrayOf(56.833f, 6.334f, 3.167f, 113.666f), 225f, width = 60f, height = 120f)
	}

	@Test
	fun aGradientInABoxWithNoHeightIsStillAlongItsWidth() {
		assertLine(floatArrayOf(0f, 0f, 120f, 0f), 90f, height = 0f)
	}

	private fun assertLine(line: FloatArray, angle: Float, width: Float = 120f, height: Float = 60f) =
		assertArrayEquals("$angle degrees in $width by $height", line, gradientLine(angle, width, height), 0.001f)
}
