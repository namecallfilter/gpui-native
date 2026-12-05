package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Looks at the canvases of the gallery's morphs, each 40 dp square, seven in a row for each morph: its first shape,
 * the morph at none, a quarter, half, three quarters and all of the way, and its second shape. The morph at none
 * covers what its first shape does and at all of the way what its second does, but for a few dp along their edges,
 * and halfway it covers what neither does.
 */
@RunWith(AndroidJUnit4::class)
class MorphsTest {
	@Test
	fun eachMorphStartsAsItsFirstShapeEndsAsItsSecondAndIsNeitherHalfway() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Morphs")
			val canvases = awaitDrawn(scenario, MORPHS * ROW, MIDDLE)
			canvases.chunked(ROW).forEachIndexed { index, row ->
				val covers = row.map { canvas -> GRID.map { (x, y) -> Color.alpha(canvas.at(x, y)) >= 0x80 } }
				val (first, second) = covers.first() to covers.last()
				assertTrue("morph $index at none", differences(covers[1], first) <= ALIKE)
				assertTrue("morph $index at all of the way", differences(covers[5], second) <= ALIKE)
				assertTrue("morph $index halfway", differences(covers[3], first) > UNLIKE && differences(covers[3], second) > UNLIKE)
			}
		}
	}

	/** At how many dp of the grid one of [a] and [b] is covered and the other is not. */
	private fun differences(a: List<Boolean>, b: List<Boolean>): Int = a.zip(b).count { (x, y) -> x != y }

	private companion object {
		const val MORPHS = 3

		/** The canvases of a morph's row. */
		const val ROW = 7

		/** The dp in the middle of a canvas, along either side. */
		const val MIDDLE = 20

		/** Each dp of a canvas. */
		val GRID = (0 until 40).flatMap { x -> (0 until 40).map { y -> x to y } }

		/** The most dp, of the grid's 1600, where two canvases that draw one shape differ: 1%, along its edge. */
		const val ALIKE = 16

		/** The fewest dp, of the grid's 1600, where two canvases that draw different shapes differ: 2%. */
		const val UNLIKE = 32
	}
}
