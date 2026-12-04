package io.github.namecallfilter.gpui.examples

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import kotlin.math.abs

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

/** What a view draws. */
internal class Drawn(view: View) {
	private val density = view.resources.displayMetrics.density
	private val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)

	init {
		view.draw(Canvas(bitmap))
	}

	/** The color in the middle of the dp that is [x] dp from the left of the view and [y] dp from its top. */
	fun at(x: Int, y: Int): Int = bitmap.getPixel(((x + 0.5f) * density).toInt(), ((y + 0.5f) * density).toInt())

	fun at(vararg points: Pair<Int, Int>): List<Int> = points.map { (x, y) -> at(x, y) }
}
