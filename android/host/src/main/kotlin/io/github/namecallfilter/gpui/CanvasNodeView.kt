package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * The view of a canvas node. It draws its display list scaled from the size the list was drawn for to its own, and
 * tells the app its size once it is laid out a pixel or more off that one.
 */
internal class CanvasNodeView(context: Context, override val node: Int) : View(context), InteractiveView {
	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null

	private var list = Wire.DisplayList.NONE

	private var steps: List<Step> = emptyList()

	/** The size in pixels last reported for [list], which is not reported again. */
	private var reportedWidth = Float.NaN
	private var reportedHeight = Float.NaN

	/** Draws [value] from now on. */
	fun list(value: Wire.DisplayList) {
		list = value
		steps = decode(value)
		reportedWidth = Float.NaN
		reportedHeight = Float.NaN
		// The size is reported as the view is placed, which this makes happen after the batch.
		requestLayout()
		invalidate()
	}

	/** Lays the view out at [x], [y], [width] by [height] pixels, and tells the app that size if it is to know it. */
	fun place(x: Int, y: Int, width: Int, height: Int) {
		layout(x, y, x + width, y + height)
		val density = resources.displayMetrics.density
		val w = width.toFloat()
		val h = height.toFloat()
		val drawnAt = abs(w - list.width * density) < 1f && abs(h - list.height * density) < 1f
		val reported = abs(w - reportedWidth) < 1f && abs(h - reportedHeight) < 1f
		if (drawnAt || reported) return
		reportedWidth = w
		reportedHeight = h
		Bridge.nativeCanvasSize(node, w / density, h / density)
	}

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun onDraw(canvas: Canvas) {
		if (steps.isEmpty() || list.width <= 0f || list.height <= 0f) return
		val saved = canvas.save()
		canvas.scale(width / list.width, height / list.height)
		for (step in steps) {
			when (step) {
				is Step.Draw -> canvas.drawPath(step.path, step.paint)
				is Step.Clip -> {
					canvas.save()
					canvas.clipRect(step.rect)
				}
				is Step.Transform -> {
					canvas.save()
					val transform = step.transform
					canvas.translate(transform.translateX, transform.translateY)
					canvas.rotate(transform.rotation)
					canvas.scale(transform.scaleX, transform.scaleY)
				}
				Step.End -> canvas.restore()
				is Step.Quad -> {
					val quad = step.quad
					canvas.save()
					canvas.translate(quad.x, quad.y)
					step.box.drawFill(canvas, quad.width, quad.height)
					step.box.drawBorder(canvas, quad.width, quad.height)
					canvas.restore()
				}
			}
		}
		canvas.restoreToCount(saved)
	}

	/** A command of a display list, as it is drawn on a [Canvas] in the list's dp. */
	private sealed interface Step {
		class Draw(val path: Path, val paint: Paint) : Step

		class Clip(val rect: RectF) : Step

		class Transform(val transform: Wire.Transform) : Step

		data object End : Step

		/** A quad, drawn as a node's box is by [box]. */
		class Quad(val quad: Wire.Quad, val box: Box) : Step
	}

