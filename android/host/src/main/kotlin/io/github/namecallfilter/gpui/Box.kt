package io.github.namecallfilter.gpui

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A node's box: its fill, its corners, its border, its shadows and its elevation, with lengths in pixels. It is the
 * background of the view of a node that has any of them or that hears of the view being pressed,
 * and the view draws the fill as its background.
 *
 * The view draws the rest with [drawBox] and its parent with [drawShadows]: what the view shows is
 * cut to the corners, the border is drawn over it, and the shadows under the view, past its
 * bounds, where Android cuts what a view draws.
 *
 * [drawFill] and [drawBorder] draw the box at any size, from the canvas's origin, in the canvas's units. A canvas
 * node draws each of its quads with them, from a box that is no view's background.
 */
internal class Box : Drawable() {
	/** As `0xAARRGGBB`. */
	var color = Color.TRANSPARENT
		set(value) {
			field = value
			invalidateSelf()
		}

	/** Is told on each change of the view's state whether the view is pressed, while it is set. */
	var onPressed: ((Boolean) -> Unit)? = null

	var borderColor = Color.TRANSPARENT
		set(value) {
			field = value
			invalidateSelf()
		}

	/** The shadows, the one drawn first first. */
	var shadows = emptyList<Shadow>()
		set(value) {
			field = value
			changed = true
		}

	/** How far above its parent the box is, which casts a shadow under it from Android 10 on. */
	var elevation = 0f

	/** Whether the box casts any shadow, which the view's parent draws. */
	val castsShadows: Boolean get() = shadows.isNotEmpty() || elevation > 0f

	/** What casts the shadow of the box's [elevation], from when it first draws one. */
	private var caster: ShadowCaster? = null

	/** The radius of each corner, top left, top right, bottom right and bottom left, as the node's props give it. */
	private val radii = FloatArray(4)

	/** The width of the border along each edge: top, right, bottom and left. */
	private val borderWidths = FloatArray(4)

	/** Whether the box has every value that a new node's box has, which draws nothing. */
	val isEmpty: Boolean
		get() = color == Color.TRANSPARENT && onPressed == null && borderColor == Color.TRANSPARENT &&
			shadows.isEmpty() && elevation == 0f && radii.all { it == 0f } && borderWidths.all { it == 0f }

	/**
	 * Whether the view's outline is its box with its corners, which cuts what the view shows to them.
	 * An outline can cut only to corners of one radius before Android 13, so a box with corners of
	 * more than one radius is cut by [drawBox].
	 */
	val roundsOutline: Boolean get() = radii[0] > 0 && hasOneRadius

