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

internal class Box : Drawable() {
	var color = Color.TRANSPARENT
		set(value) {
			field = value
			invalidateSelf()
		}

	var gradient: Wire.Gradient? = null
		set(value) {
			field = value
			changed = true
			invalidateSelf()
		}

	var clipShape: Wire.Outline? = null
		set(value) {
			field = value
			changed = true
			invalidateSelf()
		}

	var onState: ((pressed: Boolean, focused: Boolean) -> Unit)? = null

	var borderColor = Color.TRANSPARENT
		set(value) {
			field = value
			invalidateSelf()
		}

	var borderOverlay = false
		set(value) {
			field = value
			invalidateSelf()
		}

	var gapEdge = TOP
		set(value) {
			field = value
			invalidateSelf()
		}

	var gapFromRight = false

	var gapStart = 0f
		set(value) {
			field = value
			invalidateSelf()
		}

	var gapLength = 0f
		set(value) {
			field = value
			invalidateSelf()
		}

	var shadows = emptyList<Shadow>()
		set(value) {
			field = value
			changed = true
		}

	var elevation = 0f

	val raised: Boolean get() = elevation > 0f

	var blur = 0f
		set(value) {
			field = value
			invalidateSelf()
		}

	val castsShadows: Boolean get() = shadows.isNotEmpty() || raised

	private var caster: ShadowCaster? = null

	private val radii = FloatArray(4)

	private val borderWidths = FloatArray(4)

	val isEmpty: Boolean
		get() = color == Color.TRANSPARENT && onState == null && borderColor == Color.TRANSPARENT &&
			shadows.isEmpty() && elevation == 0f && blur == 0f && radii.all { it == 0f } && borderWidths.all { it == 0f } &&
			!borderOverlay && gapEdge == TOP && gapStart == 0f && gapLength == 0f && gradient == null && clipShape == null

	// Outline clipping only supports uniform corner radii pre-API 33 and clips blur spread, so fall back to drawBox path clipping otherwise.
	val roundsOutline: Boolean get() = radii[0] > 0 && hasOneRadius && blur == 0f

	private val hasOneRadius: Boolean get() = radii.all { it == radii[0] }

	private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val gradientPaint = Paint(Paint.ANTI_ALIAS_FLAG)
	private val corners = FloatArray(8)
	private val innerCorners = FloatArray(8)
	private val outline = Path()
	private val border = Path()
	private val gap = Path()
	private val gapped = Path()
	private val clip = Path()
	private val rect = RectF()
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

	// Stateful so the host view forwards pressed/focused state changes; returning false avoids redrawing.
	override fun isStateful(): Boolean = true

	override fun onStateChange(state: IntArray): Boolean {
		onState?.invoke(android.R.attr.state_pressed in state, android.R.attr.state_focused in state)
		return false
	}

	override fun draw(canvas: Canvas) = drawFill(canvas, bounds.width().toFloat(), bounds.height().toFloat())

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

	// Subtract the gap from the border path rather than using canvas clipOutPath, which triggers
	// expensive GPU shader compilation (~200ms on emulator) on first draw.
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

	private fun cut(width: Float, height: Float, from: Float, to: Float, depth: Float) {
		if (to <= from) return
		when (gapEdge) {
			TOP -> gap.addRect(from, 0f, to, depth, Path.Direction.CW)
			RIGHT -> gap.addRect(width - depth, from, width, to, Path.Direction.CW)
			BOTTOM -> gap.addRect(from, height - depth, to, height, Path.Direction.CW)
			else -> gap.addRect(0f, from, depth, to, Path.Direction.CW)
		}
	}

	fun drawShadows(canvas: Canvas, width: Float, height: Float, alpha: Float, fadedBy: Float) {
		shape(width, height)
		if (raised && canvas.isHardwareAccelerated) {
			val caster = caster ?: ShadowCaster().also { caster = it }
			outline(caster.outline)
			// Ancestor view alpha does not automatically attenuate RenderNode elevation shadows.
			caster.draw(canvas, width.toInt(), height.toInt(), elevation, alpha * fadedBy)
		}
		for (shadow in shadows) shadow.draw(canvas, alpha)
	}

	private fun outline(to: Outline) {
		when {
			hasOneRadius -> to.setRoundRect(0, 0, shapedWidth.toInt(), shapedHeight.toInt(), corners[0])
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> to.setPath(outline)
			// API 29 only casts shadows from convex paths; a rounded rect is always convex.
			else -> @Suppress("DEPRECATION") to.setConvexPath(outline)
		}
	}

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

		// Inner edge winds CCW so non-zero fill punches out the interior.
		val (top, right, bottom, left) = borderWidths
		border.rewind()
		border.addPath(outline)
		rect.set(left, top, width - right, height - bottom)
		if (!rect.isEmpty) {
			val inset = floatArrayOf(left, top, right, top, right, bottom, left, bottom)
			for (index in innerCorners.indices) innerCorners[index] = max(corners[index] - inset[index], 0f)
			border.addRoundRect(rect, innerCorners, Path.Direction.CCW)
		}

		// LinearGradient/RadialGradient throw on zero-area bounds.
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

// Draws an elevation shadow in-order immediately under the child via an empty RenderNode;
// disableZ() flushes the shadow right here instead of deferring it after siblings.
private class ShadowCaster {
	private val node = RenderNode("shadow")
	val outline = Outline()

	fun draw(canvas: Canvas, width: Int, height: Int, elevation: Float, alpha: Float) {
		node.setPosition(0, 0, width, height)
		node.elevation = elevation
		outline.alpha = alpha
		node.setOutline(outline)
		canvas.enableZ()
		canvas.drawRenderNode(node)
		canvas.disableZ()
		// Restore Z-enabled state expected by ViewGroup.dispatchDraw for subsequent children.
		canvas.enableZ()
	}
}

internal inline fun View.drawBox(canvas: Canvas, drawView: (Canvas) -> Unit) {
	val box = background as? Box
	if (box == null) {
		drawView(canvas)
		return
	}
	val saved = canvas.save()
	// Undo scroll offset so clip and border stay pinned to the view frame rather than scrolling content.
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

internal fun drawShadows(canvas: Canvas, child: View) {
	val box = child.background as? Box ?: return
	if (!box.castsShadows) return
	val saved = canvas.save()
	canvas.translate(child.left.toFloat(), child.top.toFloat())
	if (!child.matrix.isIdentity) canvas.concat(child.matrix)
	box.drawShadows(canvas, child.width.toFloat(), child.height.toFloat(), child.alpha, fadedBy(child))
	canvas.restoreToCount(saved)
}

private fun fadedBy(view: View): Float {
	var alpha = 1f
	var parent = view.parent
	while (parent is View && parent !is GpuiView) {
		if (parent is NodeView) alpha *= parent.alpha
		parent = parent.parent
	}
	return alpha
}

internal fun fadeShadows(view: View) {
	(view.parent as? View)?.invalidate()
	if (view is ViewGroup) drawCastShadowsAgain(view)
}

private fun drawCastShadowsAgain(group: ViewGroup) {
	for (index in 0 until group.childCount) {
		val child = group.getChildAt(index)
		if ((child.background as? Box)?.raised == true) group.invalidate()
		if (child is ViewGroup) drawCastShadowsAgain(child)
	}
}
