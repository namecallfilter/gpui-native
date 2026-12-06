package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Test

/** A family is drawn only in its fonts of one width, the one that upstream picks for text of normal width. */
class FontsTest {
	@Test
	fun aFamilyWithFontsOfNormalWidthIsDrawnInThemAlone() {
		// Asked for 700, upstream draws the normal 400 made bold, not the condensed 700.
		val condensed400 = Face(width = 3, weight = 400)
		val condensed700 = Face(width = 3, weight = 700)
		val normal400 = Face(width = 5, weight = 400)
		assertEquals(listOf(normal400), drawn(condensed400, condensed700, normal400))
	}

	@Test
	fun aFamilyWithNoFontOfNormalWidthIsDrawnInItsWidestNarrowerOnesBeforeAnyWiderOne() {
		assertEquals(listOf(Face(3, 400)), drawn(Face(6, 400), Face(3, 400)))
		assertEquals(listOf(Face(4, 400), Face(4, 700)), drawn(Face(2, 400), Face(4, 400), Face(6, 400), Face(4, 700)))
	}

	@Test
	fun aFamilyOfWiderFontsAloneIsDrawnInItsNarrowestOnes() {
		assertEquals(listOf(Face(6, 400), Face(6, 700)), drawn(Face(8, 400), Face(6, 400), Face(6, 700)))
	}

	private data class Face(val width: Int, val weight: Int)

	private fun drawn(vararg faces: Face) = ofDrawnWidth(faces.toList()) { it.width }
}