	private val hasOneRadius: Boolean get() = radii.all { it == radii[0] }

	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG)

	/** The radii drawn at the size that the shapes are for, as `Path.addRoundRect` takes them. */
	private val corners = FloatArray(8)
	private val innerCorners = FloatArray(8)
	private val outline = Path()
	private val border = Path()
	private val rect = RectF()

	/** The size that [outline], [border] and each shadow's shape are for, until [changed]. */
	private var shapedWidth = 0f
	private var shapedHeight = 0f
	private var changed = true

	fun radius(corner: Int): Float = radii[corner]

	fun setRadius(corner: Int, radius: Float) {
		radii[corner] = radius
		changed = true
		invalidateSelf()
	}

	fun borderWidth(edge: Int): Float = borderWidths[edge]

	fun setBorderWidth(edge: Int, width: Float) {
		borderWidths[edge] = width
		changed = true
		invalidateSelf()
	}

	// A view tells its background each change of its state only if the background is stateful, and
	// draws it again when `onStateChange` returns true.
	override fun isStateful(): Boolean = true

	override fun onStateChange(state: IntArray): Boolean {
		onPressed?.invoke(android.R.attr.state_pressed in state)
		return false
	}

	override fun draw(canvas: Canvas) = drawFill(canvas, bounds.width().toFloat(), bounds.height().toFloat())

	/** Fills a box [width] by [height] to its corners. */
	fun drawFill(canvas: Canvas, width: Float, height: Float) {
		paint.color = color
		if (paint.alpha == 0) return
		shape(width, height)
		canvas.drawPath(outline, paint)
	}

	override fun getOutline(outline: Outline) {
		shape(bounds.width().toFloat(), bounds.height().toFloat())
		if (hasOneRadius) outline.setRoundRect(bounds, corners[0]) else outline.setRect(bounds)
	}

	/** Cuts what [canvas] draws next to the corners of a box [width] by [height], where its outline does not. */
	fun clipCorners(canvas: Canvas, width: Float, height: Float) {
		if (hasOneRadius) return
		shape(width, height)
		canvas.clipPath(outline)
	}

	fun drawBorder(canvas: Canvas, width: Float, height: Float) {
		if (Color.alpha(borderColor) == 0 || borderWidths.all { it == 0f }) return
		shape(width, height)
		borderPaint.color = borderColor
		canvas.drawPath(border, borderPaint)
	}

	/**
	 * Draws the shadows of a box [width] by [height] whose view is drawn with [alpha]: the one that its [elevation] casts,
	 * on a canvas that the GPU draws from Android 10 on, and then [shadows].
	 */
	fun drawShadows(canvas: Canvas, width: Float, height: Float, alpha: Float) {
		shape(width, height)
		if (elevation > 0f && canvas.isHardwareAccelerated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			val caster = caster ?: ShadowCaster().also { caster = it }
			outline(caster.outline)
			caster.draw(canvas, width.toInt(), height.toInt(), elevation, alpha)
		}
		for (shadow in shadows) shadow.draw(canvas, alpha)
	}

	/** Gives [to] the box's shape, at the size it was shaped for last, with each of its corners. */
	@RequiresApi(Build.VERSION_CODES.Q)
	private fun outline(to: Outline) {
		when {
			hasOneRadius -> to.setRoundRect(0, 0, shapedWidth.toInt(), shapedHeight.toInt(), corners[0])
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> to.setPath(outline)
			// A box's outline is convex, which is all that Android 10 casts a shadow from.
			else -> @Suppress("DEPRECATION") to.setConvexPath(outline)
		}
	}

	/** Shapes the box for a size of [width] by [height], with its corners no rounder than half its shorter side, as GPUI has them. */
	private fun shape(width: Float, height: Float) {
		if (!changed && width == shapedWidth && height == shapedHeight) return
		changed = false
		shapedWidth = width
		shapedHeight = height
		val half = min(width, height) / 2
		for (corner in 0 until 4) {
			val radius = min(radii[corner], half)
			corners[2 * corner] = radius
			corners[2 * corner + 1] = radius
		}
		rect.set(0f, 0f, width, height)
		outline.rewind()
		outline.addRoundRect(rect, corners, Path.Direction.CW)

		// The border's inner edge is the outer one moved in by the width of each side, with each
		// corner an ellipse that is as much less wide and high as its sides are. It goes the other
		// way around, so what is inside it is outside the border.
		val (top, right, bottom, left) = borderWidths
		border.rewind()
		border.addPath(outline)
		rect.set(left, top, width - right, height - bottom)
		if (!rect.isEmpty) {
			val inset = floatArrayOf(left, top, right, top, right, bottom, left, bottom)
			for (index in innerCorners.indices) innerCorners[index] = max(corners[index] - inset[index], 0f)
			border.addRoundRect(rect, innerCorners, Path.Direction.CCW)
		}

		for (shadow in shadows) {
			rect.set(0f, 0f, width, height)
			rect.offset(shadow.dx, shadow.dy)
			rect.inset(-shadow.spread, -shadow.spread)
			shadow.shape(rect, corners)
		}
	}

	override fun setAlpha(alpha: Int) = Unit

	override fun setColorFilter(colorFilter: ColorFilter?) = Unit

	@Deprecated("Deprecated in Java")
	override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

	companion object {
		const val TOP_LEFT = 0
		const val TOP_RIGHT = 1
		const val BOTTOM_RIGHT = 2
		const val BOTTOM_LEFT = 3

		const val TOP = 0
		const val RIGHT = 1
		const val BOTTOM = 2
		const val LEFT = 3
	}
}

/**
 * A shadow of a box: the box moved by [dx] and [dy] and grown by [spread] on each side, with the
 * box's corners, blurred with a standard deviation of [blur], all in pixels.
 */
internal class Shadow(private val color: Int, val dx: Float, val dy: Float, private val blur: Float, val spread: Float) {
	private val path = Path()

