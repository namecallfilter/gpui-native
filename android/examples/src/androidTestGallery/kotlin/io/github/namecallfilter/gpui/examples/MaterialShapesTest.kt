package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Looks at the canvases of the gallery's shapes, each 56 dp square, with one of Material's 35 shapes centered on it,
 * as large as it along the shape's longer side. Each shape covers the middle of its canvas by 12 dp or more, and
 * leaves the canvas's corners clear.
 */
@RunWith(AndroidJUnit4::class)
class MaterialShapesTest {
	@Test
	fun eachShapeFillsItsMiddleLeavesItsCornersClearAndLooksUnlikeTheOthers() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Shapes")
			val shapes = awaitDrawn(scenario)
			val fill = shapes[0].at(MIDDLE, MIDDLE)
			shapes.forEachIndexed { index, shape ->
				assertEquals("the middle of shape $index", fill, shape.at(MIDDLE, MIDDLE))
				for ((x, y) in CORNERS) {
					assertEquals("the corner at ($x, $y) dp of shape $index", Color.TRANSPARENT, shape.at(x, y))
				}
			}
			val looks = shapes.map { shape -> GRID.map { (x, y) -> shape.at(x, y) } }
			assertEquals("shapes that look alike", shapes.size, looks.toSet().size)
		}
	}

	/** What each shape's canvas draws, once each is laid out and has drawn its shape. */
	private fun awaitDrawn(scenario: ActivityScenario<GpuiActivity>): List<Drawn> {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val drawn = onActivity(scenario) { activity ->
				canvases(activity).takeIf { it.size == SHAPES && it.all { canvas -> canvas.isLaidOut } }?.map(::Drawn)
			}
			if (drawn != null && drawn.all { Color.alpha(it.at(MIDDLE, MIDDLE)) == 0xff }) return drawn
			check(SystemClock.uptimeMillis() < deadline) { "the gallery does not draw its $SHAPES shapes" }
			SystemClock.sleep(50)
		}
	}

	private companion object {
		const val SHAPES = 35

		/** The dp in the middle of a canvas, along either side. */
		const val MIDDLE = 28

		val CORNERS = listOf(0 to 0, 55 to 0, 0 to 55, 55 to 55)

		/** A dp every 4 dp across and down a canvas. */
		val GRID = (0 until 56 step 4).flatMap { x -> (0 until 56 step 4).map { y -> x to y } }
	}
}
