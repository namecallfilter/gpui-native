package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.widget.ImageView
import coil3.dispose
import coil3.load
import kotlin.math.max
import kotlin.math.min

/**
 * The view of an image node. Coil loads the image and keeps the images it has loaded. It stops
 * loading for a view that leaves its window, and loads again for one that comes back.
 */
internal class ImageNodeView(context: Context, override val node: Int, private val host: GpuiView) :
	ImageView(context), InteractiveView, OverflowView {
	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false
	override val overflow = Overflow(this)

	private var fit = Wire.ObjectFit.CONTAIN

	init {
		// Coil loads an image at the size it has for a view that places it with a matrix.
		scaleType = ScaleType.MATRIX
	}

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun onDraw(canvas: Canvas) = drawCut(canvas, overflow) { super.onDraw(it) }

	// An image view asks for a layout whenever it is given an image of another size than the one it
	// had. Whether an image changes the layout is for the layout to say: see [GpuiView.imageLoaded].
	override fun requestLayout() = Unit

	/** Shows the image at the URI [value] once it is loaded, and nothing until then. An empty [value] is no image. */
	fun source(value: String) {
		if (value.isEmpty()) {
			// Coil keeps the image a view was last told to load, and loads it again when the view
			// comes back to a window, until the view is told this.
			dispose()
			setImageDrawable(null)
		} else {
			load(value) {
				listener(onSuccess = { _, result -> host.imageLoaded(node, result.image.width, result.image.height) })
			}
		}
	}

	fun fit(value: Int) {
		fit = value
		place()
	}

	fun grayscale(value: Boolean) {
		colorFilter = if (value) GRAY else null
	}

	override fun setImageDrawable(drawable: Drawable?) {
		super.setImageDrawable(drawable)
		place()
	}

	override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
		super.onSizeChanged(width, height, oldWidth, oldHeight)
		place()
	}

	/** Places the image in the view as [fit] has it. An image that is not scaled to the view has a dp for each of its pixels. */
	private fun place() {
		val image = drawable ?: return
		val natural = resources.displayMetrics.density
		val across = width.toFloat() / image.intrinsicWidth
		val down = height.toFloat() / image.intrinsicHeight
		val matrix = Matrix()
		fun centered(scale: Float) {
			matrix.setScale(scale, scale)
			matrix.postTranslate((width - image.intrinsicWidth * scale) / 2, (height - image.intrinsicHeight * scale) / 2)
		}
		when (fit) {
			Wire.ObjectFit.FILL -> matrix.setScale(across, down)
			Wire.ObjectFit.CONTAIN -> centered(min(across, down))
			Wire.ObjectFit.COVER -> centered(max(across, down))
			Wire.ObjectFit.SCALE_DOWN -> centered(min(natural, min(across, down)))
			Wire.ObjectFit.NONE -> matrix.setScale(natural, natural)
			else -> throw IllegalArgumentException("unknown object fit $fit")
		}
		imageMatrix = matrix
	}

	private companion object {
		val GRAY = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
	}
}
