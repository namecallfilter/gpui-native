package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A released drag settles on the nearest snap point, or after a fling on the next one the fling moves it toward, at the
 * speed the finger moved it, and of the drags under a finger, the one along the axis the finger moves further along
 * takes the touch. A drag that follows position puts its value where the finger is along the view.
 */
class DragsTest {
	@Test
	fun aValueReleasedWithNoFlingSettlesOnTheNearestSnapPoint() {
		val points = floatArrayOf(0f, 0.5f, 1f)
		assertEquals(0, snapPoint(points, 0.2f, 3f, false))
		assertEquals(1, snapPoint(points, 0.3f, -3f, false))
		assertEquals(2, snapPoint(points, 1f, 0f, false))
	}

	@Test
	fun aFlungValueSettlesOnTheNextSnapPointInTheFlingsDirection() {
		val points = floatArrayOf(0f, 0.5f, 1f)
		assertEquals("one just past a snap point goes on to the next", 1, snapPoint(points, 0.05f, 3f, true))
		assertEquals("one on a snap point goes on to the next", 2, snapPoint(points, 0.5f, 3f, true))
		assertEquals(1, snapPoint(points, 0.95f, -3f, true))
		assertEquals(0, snapPoint(points, 0.5f, -3f, true))
	}

	@Test
	fun aValueFlungPastTheLastSnapPointThatWaySettlesOnIt() {
		val points = floatArrayOf(0f, 1f)
		assertEquals(1, snapPoint(points, 1f, 3f, true))
		assertEquals(0, snapPoint(points, 0f, -3f, true))
	}

	@Test
	fun aDragWithNoSnapPointsSettlesOnNone() {
		assertEquals(NO_SNAP, snapPoint(FloatArray(0), 0.4f, 3f, true))
	}

	@Test
	fun theDragAlongTheAxisTheFingerMovesFurtherAlongPastSlopTakesTheTouch() {
		assertEquals("neither yet", NO_DRAG, claimant(1, 2, 7f, -7f, 8f))
		assertEquals(1, claimant(1, 2, -9f, 3f, 8f))
		assertEquals(2, claimant(1, 2, 3f, 9f, 8f))
		assertEquals("past both, the one moved further along", 2, claimant(1, 2, 9f, -12f, 8f))
		assertEquals(1, claimant(1, 2, 12f, -9f, 8f))
	}

	@Test
	fun aDragLeavesAMoveMostlyAlongTheOtherAxis() {
		assertEquals(NO_DRAG, claimant(NO_DRAG, 2, 40f, 3f, 8f))
		assertEquals("past slop along its axis, but further across it", NO_DRAG, claimant(1, NO_DRAG, 9f, 40f, 8f))
		assertEquals(1, claimant(1, NO_DRAG, 40f, 9f, 8f))
	}

	@Test
	fun aValueMovesAtTheFingersSpeedInItsUnits() {
		assertEquals(2f, valueVelocity(400f, 200f, 0f, 1f, 0.5f), 0f)
		assertEquals("a negative travel turns it around", 4f, valueVelocity(-400f, -200f, -1f, 1f, 0.5f), 0f)
	}

	@Test
	fun aDragThatFollowsPositionPutsItsValueWhereTheFingerIsAlongTheView() {
		assertEquals(0.25f, position(50f, 200f, 200f, 0f, 1f), 0f)
		assertEquals("within other bounds", -0.5f, position(50f, 200f, 200f, -1f, 1f), 0f)
		assertEquals("from the other edge with a negative travel", 0.75f, position(50f, 200f, -200f, 0f, 1f), 0f)
		assertEquals("past the end of a travel shorter than the view", 1.5f, position(150f, 200f, 100f, 0f, 1f), 0f)
	}

	@Test
	fun aValueHeldAtABoundDoesNotMoveOnPastIt() {
		assertEquals(0f, valueVelocity(400f, 200f, 0f, 1f, 1f), 0f)
		assertEquals(0f, valueVelocity(-400f, 200f, 0f, 1f, 0f), 0f)
		assertEquals("one flung back from a bound moves", -2f, valueVelocity(-400f, 200f, 0f, 1f, 1f), 0f)
	}

	@Test
	fun beforeContentScrollsAValueMovesOnlyTowardTheBoundWhereTheContentScrollsAndUpToIt() {
		assertEquals(0.75f, nestedNumber(0.5f, 0.25f, 0f, 1f, 1f, first = true), 0f)
		assertEquals("up to the bound", 1f, nestedNumber(0.5f, 0.75f, 0f, 1f, 1f, first = true), 0f)
		assertEquals("toward a bound at the start", 0f, nestedNumber(0.5f, -0.75f, 0f, 1f, 0f, first = true), 0f)
		assertEquals("not away from it", 0.5f, nestedNumber(0.5f, -0.25f, 0f, 1f, 1f, first = true), 0f)
		assertEquals("not at it", 1f, nestedNumber(1f, 0.25f, 0f, 1f, 1f, first = true), 0f)
		assertEquals("onto the bound exactly", 100f, nestedNumber(99.7f, 0.31f, 0f, 100f, 100f, first = true), 0f)
	}

	@Test
	fun afterContentScrollsAValueMovesEitherWayWithinItsBounds() {
		assertEquals(0.25f, nestedNumber(0.5f, -0.25f, 0f, 1f, 1f, first = false), 0f)
		assertEquals("up to the other bound", 0f, nestedNumber(0.5f, -0.75f, 0f, 1f, 1f, first = false), 0f)
		assertEquals("not past the bound where the content scrolls", 1f, nestedNumber(1f, 0.25f, 0f, 1f, 1f, first = false), 0f)
	}
}
