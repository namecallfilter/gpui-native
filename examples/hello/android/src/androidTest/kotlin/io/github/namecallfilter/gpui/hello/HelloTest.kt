package io.github.namecallfilter.gpui.hello

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HelloTest {
	@Test
	fun theGreetingIsLaidOutAboveTheSentence() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (greeting, sentence) = shown(scenario)
			assertEquals("Hello, Android!", greeting.text)
			assertEquals(
				"Every node on this screen is an Android view, placed by a layout that runs on the main thread.",
				sentence.text,
			)

			val (content, density) = onActivity(scenario) { activity ->
				val content = Rect()
				activity.findViewById<View>(android.R.id.content).getGlobalVisibleRect(content)
				content to activity.resources.displayMetrics.density
			}
			val padding = (16 * density).roundToInt()
			assertEquals(content.left + padding, greeting.bounds.left)
			assertEquals(content.left + padding, sentence.bounds.left)
			assertTrue("$sentence stays inside the padding of $content", sentence.bounds.right <= content.right - padding)
			assertEquals((8 * density).roundToInt(), sentence.bounds.top - greeting.bounds.bottom)
			assertTrue(
				"$sentence is too long for one line, so it is taller than the larger $greeting",
				sentence.bounds.height() > greeting.bounds.height(),
			)
		}
	}

	@Test
	fun theScreenIsDrawnInTheAppsColors() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val greeting = shown(scenario).first().bounds
			val (origin, screen) = onActivity(scenario) { activity ->
				val content = activity.findViewById<View>(android.R.id.content)
				val origin = Rect()
				content.getGlobalVisibleRect(origin)
				val screen = Bitmap.createBitmap(content.width, content.height, Bitmap.Config.ARGB_8888)
				content.draw(Canvas(screen))
				origin to screen
			}
			greeting.offset(-origin.left, -origin.top)

			assertEquals(0xFF1E1F22.toInt(), screen.getPixel(greeting.left - 1, greeting.top))
			val pixels = IntArray(greeting.width() * greeting.height())
			screen.getPixels(pixels, 0, greeting.width(), greeting.left, greeting.top, greeting.width(), greeting.height())
			assertTrue("the greeting is drawn in white", Color.WHITE in pixels)
		}
	}

	@Test
	fun aNewActivityShowsTheSameScreen() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val first = shown(scenario)
			scenario.recreate()
			assertEquals(first, shown(scenario))
		}
	}

	@Test
	fun activitiesDestroyedBeforeTheirBatchesAreAppliedLeaveTheLastOneWhole() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			repeat(5) { scenario.recreate() }
			val first = shown(scenario)
			scenario.recreate()
			assertEquals(first, shown(scenario))
		}
	}

	private data class Text(val text: String, val bounds: Rect)

	/** The texts on screen, top to bottom, once the app has shown its two. */
	private fun shown(scenario: ActivityScenario<GpuiActivity>): List<Text> {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val texts = onActivity(scenario) { activity ->
				val texts = ArrayList<Text>()
				collect(activity.findViewById(android.R.id.content), texts)
				texts
			}
			if (texts.size == 2 && texts.none { it.bounds.isEmpty }) return texts
			check(SystemClock.uptimeMillis() < deadline) { "the app showed $texts" }
			SystemClock.sleep(16)
		}
	}

	private fun collect(view: View, texts: MutableList<Text>) {
		if (view is ViewGroup) {
			for (index in 0 until view.childCount) collect(view.getChildAt(index), texts)
			return
		}
		val text = view.createAccessibilityNodeInfo().text ?: return
		val bounds = Rect()
		view.getGlobalVisibleRect(bounds)
		texts.add(Text(text.toString(), bounds))
	}

	private fun <T> onActivity(scenario: ActivityScenario<GpuiActivity>, read: (GpuiActivity) -> T): T {
		var result: T? = null
		scenario.onActivity { result = read(it) }
		@Suppress("UNCHECKED_CAST")
		return result as T
	}
}
