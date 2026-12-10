package io.github.namecallfilter.gpui

import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A node's box: its fill, its corners, its border, its clip, its shadows and its elevation, with lengths in pixels. It
 * is the background of the view of a node that has any of them or that hears of the view's state, and
 * the view draws the fill as its background.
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

	/** What fills the box under [color], if anything does. */
	var gradient: Wire.Gradient? = null
		set(value) {
			field = value
			changed = true
			invalidateSelf()
		}

	/** What everything that the view draws is cut to, stretched to the box, if it is cut. */
	var clipShape: Wire.Outline? = null
		set(value) {
			field = value
			changed = true
			invalidateSelf()
		}

	/** Is told on each change of the view's state whether the view is pressed and whether it is focused, while it is set. */
	var onState: ((pressed: Boolean, focused: Boolean) -> Unit)? = null

	var borderColor = Color.TRANSPARENT
		set(value) {
			field = value
			invalidateSelf()
		}

	/** Whether the border is an overlay, which takes no room in layout and so does not inset what the view cuts. */
	var borderOverlay = false
		set(value) {
			field = value
			invalidateSelf()
		}

	/** The edge whose border has the gap, as a [Wire.Edge], which is also the edge's index here. */
	var gapEdge = TOP
		set(value) {
			field = value
			invalidateSelf()
		}

	/** Whether [gapStart] is from the right end of a top or a bottom edge, as it is where the app is shown from right to left. */
	var gapFromRight = false

	/** How far along its edge, from the edge's left or top end, or from its right as [gapFromRight] says, the gap in the border starts. */
	var gapStart = 0f
		set(value) {
			field = value
			invalidateSelf()
		}

	/** How long the gap in the border is, which is none while it is 0. */
	var gapLength = 0f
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

	/** How far above its parent the box is, which casts a shadow under it. */
	var elevation = 0f

	/** Whether the box is above its parent, where Android casts its shadow. */
	val raised: Boolean get() = elevation > 0f

	/** The standard deviation of the blur that [blur] gives the view, which decides whether [drawBox] cuts its corners. */
	var blur = 0f
		set(value) {
			field = value
			invalidateSelf()
		}

	/** Whether the box casts any shadow, which the view's parent draws. */
	val castsShadows: Boolean get() = shadows.isNotEmpty() || raised

	/** What casts the shadow of the box's [elevation], from when it first draws one. */
	private var caster: ShadowCaster? = null

	/** The radius of each corner, top left, top right, bottom right and bottom left, as the node's props give it. */
	private val radii = FloatArray(4)

	/** The width of the border along each edge: top, right, bottom and left. */
	private val borderWidths = FloatArray(4)

	/** Whether the box has every value that a new node's box has, which draws nothing. */
	val isEmpty: Boolean
		get() = color == Color.TRANSPARENT && onState == null && borderColor == Color.TRANSPARENT &&
			shadows.isEmpty() && elevation == 0f && blur == 0f && radii.all { it == 0f } && borderWidths.all { it == 0f } &&
			!borderOverlay && gapEdge == TOP && gapStart == 0f && gapLength == 0f && gradient == null && clipShape == null

	/**
	 * Whether the view's outline is its box with its corners, which cuts what the view shows to them.
	 * An outline can cut only to corners of one radius before Android 13, and cuts a blur too, which spreads past the
	 * box, so a box with corners of more than one radius or with a blur is cut by [drawBox].
	 */
	val roundsOutline: Boolean get() = radii[0] > 0 && hasOneRadius && blur == 0f

	private val hasOneRadius: Boolean get() = radii.all { it == radii[0] }

	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG)

	/** Paints [gradient] at the size that the shapes are for. */
	private val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG)

	/** The radii drawn at the size that the shapes are for, as `Path.addRoundRect` takes them. */
	private val corners = FloatArray(8)
	private val innerCorners = FloatArray(8)
	private val outline = Path()
	private val border = Path()
	private val gap = Path()
	private val gapped = Path()
	private val clip = Path()
	private val rect = RectF()

	/** The size that [outline], [border], [clip], [gradientPaint] and each shadow's shape are for, until [changed]. */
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
		onState?.invoke(android.R.attr.state_pressed in state, android.R.attr.state_focused in state)
		return false
	}

	override fun draw(canvas: Canvas) = drawFill(canvas, bounds.width().toFloat(), bounds.height().toFloat())

	/** Fills a box [width] by [height] to its corners. */
	fun drawFill(canvas: Canvas, width: Float, height: Float) {
		if (gradient != null) {
			shape(width, height)
			canvas.drawPath(outline, gradientPaint)
		}
		paint.color = color
		if (paint.alpha == 0) return
		shape(width, height)
		canvas.drawPath(outline, paint)
	}

	override fun getOutline(outline: Outline) {
		shape(bounds.width().toFloat(), bounds.height().toFloat())
		if (hasOneRadius) outline.setRoundRect(bounds, corners[0]) else outline.setRect(bounds)
	}

	/**
	 * Cuts what [canvas] draws next to the corners of a box [width] by [height], where its outline does not, and to its
	 * [clipShape].
	 */
	fun clip(canvas: Canvas, width: Float, height: Float) {
		val cutsCorners = !roundsOutline && radii.any { it > 0f }
		if (!cutsCorners && clipShape == null) return
		shape(width, height)
		if (cutsCorners) canvas.clipPath(outline)
		if (clipShape != null) canvas.clipPath(clip)
	}

	fun drawBorder(canvas: Canvas, width: Float, height: Float) {
		if (Color.alpha(borderColor) == 0 || borderWidths.all { it == 0f }) return
		shape(width, height)
		borderPaint.color = borderColor
		canvas.drawPath(if (gapLength > 0f) cutGap(width, height) else border, borderPaint)
	}

	/**
	 * The border of a box [width] by [height] shaped for that size, with its gap cut out. The gap cuts across its edge's
	 * width, and where it reaches a corner, across the corner's arc, which ends as far in as the corner's radius or the
	 * edge's width, whichever is more. It never cuts the straight part of another edge, which starts past the corner's
	 * radius and past that edge's width.
	 *
	 * The gap is cut out of the border's path, not clipped out of what the canvas draws, as a clip of a shape the GPU has
	 * not drawn yet can take programs of its own, which an emulator compiled for about a fifth of a second on the first
	 * frame that drew it.
	 */
	private fun cutGap(width: Float, height: Float): Path {
		val edge = gapEdge
		val horizontal = edge == TOP || edge == BOTTOM
		val along = if (horizontal) width else height
		val (first, last) = when (edge) {
			TOP -> TOP_LEFT to TOP_RIGHT
			RIGHT -> TOP_RIGHT to BOTTOM_RIGHT
			BOTTOM -> BOTTOM_LEFT to BOTTOM_RIGHT
			else -> TOP_LEFT to BOTTOM_LEFT
		}
		val firstArc = corners[2 * first]
		val lastArc = corners[2 * last]
		val straightFrom = max(firstArc, borderWidths[if (horizontal) LEFT else TOP])
		val straightTo = along - max(lastArc, borderWidths[if (horizontal) RIGHT else BOTTOM])
		val from = if (horizontal && gapFromRight) along - gapStart - gapLength else gapStart
		val to = from + gapLength
		val across = borderWidths[edge]
		gap.rewind()
		cut(width, height, from, min(to, straightFrom), max(across, firstArc))
		cut(width, height, max(from, straightFrom), min(to, straightTo), across)
		cut(width, height, max(from, straightTo), to, max(across, lastArc))
		check(gapped.op(border, gap, Path.Op.DIFFERENCE)) { "the gap is cut out of the border" }
		return gapped
	}

	/** Adds to [gap] the gap's edge from [from] to [to] along it, [depth] in from the edge. */
	private fun cut(width: Float, height: Float, from: Float, to: Float, depth: Float) {
		if (to <= from) return
		when (gapEdge) {
			TOP -> gap.addRect(from, 0f, to, depth, Path.Direction.CW)
			RIGHT -> gap.addRect(width - depth, from, width, to, Path.Direction.CW)
			BOTTOM -> gap.addRect(from, height - depth, to, height, Path.Direction.CW)
			else -> gap.addRect(0f, from, depth, to, Path.Direction.CW)
		}
	}

	/**
	 * Draws the shadows of a box [width] by [height] whose view is drawn with [alpha], in views that fade it by
	 * [fadedBy]: the one that its [elevation] casts, on a canvas that the GPU draws, and then [shadows].
	 */
	fun drawShadows(canvas: Canvas, width: Float, height: Float, alpha: Float, fadedBy: Float) {
		shape(width, height)
		if (raised && canvas.isHardwareAccelerated) {
			val caster = caster ?: ShadowCaster().also { caster = it }
			outline(caster.outline)
			// The views that fade the box fade what they draw, but not a shadow that Android casts.
			caster.draw(canvas, width.toInt(), height.toInt(), elevation, alpha * fadedBy)
		}
		for (shadow in shadows) shadow.draw(canvas, alpha)
	}

	/** Gives [to] the box's shape, at the size it was shaped for last, with each of its corners. */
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

		// A gradient has no direction in a box with no area, and Android throws on one.
		gradientPaint.shader = gradient?.takeIf { width > 0f && height > 0f }?.let { shader(it, width, height) }
		clipShape?.let { shape ->
			shape.segments.transform(Matrix().apply { setScale(width / shape.width, height / shape.height) }, clip)
			clip.fillType = fillType(shape.rule)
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

		const val TOP = Wire.Edge.TOP
		const val RIGHT = Wire.Edge.RIGHT
		const val BOTTOM = Wire.Edge.BOTTOM
		const val LEFT = Wire.Edge.LEFT
	}
}

