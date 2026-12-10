package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.drawable.Drawable
import android.widget.ImageView
import coil3.size.Size
import kotlin.math.max
import kotlin.math.min

/** The view of an image node. It shows the node's children in the place of the image until it has the image. */
internal class ImageNodeView(context: Context, node: Int, private val host: GpuiView, drags: Drags) :
	ContainerView(context, node, drags),
	DrawingView {
	override var mirrored = false
		set(value) {
			field = value
			invalidate()
		}

	private var source = ""
	private var image: LoadedImage? = null
	private var fit = Wire.ObjectFit.CONTAIN
	private var grayscale = false

	/** Where the next image that is loaded is kept, a [Wire.ImageCachePolicy]. */
	var cachePolicy = Wire.ImageCachePolicy.MEMORY_AND_DISK

	/** Where the image is drawn in the view, at the size that its bounds have. */
	private val placement = Matrix()

	/** Whether the app is told how the load of the image stands, which it is told at once where that is known. */
	var reportsLoad = false
		set(value) {
			field = value
			load?.let(::report)
		}

	/** How the load of the image stands, a [Wire.ImageLoad], once the app can be told. */
	private var load: Int? = null

	private val stillLoading = Runnable { report(Wire.ImageLoad.LOADING) }

	init {
		setWillNotDraw(false)
	}

	override fun onDraw(canvas: Canvas) {
		val drawable = image?.drawable ?: return
		drawCut(canvas, overflow) {
			val saved = it.save()
			it.concat(placement)
			if (mirrored) it.scale(-1f, 1f, drawable.bounds.exactCenterX(), 0f)
			drawable.draw(it)
			it.restoreToCount(saved)
		}
	}

	// The app takes the children away once it hears that the image is loaded, which is after the image is drawn.
	override fun dispatchDraw(canvas: Canvas) {
		if (image?.drawable == null) super.dispatchDraw(canvas)
	}

	override fun verifyDrawable(who: Drawable): Boolean = super.verifyDrawable(who) || image?.drawable === who

	override fun getAccessibilityClassName(): CharSequence = ImageView::class.java.name

	/** Shows the image at the URI [value] once it is loaded. An empty [value] is no image. */
	fun source(value: String) {
		detachImage()
		source = value
		load = null
		image = if (value.isEmpty()) {
			null
		} else {
			LoadedImage(this, host.animatedImages, value, Size.ORIGINAL, failed = { ended(Wire.ImageLoad.FAILED) }) { image, drawable ->
				drawable.callback = this
				show(drawable)
				host.imageLoaded(node, image.width, image.height)
				ended(Wire.ImageLoad.LOADED)
			}
		}
		invalidate()
		if (isAttachedToWindow) attachImage()
	}

	fun stopLoading() {
		removeCallbacks(stillLoading)
		image?.stopLoading()
	}

	private fun attachImage() {
		val image = image ?: return
		if (image.drawable == null) postDelayed(stillLoading, LOADING_DELAY)
		image.attach(cachePolicy)
	}

	private fun detachImage() {
		removeCallbacks(stillLoading)
		image?.detach()
	}

	private fun ended(load: Int) {
		removeCallbacks(stillLoading)
		report(load)
	}

	private fun report(load: Int) {
		this.load = load
		if (reportsLoad) Bridge.nativeImageLoad(node, source, load)
	}

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		attachImage()
	}

	override fun onDetachedFromWindow() {
		detachImage()
		super.onDetachedFromWindow()
	}

	fun fit(value: Int) {
		fit = value
		image?.drawable?.let(::show)
	}

	fun grayscale(value: Boolean) {
		grayscale = value
		image?.drawable?.let(::show)
	}

	override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
		super.onSizeChanged(width, height, oldWidth, oldHeight)
		image?.drawable?.let(::show)
	}

	/** Draws [drawable] in the view as [fit] has it. */
	private fun show(drawable: Drawable) {
		// The drawables of one resource share their color filter until they are told not to.
		drawable.mutate().colorFilter = if (grayscale) GRAY else null
		invalidate()
		place(drawable, fit, width, height, resources.displayMetrics.density, layoutDirection == LAYOUT_DIRECTION_RTL, placement)
	}

	private companion object {
		/** How long an image loads, in milliseconds, before the app is told that it is loading, as in GPUI. */
		const val LOADING_DELAY = 200L
	}
}

/** What draws an image in grayscale. */
internal val GRAY = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })

/**
 * Has [drawable] drawn with [placement] in a box [width] by [height] pixels as the [Wire.ObjectFit] [fit] has it. An image
 * that is not scaled to the box has [natural] pixels for each of its own, and is against the box's right edge if
 * [fromRight] or else its left. One with no size of its own, like a color, fills the box.
 */
internal fun place(drawable: Drawable, fit: Int, width: Int, height: Int, natural: Float, fromRight: Boolean, placement: Matrix) {
	placement.reset()
	val imageWidth = drawable.intrinsicWidth
	val imageHeight = drawable.intrinsicHeight
	if (imageWidth <= 0 || imageHeight <= 0) return drawable.setBounds(0, 0, width, height)
	drawable.setBounds(0, 0, imageWidth, imageHeight)
	val across = width.toFloat() / imageWidth
	val down = height.toFloat() / imageHeight
	fun centered(scale: Float) {
		placement.setScale(scale, scale)
		placement.postTranslate((width - imageWidth * scale) / 2, (height - imageHeight * scale) / 2)
	}
	when (fit) {
		Wire.ObjectFit.FILL -> placement.setScale(across, down)
		Wire.ObjectFit.CONTAIN -> centered(min(across, down))
		Wire.ObjectFit.COVER -> centered(max(across, down))
		Wire.ObjectFit.SCALE_DOWN -> centered(min(natural, min(across, down)))
		Wire.ObjectFit.NONE -> {
			placement.setScale(natural, natural)
			if (fromRight) placement.postTranslate(width - imageWidth * natural, 0f)
		}
		else -> throw IllegalArgumentException("unknown object fit $fit")
	}
}
