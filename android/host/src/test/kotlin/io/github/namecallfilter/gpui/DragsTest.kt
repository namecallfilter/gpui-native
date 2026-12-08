package io.github.namecallfilter.gpui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * A drag released at rest settles on the nearest snap point, one flung on the next the fling moves it toward, and one
 * released moving on the one ahead once it is past its positional threshold, half the way by default, at the speed the
 * finger moved it. Of the drags under a finger, the one along the axis the finger moves further along takes the touch.
 * A drag that follows position puts its value where the finger is along the view.
 */
class DragsTest {
	@Test
	fun aValueReleasedMovingWithNoThresholdSettlesOnTheNearestSnapPoint() {
		val points = floatArrayOf(0f, 0.5f, 1f)
		assertEquals(0, snapPoint(points, 0.2f, 3f, false, null))
		assertEquals(1, snapPoint(points, 0.3f, -3f, false, null))
		assertEquals("halfway, the one it moves toward", 1, snapPoint(points, 0.25f, 3f, false, null))
		assertEquals(0, snapPoint(points, 0.25f, -3f, false, null))
	}

	@Test
	fun aValueReleasedMovingSettlesOnTheSnapPointAheadOnceItIsThePositionalThresholdPastTheOneBehind() {
		val points = floatArrayOf(0f, 1f)
		assertEquals(0, snapPoint(points, 0.15f, 3f, false, 0.2f))
		assertEquals("at the threshold", 1, snapPoint(points, 0.2f, 3f, false, 0.2f))
		assertEquals(1, snapPoint(points, 0.85f, -3f, false, 0.2f))
		assertEquals("moving back", 0, snapPoint(points, 0.75f, -3f, false, 0.2f))
	}

	@Test
	fun aValueReleasedAtRestSettlesOnTheNearestSnapPointWhateverTheThreshold() {
		val points = floatArrayOf(0f, 0.5f, 1f)
		assertEquals(0, snapPoint(points, 0.2f, 0f, false, 0.1f))
		assertEquals(2, snapPoint(points, 0.8f, 0f, true, 0.1f))
		assertEquals("halfway, the lower", 0, snapPoint(points, 0.25f, 0f, false, null))
		assertEquals("flung, but held at a bound", 0, snapPoint(points, 0.2f, 0f, true, null))
		assertEquals(2, snapPoint(points, 1f, 0f, false, null))
	}

	@Test
	fun aFlungValueSettlesOnTheSnapPointAheadOfItInTheFlingsDirection() {
		val points = floatArrayOf(0f, 0.5f, 1f)
		assertEquals("one just past a snap point goes on to the next", 1, snapPoint(points, 0.05f, 3f, true, 0.4f))
		assertEquals("one on a snap point, as a value held at a bound is, goes on to the next", 2, snapPoint(points, 0.5f, 3f, true, null))
		assertEquals(1, snapPoint(points, 0.95f, -3f, true, null))
		assertEquals(0, snapPoint(points, 0.5f, -3f, true, null))
	}

	@Test
	fun aValueFlungPastTheLastSnapPointThatWaySettlesOnIt() {
		val points = floatArrayOf(0f, 1f)
		assertEquals(1, snapPoint(points, 1f, 3f, true, null))
		assertEquals(0, snapPoint(points, 0f, -3f, true, null))
	}

	@Test
	fun aValueWithSnapPointsOnOneSideOnlySettlesOnTheNearestThere() {
		val points = floatArrayOf(0.25f, 0.75f)
		assertEquals(0, snapPoint(points, 0.1f, -3f, true, null))
		assertEquals(1, snapPoint(points, 0.9f, 3f, false, null))
		assertEquals(0, snapPoint(points, 0.1f, 3f, false, 0.5f))
	}

	@Test
	fun aDragWithNoSnapPointsSettlesOnNone() {
		assertEquals(NO_SNAP, snapPoint(FloatArray(0), 0.4f, 3f, true, null))
		assertEquals("flung back", NO_SNAP, snapPoint(FloatArray(0), 0.4f, -3f, true, null))
	}

	@Test
	fun aPositionalThresholdIsAsFarAsTheFingerMovesTheValueEitherWay() {
		assertEquals(0.2f, valueDistance(56f, 280f, 0f, 1f), 1e-6f)
		assertEquals("along a negative travel", 0.4f, valueDistance(56f, -280f, -1f, 1f), 1e-6f)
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
		val held = valueVelocity(400f, 200f, 0f, 1f, 1f)
		assertEquals("one flung on at its bound settles there", 1, snapPoint(floatArrayOf(0f, 1f), 1f, held, true, null))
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
