package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MaterialShapesTest {
	@Test
	fun eachShapeFillsItsMiddleLeavesItsCornersClearAndLooksUnlikeTheOthers() {
		ActivityScenario.launch(GpuiActivity::class.java).use {
			choose("Shapes")
			val shapes = awaitDrawn(SHAPES, MIDDLE)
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

	private companion object {
		const val SHAPES = 35

		const val MIDDLE = 28

		val CORNERS = listOf(0 to 0, 55 to 0, 0 to 55, 55 to 55)

		val GRID = (0 until 56 step 4).flatMap { x -> (0 until 56 step 4).map { y -> x to y } }
	}
}