	private companion object {
		fun decode(list: Wire.DisplayList): List<Step> {
			val buffer = ByteBuffer.wrap(list.commands).order(ByteOrder.LITTLE_ENDIAN)
			return List(list.count) {
				when (val command = buffer.get().toInt()) {
					Wire.DrawCommand.FILL -> {
						val rule = buffer.get().toInt()
						val paint = readPaint(buffer)
						val path = readPath(buffer)
						path.fillType = if (rule == Wire.FillRule.EVEN_ODD) Path.FillType.EVEN_ODD else Path.FillType.WINDING
						Step.Draw(path, paint)
					}
					Wire.DrawCommand.STROKE -> {
						val stroke = Wire.readStroke(buffer)
						val dashes = FloatArray(buffer.getInt()) { buffer.getFloat() }
						val paint = readPaint(buffer)
						paint.style = Paint.Style.STROKE
						paint.strokeWidth = stroke.width
						paint.strokeCap = when (stroke.cap) {
							Wire.LineCap.SQUARE -> Paint.Cap.SQUARE
							Wire.LineCap.ROUND -> Paint.Cap.ROUND
							else -> Paint.Cap.BUTT
						}
						paint.strokeJoin = when (stroke.join) {
							Wire.LineJoin.ROUND -> Paint.Join.ROUND
							Wire.LineJoin.BEVEL -> Paint.Join.BEVEL
							else -> Paint.Join.MITER
						}
						paint.strokeMiter = stroke.miterLimit
						if (dashes.isNotEmpty()) paint.pathEffect = DashPathEffect(dashes, 0f)
						Step.Draw(trimmed(readPath(buffer), stroke.trimStart, stroke.trimEnd), paint)
					}
					Wire.DrawCommand.CLIP -> {
						val rect = Wire.readClipRect(buffer)
						Step.Clip(RectF(rect.x, rect.y, rect.x + rect.width, rect.y + rect.height))
					}
					Wire.DrawCommand.TRANSFORM -> Step.Transform(Wire.readTransform(buffer))
					Wire.DrawCommand.END -> Step.End
					Wire.DrawCommand.QUAD -> {
						val quad = Wire.readQuad(buffer)
						val box = Box()
						box.color = argb(quad.background)
						box.borderColor = argb(quad.borderColor)
						box.setRadius(Box.TOP_LEFT, quad.topLeftRadius)
						box.setRadius(Box.TOP_RIGHT, quad.topRightRadius)
						box.setRadius(Box.BOTTOM_RIGHT, quad.bottomRightRadius)
						box.setRadius(Box.BOTTOM_LEFT, quad.bottomLeftRadius)
						box.setBorderWidth(Box.TOP, quad.borderTopWidth)
						box.setBorderWidth(Box.RIGHT, quad.borderRightWidth)
						box.setBorderWidth(Box.BOTTOM, quad.borderBottomWidth)
						box.setBorderWidth(Box.LEFT, quad.borderLeftWidth)
						Step.Quad(quad, box)
					}
					else -> throw IllegalArgumentException("unknown draw command $command")
				}
			}
		}

		fun readPaint(buffer: ByteBuffer): Paint {
			val paint = Paint(Paint.ANTI_ALIAS_FLAG)
			when (val kind = buffer.get().toInt()) {
				Wire.Paint.SOLID -> paint.color = argb(buffer.getInt())
				Wire.Paint.LINEAR_GRADIENT -> {
					val gradient = Wire.readLinearGradient(buffer)
					paint.shader = LinearGradient(
						gradient.startX,
						gradient.startY,
						gradient.endX,
						gradient.endY,
						argb(gradient.startColor),
						argb(gradient.endColor),
						Shader.TileMode.CLAMP,
					)
				}
				else -> throw IllegalArgumentException("unknown paint $kind")
			}
			return paint
		}

		fun readPath(buffer: ByteBuffer): Path {
			val path = Path()
			repeat(buffer.getInt()) {
				when (val segment = buffer.get().toInt()) {
					Wire.PathSegment.MOVE_TO -> path.moveTo(buffer.getFloat(), buffer.getFloat())
					Wire.PathSegment.LINE_TO -> path.lineTo(buffer.getFloat(), buffer.getFloat())
					Wire.PathSegment.QUAD_TO -> path.quadTo(buffer.getFloat(), buffer.getFloat(), buffer.getFloat(), buffer.getFloat())
					Wire.PathSegment.CUBIC_TO ->
						path.cubicTo(
							buffer.getFloat(),
							buffer.getFloat(),
							buffer.getFloat(),
							buffer.getFloat(),
							buffer.getFloat(),
							buffer.getFloat(),
						)
					Wire.PathSegment.CLOSE -> path.close()
					else -> throw IllegalArgumentException("unknown path segment $segment")
				}
			}
			return path
		}

		/** The part of [path] from [start] to [end], as fractions of its length over all of its contours in turn. */
		fun trimmed(path: Path, start: Float, end: Float): Path {
			if (start <= 0f && end >= 1f) return path
			val measure = PathMeasure(path, false)
			var length = 0f
			do length += measure.length while (measure.nextContour())
			val from = start * length
			val to = end * length
			val part = Path()
			measure.setPath(path, false)
			var contourStart = 0f
			do {
				val contourEnd = contourStart + measure.length
				if (from < contourEnd && to > contourStart) {
					measure.getSegment(from - contourStart, to - contourStart, part, true)
				}
				contourStart = contourEnd
			} while (measure.nextContour())
			return part
		}
	}
}
