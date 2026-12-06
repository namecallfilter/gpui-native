package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * An anchored overlay's content goes to the first place along each axis that fits inside the margins of the area, as
 * Compose places a menu, and scales about the point of it that faces its anchor.
 */
class AnchorPlacementTest {
	private val area = AnchorArea(0f, 1000f, 48f)

	@Test
	fun contentThatFitsAgainstItsSideGoesThere() {
		assertEquals(140f, AnchorPlacement.across(true, 100f, 140f, 200f, area))
		assertEquals(400f, AnchorPlacement.across(false, 600f, 640f, 200f, area))
	}

	@Test
	fun contentThatDoesNotFitAgainstItsSideGoesAgainstTheOpposite() {
		assertEquals(700f, AnchorPlacement.across(true, 900f, 940f, 200f, area))
		assertEquals(140f, AnchorPlacement.across(false, 100f, 140f, 200f, area))
	}

	@Test
	fun contentThatFitsAgainstNeitherSideIsCenteredOnTheAnchorsStart() {
		assertEquals(125f, AnchorPlacement.across(true, 400f, 440f, 550f, area))
	}

	@Test
	fun contentThatFitsNowhereGoesInsideTheMarginAtTheEdgeNearerTheAnchor() {
		val area = AnchorArea(0f, 1000f, 10f)
		assertEquals(890f, AnchorPlacement.across(true, 20f, 990f, 100f, area))
		assertEquals(10f, AnchorPlacement.across(true, 5f, 960f, 100f, area))
	}

	@Test
	fun contentTooLongForTheAreaLessItsMarginsIsCenteredInIt() {
		assertEquals(25f, AnchorPlacement.across(true, 100f, 140f, 950f, area))
		assertEquals(125f, AnchorPlacement.across(true, 200f, 240f, 950f, AnchorArea(100f, 1100f, 48f)))
	}

	@Test
	fun contentLinedUpByItsStartOrEndIsLinedUpByTheOtherWhereItDoesNotFit() {
		val area = AnchorArea(0f, 1000f, 8f)
		assertEquals(100f, AnchorPlacement.along(Wire.AnchorAlign.START, 100f, 140f, 200f, area))
		assertEquals(740f, AnchorPlacement.along(Wire.AnchorAlign.START, 900f, 940f, 200f, area))
		assertEquals(740f, AnchorPlacement.along(Wire.AnchorAlign.END, 900f, 940f, 200f, area))
		assertEquals(100f, AnchorPlacement.along(Wire.AnchorAlign.END, 100f, 140f, 200f, area))
	}

	@Test
	fun centeredContentThatDoesNotFitGoesInsideTheMarginAtTheNearerEdge() {
		val area = AnchorArea(0f, 1000f, 8f)
		assertEquals(20f, AnchorPlacement.along(Wire.AnchorAlign.CENTER, 100f, 140f, 200f, area))
		assertEquals(8f, AnchorPlacement.along(Wire.AnchorAlign.CENTER, 0f, 40f, 200f, area))
		assertEquals(792f, AnchorPlacement.along(Wire.AnchorAlign.CENTER, 960f, 1000f, 200f, area))
	}

	@Test
	fun contentScalesAboutItsEdgeNearerTheAnchorOrTheMiddleOfWhereTheyOverlap() {
		assertEquals("after the anchor", 0f, AnchorPlacement.pivot(140f, 340f, 100f, 140f))
		assertEquals("before it", 200f, AnchorPlacement.pivot(-100f, 100f, 100f, 140f))
		assertEquals("lined up by its start", 20f, AnchorPlacement.pivot(100f, 300f, 100f, 140f))
		assertEquals("centered on it", 100f, AnchorPlacement.pivot(20f, 220f, 100f, 140f))
	}
}
