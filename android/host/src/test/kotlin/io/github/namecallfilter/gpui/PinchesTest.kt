package io.github.namecallfilter.gpui

import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Two fingers that hold an element move it so that the points of it under them stay under them, however far they pull it
 * apart, turn it and move it, and one finger moves it on.
 */
class PinchesTest {
	@Test
	fun thePointsUnderBothFingersStayUnderThemAsTheyPullTurnAndMove() {
		val motion = held(fingers(10f, 20f, 110f, 60f), scale = 1.5f, rotation = 30f, x = 7f, y = -4f)
		val first = motion.pointAt(10f, 20f)
		val second = motion.pointAt(110f, 60f)
		motion.follow(fingers(-40f, 90f, 60f, -110f))
		assertPoint(-40f, 90f, motion.drawn(first))
		assertPoint(60f, -110f, motion.drawn(second))
	}

	@Test
	fun anElementGrowsAsManyTimesAsTheDistanceBetweenTheFingersDoesWithinItsBounds() {
		val motion = held(fingers(-50f, 0f, 50f, 0f), scale = 2f)
		motion.follow(fingers(-75f, 0f, 75f, 0f))
		assertEquals(3f, motion.scale, EXACT)
		motion.follow(fingers(-500f, 0f, 500f, 0f))
		assertEquals("at the most", 8f, motion.scale, EXACT)
		motion.follow(fingers(-1f, 0f, 1f, 0f))
		assertEquals("at the least", 0.5f, motion.scale, EXACT)
		motion.follow(fingers(-50f, 0f, 50f, 0f))
		assertEquals("back where the fingers took hold of it", 2f, motion.scale, EXACT)
	}

	@Test
	fun thePointBetweenTheFingersStaysThereOnceTheScaleIsAtItsBound() {
		val motion = held(fingers(100f, 0f, 200f, 0f), scale = 4f)
		val between = motion.pointAt(150f, 0f)
		motion.follow(fingers(0f, 40f, 400f, 40f))
		assertEquals(8f, motion.scale, EXACT)
		assertPoint(200f, 40f, motion.drawn(between))
	}

	@Test
	fun aTurnGoesOnPastHalfATurnAndPastAFullOne() {
		val motion = held(fingers(-50f, 0f, 50f, 0f), rotation = 10f)
		for (step in 1..40) {
			val angle = Math.toRadians(step * 15.0)
			val x = (50 * cos(angle)).toFloat()
			val y = (50 * sin(angle)).toFloat()
			motion.follow(fingers(-x, -y, x, y))
		}
		assertEquals(610f, motion.rotation, 0.01f)
	}

	@Test
	fun anElementThatDoesNotRotateMovesWithThePointBetweenTheFingersAsTheyTurn() {
		val motion = held(fingers(-50f, 0f, 50f, 0f), rotates = false)
		motion.follow(fingers(20f, -50f, 20f, 50f))
		assertEquals(0f, motion.rotation, EXACT)
		assertPoint(20f, 0f, motion.x to motion.y)
	}

	@Test
	fun oneFingerMovesTheElementAndNeitherScalesNorTurnsIt() {
		val motion = held(fingers(30f, 30f, 30f, 30f), scale = 3f, rotation = 45f, x = 5f, y = 5f)
		motion.follow(fingers(50f, 20f, 50f, 20f))
		assertEquals(3f, motion.scale, EXACT)
		assertEquals(45f, motion.rotation, EXACT)
		assertPoint(25f, -5f, motion.x to motion.y)
	}

	private fun fingers(vararg at: Float) = at

	private fun held(
		fingers: FloatArray,
		scale: Float = 1f,
		rotation: Float = 0f,
		rotates: Boolean = true,
		x: Float = 0f,
		y: Float = 0f,
	) = PinchMotion().apply { hold(fingers, scale, 0.5f..8f, rotation, rotates, x, y) }

	/** The point of the element, from its middle before it is scaled and turned, that is drawn at ([x], [y]). */
	private fun PinchMotion.pointAt(x: Float, y: Float): Pair<Float, Float> {
		val turn = Math.toRadians(-rotation.toDouble())
		val (dx, dy) = (x - this.x) / scale to (y - this.y) / scale
		return (cos(turn) * dx - sin(turn) * dy).toFloat() to (sin(turn) * dx + cos(turn) * dy).toFloat()
	}

	/** Where [point] of the element is drawn, as Android draws a view that is scaled, turned and moved so. */
	private fun PinchMotion.drawn(point: Pair<Float, Float>): Pair<Float, Float> {
		val turn = Math.toRadians(rotation.toDouble())
		val (dx, dy) = point.first * scale to point.second * scale
		return (x + cos(turn) * dx - sin(turn) * dy).toFloat() to (y + sin(turn) * dx + cos(turn) * dy).toFloat()
	}

	private fun assertPoint(x: Float, y: Float, point: Pair<Float, Float>) {
		assertEquals("across", x, point.first, 0.01f)
		assertEquals("down", y, point.second, 0.01f)
	}
}

private const val EXACT = 1e-4f