	// Android takes a blur as a radius, which it turns into a standard deviation as 0.57735 times
	// the radius plus a half pixel.
	private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		if (blur > 0.5f) maskFilter = BlurMaskFilter((blur - 0.5f) / 0.57735f, BlurMaskFilter.Blur.NORMAL)
	}

	/**
	 * The shadow blurred into an alpha-only bitmap, on a version of Android that blurs only in
	 * software. Past its corners and the reach of the blur from each end, a shadow is the same along
	 * its length, so the bitmap is of a shadow no longer than that, and its middle column and row are
	 * stretched over the rest.
	 */
	private var mask: Bitmap? = null
	private val maskPaint = Paint(Paint.FILTER_BITMAP_FLAG)

	/** The edges of the three columns and the three rows of [mask], and where each is drawn. */
	private val maskXs = IntArray(4)
	private val maskYs = IntArray(4)
	private val drawnXs = FloatArray(4)
	private val drawnYs = FloatArray(4)
	private val from = Rect()
	private val to = RectF()

	fun shape(rect: RectF, corners: FloatArray) {
		path.rewind()
		mask = null
		if (rect.isEmpty) return
		path.addRoundRect(rect, corners, Path.Direction.CW)
		if (paint.maskFilter == null || Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return
		// A blur reaches about three standard deviations past the shape.
		val reach = ceil(3 * blur)
		val end = ceil(corners.max() + reach)
		val width = min(rect.width(), 2 * end + 1)
		val height = min(rect.height(), 2 * end + 1)
		val mask = Bitmap.createBitmap(ceil(width + 2 * reach).toInt(), ceil(height + 2 * reach).toInt(), Bitmap.Config.ALPHA_8)
		to.set(reach, reach, reach + width, reach + height)
		val shape = Path().apply { addRoundRect(to, corners, Path.Direction.CW) }
		paint.color = Color.BLACK
		Canvas(mask).drawPath(shape, paint)
		cut(maskXs, drawnXs, mask.width, rect.left - reach, rect.width() - width)
		cut(maskYs, drawnYs, mask.height, rect.top - reach, rect.height() - height)
		this.mask = mask
	}

	/** Cuts a side of [mask] [length] long, drawn from [start], at its middle, which is drawn [stretch] longer. */
	private fun cut(edges: IntArray, drawn: FloatArray, length: Int, start: Float, stretch: Float) {
		edges[0] = 0
		edges[1] = length / 2
		edges[2] = length / 2 + 1
		edges[3] = length
		for (index in edges.indices) drawn[index] = start + edges[index] + if (index >= 2) stretch else 0f
	}

	fun draw(canvas: Canvas, alpha: Float) {
		if (path.isEmpty) return
		val mask = mask
		val paint = if (mask == null) paint else maskPaint
		paint.color = color
		paint.alpha = (paint.alpha * alpha).roundToInt()
		if (mask == null) {
			canvas.drawPath(path, paint)
			return
		}
		// The paint's color is drawn where an alpha-only bitmap covers.
		for (column in 0 until 3) {
			for (row in 0 until 3) {
				from.set(maskXs[column], maskYs[row], maskXs[column + 1], maskYs[row + 1])
				to.set(drawnXs[column], drawnYs[row], drawnXs[column + 1], drawnYs[row + 1])
				canvas.drawBitmap(mask, from, to, paint)
			}
		}
	}
}

/**
 * Casts the shadow of a box that is raised above its parent, as Android casts a raised view's: a render node with the
 * box's outline and nothing in it, at the box's height. `disableZ` right after the node has Android draw it and its
 * shadow there, under the view drawn next, and not after the parent's other views, as it would a raised view.
 */
@RequiresApi(Build.VERSION_CODES.Q)
private class ShadowCaster {
	private val node = RenderNode("shadow")

	/** The box's shape, which the shadow is cast from. */
	val outline = Outline()

	/** Draws the shadow of a box [width] by [height], [elevation] above its parent, whose view is drawn with [alpha]. */
	fun draw(canvas: Canvas, width: Int, height: Int, elevation: Float, alpha: Float) {
		node.setPosition(0, 0, width, height)
		node.elevation = elevation
		outline.alpha = alpha
		node.setOutline(outline)
		canvas.enableZ()
		canvas.drawRenderNode(node)
		canvas.disableZ()
		// A view group draws its children with Z enabled, which `disableZ` ended.
		canvas.enableZ()
	}
}

/**
 * Draws this view with [drawView], which is the view's own `draw`, cut to the corners of its box,
 * and then its border over it.
 */
internal inline fun View.drawBox(canvas: Canvas, drawView: (Canvas) -> Unit) {
	val box = background as? Box
	if (box == null) {
		drawView(canvas)
		return
	}
	val saved = canvas.save()
	// The canvas is moved by how far the view is scrolled, and the view's box is not.
	val x = scrollX.toFloat()
	val y = scrollY.toFloat()
	val width = this.width.toFloat()
	val height = this.height.toFloat()
	canvas.translate(x, y)
	box.clipCorners(canvas, width, height)
	canvas.translate(-x, -y)
	drawView(canvas)
	canvas.translate(x, y)
	box.drawBorder(canvas, width, height)
	canvas.restoreToCount(saved)
}

/**
 * Draws the shadows of [child], the view that a view group draws next on [canvas], under where it
 * is drawn, moved, scaled and turned as it is. A view group calls this as it draws each of its
 * children, so a shadow is cut to the view group as anything in it is.
 */
internal fun drawShadows(canvas: Canvas, child: View) {
	val box = child.background as? Box ?: return
	if (!box.castsShadows) return
	val saved = canvas.save()
	canvas.translate(child.left.toFloat(), child.top.toFloat())
	if (!child.matrix.isIdentity) canvas.concat(child.matrix)
	box.drawShadows(canvas, child.width.toFloat(), child.height.toFloat(), child.alpha)
	canvas.restoreToCount(saved)
}