/**
 * A shadow of a box: the box moved by [dx] and [dy] and grown by [spread] on each side, with the
 * box's corners, blurred with a standard deviation of [blur], all in pixels.
 */
internal class Shadow(private val color: Int, val dx: Float, val dy: Float, blur: Float, val spread: Float) {
	private val path = Path()

	private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
		val radius = blurRadius(blur)
		if (radius > 0f) maskFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
	}

	fun shape(rect: RectF, corners: FloatArray) {
		path.rewind()
		if (!rect.isEmpty) path.addRoundRect(rect, corners, Path.Direction.CW)
	}

	fun draw(canvas: Canvas, alpha: Float) {
		if (path.isEmpty) return
		paint.color = color
		paint.alpha = (paint.alpha * alpha).roundToInt()
		canvas.drawPath(path, paint)
	}
}

/**
 * Casts the shadow of a box that is raised above its parent, as Android casts a raised view's: a render node with the
 * box's outline and nothing in it, at the box's height. `disableZ` right after the node has Android draw it and its
 * shadow there, under the view drawn next, and not after the parent's other views, as it would a raised view.
 */
private class ShadowCaster {
	private val node = RenderNode("shadow")

	/** The box's shape, which the shadow is cast from. */
	val outline = Outline()

	/** Draws the shadow of a box [width] by [height], [elevation] above its parent, faded by [alpha]. */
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
 * and then its border over it, all cut to the box's clip shape.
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
	box.clip(canvas, width, height)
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
	box.drawShadows(canvas, child.width.toFloat(), child.height.toFloat(), child.alpha, fadedBy(child))
	canvas.restoreToCount(saved)
}

/** How much the views of the nodes that [view] is in fade it, each by its opacity. */
private fun fadedBy(view: View): Float {
	var alpha = 1f
	var parent = view.parent
	while (parent is View && parent !is GpuiView) {
		if (parent is NodeView) alpha *= parent.alpha
		parent = parent.parent
	}
	return alpha
}

/**
 * Has the shadows of [view], which its parent draws, and those that Android casts for the views in it, drawn again as
 * faded as its opacity now fades them. The views in it are faded by its opacity as it is drawn, with their other
 * shadows.
 */
internal fun fadeShadows(view: View) {
	(view.parent as? View)?.invalidate()
	if (view is ViewGroup) drawCastShadowsAgain(view)
}

/** Has [group], and each view group in it, that draws a shadow that Android casts draw again. */
private fun drawCastShadowsAgain(group: ViewGroup) {
	for (index in 0 until group.childCount) {
		val child = group.getChildAt(index)
		if ((child.background as? Box)?.raised == true) group.invalidate()
		if (child is ViewGroup) drawCastShadowsAgain(child)
	}
}
