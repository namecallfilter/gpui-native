package io.github.namecallfilter.gpui.examples

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.namecallfilter.gpui.GpuiActivity
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CanvasTest {
	@Test
	fun aCanvasWithAnAbsoluteSizeShowsItsDrawingInItsFirstFrame() {
		val firstFrame = AtomicReference<Drawn?>()
		// The registry holds its callbacks weakly, so this one is kept here until the test ends.
		val callback = ActivityLifecycleCallback { activity, stage ->
			if (stage == Stage.CREATED) firstFrame(activity) { firstFrame.set(it) }
		}
		ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback)
		try {
			ActivityScenario.launch(GpuiActivity::class.java).use {
				val drawn = waitFor("the canvas's first frame") { firstFrame.get() }
				assertTrue("the canvas is ${drawn.width} by ${drawn.height} px", drawn.isDp(120f, 80f))
				assertEquals("left half", RED, drawn.at(30f, 40f))
				assertEquals("right half", BLUE, drawn.at(90f, 40f))
			}
		} finally {
			ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(callback)
		}
	}

	@Test
	fun aCanvasSizedByLayoutShowsItsDrawingAtItsNewSizeAfterAResize() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			resize(scenario, "Narrow", 100f)
			resize(scenario, "Wide", 200f)
		}
	}

	@Test
	fun aQuadIsDrawnAsANodesBoxIs() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val drawn = waitFor("the quad's canvas laid out") {
				onActivity(scenario) { activity -> canvases(activity).getOrNull(3)?.takeIf { it.width > 0 }?.let(::Drawn) }
			}
			// The quad is 10 dp inside the canvas, round only at its top left, and its border is 8 dp
			// wide on the left and 2 dp on the other sides.
			assertEquals("outside the quad", Color.TRANSPARENT, drawn.at(5f, 30f))
			assertEquals("fill", GREEN, drawn.at(60f, 30f))
			assertEquals("left border", BLACK, drawn.at(16f, 30f))
			assertEquals("past the round top left corner", Color.TRANSPARENT, drawn.at(11f, 11f))
			assertEquals("in the square top right corner", BLACK, drawn.at(109f, 11f))
		}
	}

	/** Taps [button], and waits until the canvas in the box is [width] dp wide and drawn at that width. */
	private fun resize(scenario: ActivityScenario<GpuiActivity>, button: String, width: Float) {
		tap(texts(scenario) { texts -> texts.any { it.text == button } }.first { it.text == button })
		waitFor("the canvas drawn $width dp wide") {
			val drawn = onActivity(scenario) { Drawn(canvases(it)[1]) }
			// A drawing made for another width and scaled to this one has a square of another width in the corner.
			drawn.takeIf {
				it.isDp(width, 60f) &&
					it.at(width - SQUARE / 2, SQUARE / 2) == RED &&
					it.at(width - SQUARE * 3 / 2, SQUARE / 2) == GRAY
			}
		}
	}

	/** What a canvas view draws, with how many pixels its screen has to the dp. */
	private class Drawn(val bitmap: Bitmap, val density: Float) {
		constructor(view: View) : this(snapshot(view), view.resources.displayMetrics.density)

		val width get() = bitmap.width
		val height get() = bitmap.height

		fun isDp(width: Float, height: Float): Boolean =
			kotlin.math.abs(this.width - width * density) <= 1 && kotlin.math.abs(this.height - height * density) <= 1

		/** The color at [x], [y] dp, as `0xAARRGGBB`. */
		fun at(x: Float, y: Float): Int = bitmap.getPixel((x * density).toInt(), (y * density).toInt())
	}

	private companion object {
		const val RED = 0xffff0000.toInt()
		const val BLUE = 0xff0000ff.toInt()
		const val GRAY = 0xffdddddd.toInt()
		const val GREEN = 0xff00aa00.toInt()
		const val BLACK = 0xff000000.toInt()
		const val SQUARE = 20f

		/**
		 * Calls [drawn] with what the first canvas of [activity] draws in the first frame that has it laid out, as the
		 * frame is drawn.
		 */
		fun firstFrame(activity: Activity, drawn: (Drawn) -> Unit) {
			val observer = activity.window.decorView.viewTreeObserver
			observer.addOnPreDrawListener(
				object : ViewTreeObserver.OnPreDrawListener {
					override fun onPreDraw(): Boolean {
						val canvas = canvases(activity).firstOrNull()?.takeIf { it.isLaidOut && it.width > 0 } ?: return true
						drawn(Drawn(canvas))
						activity.window.decorView.viewTreeObserver.removeOnPreDrawListener(this)
						return true
					}
				},
			)
		}

		/** The views of the canvas nodes of [activity], in the order the app shows them. */
		fun canvases(activity: Activity): List<View> {
			val found = ArrayList<View>()
			collect(activity.findViewById(android.R.id.content), found)
			return found
		}

		fun collect(view: View, found: MutableList<View>) {
			if (view.javaClass.simpleName == "CanvasNodeView") found.add(view)
			if (view is ViewGroup) for (index in 0 until view.childCount) collect(view.getChildAt(index), found)
		}

		fun snapshot(view: View): Bitmap {
			val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
			view.draw(Canvas(bitmap))
			return bitmap
		}

		/** What [read] returns once it returns something, within ten seconds. */
		fun <T : Any> waitFor(what: String, read: () -> T?): T {
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (true) {
				read()?.let { return it }
				check(SystemClock.uptimeMillis() < deadline) { "never saw $what" }
				SystemClock.sleep(16)
			}
		}
	}
}
