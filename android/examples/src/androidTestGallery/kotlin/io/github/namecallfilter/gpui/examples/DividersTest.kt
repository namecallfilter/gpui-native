package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Looks at the gallery's dividers in Material's baseline colors: a horizontal one between two lines of a column, and a
 * vertical one between two words of a row. Each is the second child of its parent.
 */
@RunWith(AndroidJUnit4::class)
class DividersTest {
	@Test
	fun eachDividerStretchesAcrossItsParentOneDpThickInTheOutlineVariantColor() {
		inBaseline(::show) { scenario ->
			onActivity(scenario) { activity ->
				val density = activity.resources.displayMetrics.density
				val (horizontal, column) = divider(activity, "Above") to element(activity, "Above")
				val (vertical, row) = divider(activity, "Left") to element(activity, "Left")
				// Each view's bounds are whole pixels, so a length is to within a pixel of its dp.
				assertEquals("the horizontal divider's width", column.width.toFloat(), horizontal.width.toFloat(), 1f)
				assertEquals("the vertical divider's height", row.height.toFloat(), vertical.height.toFloat(), 1f)
				for ((kind, thickness) in listOf("horizontal" to horizontal.height, "vertical" to vertical.width)) {
					check(abs(thickness - density) < 1) { "the $kind divider is $thickness px thick, not 1 dp" }
				}
			}
			for (first in listOf("Above", "Left")) {
				awaitShown(scenario, OUTLINE_VARIANT, 0, 0) { divider(it, first) }
			}
		}
	}

	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Dividers")
			awaitLaidOut(scenario)
			check(scenario)
		}
	}

	/** Waits until both dividers are laid out. */
	private fun awaitLaidOut(scenario: ActivityScenario<GpuiActivity>) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario) { activity -> listOf("Above", "Left").all { dividerOrNull(activity, it)?.isLaidOut == true } }) {
			check(SystemClock.uptimeMillis() < deadline) { "the gallery does not lay out its dividers" }
			SystemClock.sleep(50)
		}
	}

	/** The divider after the text [first], in the parent they share. */
	private fun divider(activity: GpuiActivity, first: String): View =
		checkNotNull(dividerOrNull(activity, first)) { "no divider follows $first" }

	private fun dividerOrNull(activity: GpuiActivity, first: String): View? =
		(elementOrNull(activity, first) as ViewGroup?)?.takeIf { it.childCount == 3 }?.getChildAt(1)

	private companion object {
		/** Material's baseline light outline variant. */
		const val OUTLINE_VARIANT = 0xffcac4d0.toInt()
	}
}
