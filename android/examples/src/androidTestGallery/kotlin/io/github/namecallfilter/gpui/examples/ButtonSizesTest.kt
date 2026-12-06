package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Reads the gallery's button sizes: a row for each size of a filled button with an icon, labelled with the size, and a
 * tonal icon button of each width option, labelled with the size and the option, and an extra large toggle button,
 * checked at first. The smallest and the largest size stand for the five.
 */
@RunWith(AndroidJUnit4::class)
class ButtonSizesTest {
	@Test
	fun aButtonIsAsTallAndSpacedAsItsSizeWithItsSizesIconAndLine() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				for (size in SIZES) {
					val label = element(activity, size.name)
					val container = label.parent as ViewGroup
					val icon = container.getChildAt(0)
					assertDp("${size.name}'s container's height", size.height, container.height, density)
					assertDp("${size.name}'s space before its icon", size.side, icon.left, density)
					assertDp("${size.name}'s icon's width", size.icon, icon.width, density)
					assertDp("${size.name}'s icon's height", size.icon, icon.height, density)
					assertDp("${size.name}'s space between its icon and its label", size.between, label.left - icon.right, density)
					assertDp("${size.name}'s line", size.line, label.height, density)
				}
			}
		}
	}

	@Test
	fun anIconButtonIsAsLargeAsItsSizeAndWidthOptionWithItsSizesIcon() {
		show { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				for (size in SIZES) {
					for ((option, width) in OPTIONS.zip(size.iconButtonWidths)) {
						val name = "${size.name} $option"
						val container = described(activity, name) as ViewGroup
						val icon = container.getChildAt(0)
						assertDp("$name's width", width, container.width, density)
						assertDp("$name's height", size.height, container.height, density)
						assertDp("$name's icon", size.icon, icon.width, density)
					}
				}
			}
		}
	}

	@Test
	fun anExtraLargeToggleButtonSquaresToTheExtraLargeShapeWhileCheckedAndIsFullOnceUnchecked() {
		inBaseline(::show) { scenario ->
			onActivity(scenario) { activity -> toggle(activity).run { requestRectangleOnScreen(Rect(0, 0, width, height), true) } }
			awaitShown(scenario, PRIMARY, INSIDE, INSIDE, tolerance = 2, view = ::toggle)
			awaitShown(scenario, SURFACE, OUTSIDE, OUTSIDE, tolerance = 2, view = ::toggle)
			tap(texts(scenario) { texts -> texts.any { it.text == "Checked" } }.first { it.text == "Checked" })
			awaitShown(scenario, SURFACE, INSIDE, INSIDE, tolerance = 2, view = ::toggle)
		}
	}

	/**
	 * Shows the gallery's button sizes, chosen anew, to [check]. The gallery keeps where the set was scrolled to, which
	 * can leave its first rows off the screen.
	 */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Button sizes")
			await("the button sizes") { onActivity(scenario) { elementOrNull(it, "Checked") != null } }
			check(scenario)
		}
	}

	/** The extra large toggle button's container, which holds the element of its label. */
	private fun toggle(activity: GpuiActivity): View = element(activity, "Checked").parent as View

	private fun assertDp(what: String, dp: Int, px: Int, density: Float) =
		assertTrue("$what is $dp dp: $px px", abs(px - dp * density) <= 1f)

	/**
	 * The dp of a button of one size: its container's height, the space before its icon, its icon's size, the space
	 * between its icon and its label and its label's line, and an icon button's width at each of [OPTIONS].
	 */
	private class Size(
		val name: String,
		val height: Int,
		val side: Int,
		val icon: Int,
		val between: Int,
		val line: Int,
		val iconButtonWidths: List<Int>,
	)

	private companion object {
		val SIZES = listOf(
			Size("Extra small", height = 32, side = 12, icon = 20, between = 4, line = 20, iconButtonWidths = listOf(28, 32, 40)),
			Size("Extra large", height = 136, side = 64, icon = 40, between = 16, line = 40, iconButtonWidths = listOf(104, 136, 184)),
		)

		/** The icon buttons' width options, in the order the gallery shows them. */
		val OPTIONS = listOf("narrow", "uniform", "wide")

		/** Material's baseline light `surface`, which the gallery is drawn on. */
		const val SURFACE = 0xfffef7ff.toInt()

		/** Material's baseline light `primary`, a checked filled toggle button's container. */
		const val PRIMARY = 0xff6750a4.toInt()

		/**
		 * The dp across and down from the toggle button's top left at which its container is drawn while its corners are
		 * Material's extra large shape, 28 dp, and not while they are full, 68 dp.
		 */
		const val INSIDE = 10

		/**
		 * The dp across and down from the toggle button's top left at which its container is not drawn while its corners
		 * are 28 dp, but is while they are any shape of 20 dp or less.
		 */
		const val OUTSIDE = 6
	}
}
