package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Test

class BlurTest {
	@Test
	fun aRadiusIsWhatAndroidMakesTheStandardDeviationOf() {
		for (deviation in listOf(0.6f, 4f, 15.75f)) {
			assertEquals(deviation, 0.57735f * blurRadius(deviation) + 0.5f, 0.0001f)
		}
	}

	@Test
	fun aBlurOfHalfAPixelOrLessIsNone() {
		for (deviation in listOf(0f, 0.25f, 0.5f)) assertEquals(0f, blurRadius(deviation), 0f)
	}
}
