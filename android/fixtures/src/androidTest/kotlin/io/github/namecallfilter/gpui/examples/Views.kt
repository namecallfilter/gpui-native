package io.github.namecallfilter.gpui.examples

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** The width and the height of a view in pixels, and how many pixels the view's screen has to the dp. */
internal data class Size(val width: Int, val height: Int, val density: Float) {
	constructor(view: View) : this(view.width, view.height, view.resources.displayMetrics.density)

	/** Whether this is [width] by [height] dp, to the pixel that a frame is rounded to. */
	fun isDp(width: Int, height: Int): Boolean = abs(this.width - width * density) <= 1 && abs(this.height - height * density) <= 1
}

/** Where a view is in its parent and how large it is, in pixels, and how many pixels the view's screen has to the dp. */
internal data class Frame(val x: Int, val y: Int, val width: Int, val height: Int, val density: Float) {
	constructor(view: View) : this(view.left, view.top, view.width, view.height, view.resources.displayMetrics.density)

	/**
	 * Whether this is [x] and [y] dp from the top left of its parent and [width] by [height] dp, to the pixel
	 * that a frame is rounded to.
	 */
	fun isDp(x: Int, y: Int, width: Int, height: Int): Boolean =
		listOf(this.x to x, this.y to y, this.width to width, this.height to height).all { (pixels, dp) -> abs(pixels - dp * density) <= 1 }
}

/** What a view draws, or what [bitmap] shows of one at [density] pixels to the dp. */
internal class Drawn(private val bitmap: Bitmap, private val density: Float) {
	constructor(view: View) : this(
		Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) },
		view.resources.displayMetrics.density,
	)

	/** The color in the middle of the dp that is [x] dp from the left of the view and [y] dp from its top. */
	fun at(x: Int, y: Int): Int = bitmap.getPixel(((x + 0.5f) * density).toInt(), ((y + 0.5f) * density).toInt())

	fun at(vararg points: Pair<Int, Int>): List<Int> = points.map { (x, y) -> at(x, y) }

	/** Whether this shows what [other] does, pixel for pixel. */
	fun sameAs(other: Drawn): Boolean = bitmap.sameAs(other.bitmap)

	/** The color of the first pixel drawn opaque, as a text is inside its strokes, or null if none is. */
	fun opaque(): Int? {
		val pixels = IntArray(bitmap.width * bitmap.height)
		bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
		return pixels.firstOrNull { it ushr 24 == 0xff }
	}
}

/** What the view that holds [view] draws in the bounds of [view] and [room] dp around them. */
internal fun drawnAround(view: View, room: Int): Drawn {
	val density = view.resources.displayMetrics.density
	val edge = (room * density).roundToInt()
	val bitmap = Bitmap.createBitmap(view.width + 2 * edge, view.height + 2 * edge, Bitmap.Config.ARGB_8888)
	(view.parent as View).draw(Canvas(bitmap).apply { translate(edge - view.left.toFloat(), edge - view.top.toFloat()) })
	return Drawn(bitmap, density)
}

/**
 * Waits until the screen shows [color], or a color with each channel within [tolerance] of its,
 * in the middle of the dp that is [x] dp from the left of the view that [view] picks and [y] dp
 * from its top, and fails if it does not in ten seconds. Where [Drawn] is what a view draws now,
 * the screen shows what it drew when it was last drawn, which is again only once it asks to be.
 */
internal fun awaitShown(scenario: ActivityScenario<GpuiActivity>, color: Int, x: Int, y: Int, tolerance: Int = 0, view: (GpuiActivity) -> View) =
	awaitScreen(scenario, x, y, "#${Integer.toHexString(color)}, to within $tolerance,", view) { shown ->
		(0 until 32 step 8).all { abs((shown shr it and 0xff) - (color shr it and 0xff)) <= tolerance }
	}

/**
 * Waits until the screen shows a color that [shows] takes, [wanted], in the middle of the dp that is [x] dp from the
 * left of the view that [view] picks and [y] dp from its top, as [awaitShown] does.
 */
internal fun awaitScreen(
	scenario: ActivityScenario<GpuiActivity>,
	x: Int,
	y: Int,
	wanted: String,
	view: (GpuiActivity) -> View,
	shows: (Int) -> Boolean,
) {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val (left, top) = onActivity(scenario) { activity ->
			val shown = view(activity)
			val origin = IntArray(2).also { shown.getLocationOnScreen(it) }
			val density = shown.resources.displayMetrics.density
			origin[0] + floor((x + 0.5f) * density).toInt() to origin[1] + floor((y + 0.5f) * density).toInt()
		}
		val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
		val shown = screen.getPixel(left, top)
		screen.recycle()
		if (shows(shown)) return
		check(SystemClock.uptimeMillis() < deadline) { "the screen shows #${Integer.toHexString(shown)} where $wanted should be" }
		SystemClock.sleep(50)
	}
}

/** The views of the canvas nodes of [activity], in the order the app shows them. */
internal fun canvases(activity: Activity): List<View> {
	val found = ArrayList<View>()
	collectCanvases(activity.findViewById(android.R.id.content), found)
	return found
}

private fun collectCanvases(view: View, found: MutableList<View>) {
	if (view.javaClass.simpleName == "CanvasNodeView") found.add(view)
	if (view is ViewGroup) for (index in 0 until view.childCount) collectCanvases(view.getChildAt(index), found)
}

/** How long the screen stands still once a view has stopped, in ms, past any gap between two frames as it moves. */
private const val STILL = 1_500L

/** The width, in pixels, of the view that [view] picks in each frame drawn from when [start] runs, as [everyFrame] reads. */
internal fun widths(view: (GpuiActivity) -> View, start: (GpuiActivity) -> Unit): List<Int> = everyFrame(view, View::getWidth, start)

/** What [read] reads of the view that [view] picks in each frame drawn from when [start] runs, as [frames] reads. */
internal fun <T> everyFrame(view: (GpuiActivity) -> View, read: (View) -> T, start: (GpuiActivity) -> Unit): List<T> {
	val watched = now(view)
	return frames({ read(watched) }, start)
}

/**
 * What [read] reads of the activity in each frame drawn from when [start] runs until the screen has stood still for
 * 1.5 s, read as each frame is about to be drawn: a view that moves is laid out on every frame, which leaves a slow device
 * no idle time to wait for.
 */
internal fun <T> frames(read: (GpuiActivity) -> T, start: (GpuiActivity) -> Unit): List<T> {
	val frames = ArrayList<Pair<Long, T>>()
	val (observer, listener) = now { activity ->
		val listener = ViewTreeObserver.OnPreDrawListener {
			frames += SystemClock.uptimeMillis() to read(activity)
			true
		}
		val observer = activity.window.decorView.viewTreeObserver
		observer.addOnPreDrawListener(listener)
		start(activity)
		observer to listener
	}
	val deadline = SystemClock.uptimeMillis() + 30_000
	while (now { frames.isEmpty() || SystemClock.uptimeMillis() - frames.last().first < STILL }) {
		check(SystemClock.uptimeMillis() < deadline) { "the screen still moves after 30 s, through ${now { frames.map { it.second } }}" }
		SystemClock.sleep(50)
	}
	return now {
		observer.removeOnPreDrawListener(listener)
		frames.map { it.second }
	}
}
