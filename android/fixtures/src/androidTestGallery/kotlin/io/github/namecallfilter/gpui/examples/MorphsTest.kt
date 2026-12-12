package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MorphsTest {
	@Test
	fun eachMorphStartsAsItsFirstShapeEndsAsItsSecondAndIsNeitherHalfway() {
		ActivityScenario.launch(GpuiActivity::class.java).use {
			choose("Morphs")
			val canvases = awaitDrawn(MORPHS * ROW, MIDDLE)
			canvases.chunked(ROW).forEachIndexed { index, row ->
				val covers = row.map { canvas -> GRID.map { (x, y) -> Color.alpha(canvas.at(x, y)) >= 0x80 } }
				val (first, second) = covers.first() to covers.last()
				assertTrue("morph $index at none", differences(covers[1], first) <= ALIKE)
				assertTrue("morph $index at all of the way", differences(covers[5], second) <= ALIKE)
				assertTrue("morph $index halfway", differences(covers[3], first) > UNLIKE && differences(covers[3], second) > UNLIKE)
			}
		}
	}

	private fun differences(a: List<Boolean>, b: List<Boolean>): Int = a.zip(b).count { (x, y) -> x != y }

	private companion object {
		const val MORPHS = 3

		const val ROW = 7

		const val MIDDLE = 20

		val GRID = (0 until 40).flatMap { x -> (0 until 40).map { y -> x to y } }

		const val ALIKE = 16

		const val UNLIKE = 32
	}
}
