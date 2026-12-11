package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import io.github.namecallfilter.gpui.GpuiActivity
import io.github.namecallfilter.gpui.GpuiView
import java.lang.ref.WeakReference
import kotlin.math.abs
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HybridTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()
	private val device = UiDevice.getInstance(instrumentation)

	@Test
	fun theComposeViewIsAsHighAsItsContentAndTakesTouches() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val tap = device.wait(Until.findObject(By.text(HybridApp.TAP)), 10_000)
			assertNotNull("Compose shows its button", tap)
			val before = laidOut(scenario)
			assertTrue("the Compose view has its content's height, and the text is $GAP dp under it: $before", before.compose.height() > 0 && before.spaced)

			tap.click()
			assertNotNull("Compose counts the tap", device.wait(Until.findObject(By.text(HybridApp.tapped(1))), 10_000))
			assertNotNull("Compose adds a line", device.wait(Until.findObject(By.text("Line 1")), 10_000))
			await("the Compose view to grow by its new line, and the text under it to follow") {
				val after = laidOut(scenario)
				after.compose.height() > before.compose.height() && after.spaced
			}
		}
	}

	@Test
	fun aSecondViewInTheActivityTakesTheAppAndGivesItBackAsItLeavesWithoutBeingKept() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.map(Text::text) == listOf(ABOVE, BELOW) }
			var second = WeakReference<GpuiView>(null)
			scenario.onActivity { activity ->
				val view = GpuiView(activity)
				second = WeakReference(view)
				activity.addContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
			}
			await("the second view to take the app from the first") {
				onActivity(scenario) { val (first, other) = views(it); shows(other) && !shows(first) }
			}

			scenario.onActivity { content(it).removeViewAt(1) }
			await("the first view to take the app back") { onActivity(scenario) { views(it).single().let(::shows) } }
			texts(scenario) { texts -> texts.map(Text::text) == listOf(ABOVE, BELOW) }
			await("the second view to be let go of") {
				Runtime.getRuntime().gc()
				System.runFinalization()
				second.get() == null
			}
		}
	}

	/** Where the Compose view and the text under it are on the screen, and whether the text is [GAP] dp under it. */
	private data class LaidOut(val compose: Rect, val below: Rect, val spaced: Boolean)

	private fun laidOut(scenario: ActivityScenario<GpuiActivity>): LaidOut {
		val below = texts(scenario) { texts -> texts.any { it.text == BELOW } }.single { it.text == BELOW }.bounds
		val compose = onActivity(scenario) { activity ->
			Rect().also { find(content(activity), ComposeView::class.java)!!.getGlobalVisibleRect(it) }
		}
		val density = instrumentation.targetContext.resources.displayMetrics.density
		return LaidOut(compose, below, abs(below.top - compose.bottom - GAP * density) <= 1)
	}

	private fun content(activity: GpuiActivity): ViewGroup = activity.findViewById(android.R.id.content)

	private fun views(activity: GpuiActivity): List<GpuiView> =
		(0 until content(activity).childCount).map { content(activity).getChildAt(it) as GpuiView }

	/** Whether [view] shows the app, whose root's view is there beside the layer of overlays. */
	private fun shows(view: GpuiView) = view.childCount > 1

	private fun <T : View> find(view: View, kind: Class<T>): T? {
		if (kind.isInstance(view)) return kind.cast(view)
		if (view !is ViewGroup) return null
		return (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), kind) }
	}

	private companion object {
		const val ABOVE = "Above the Compose view"
		const val BELOW = "Below the Compose view"
		const val GAP = 16
	}
}
