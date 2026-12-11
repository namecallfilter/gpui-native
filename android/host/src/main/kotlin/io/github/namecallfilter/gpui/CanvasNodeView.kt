package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.View
import coil3.size.Size
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The view of a canvas node. It draws its display list scaled from the size the list was drawn for to its own, and
 * tells the app its size once it is laid out a pixel or more off that one.
 */
internal class CanvasNodeView(context: Context, override val node: Int, private val animatedImages: AnimatedImages) :
	View(context), DrawingView {
	class InspectionCompanion : NodeInspection<CanvasNodeView>()

	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false
	override var mirrored = false
		set(value) {
			field = value
			invalidate()
		}

	/** What the view draws, which a transition moves to a list that matches it. */
	var drawing = Drawing(Wire.DisplayList.NONE)
		private set

	/** The size in pixels last reported for [drawing], which is not reported again. */
	private var reportedWidth = Float.NaN
	private var reportedHeight = Float.NaN

	/** The images that the view draws or can come to draw, which load while it is in a window. */
	private val images = HashMap<CanvasImage, LoadedImage>()

	/**
	 * Loads [value], the images of each drawing that the view draws or can come to draw, and lets go of the others. An
	 * image that it had is kept, as an animated one would be loaded and played from its start again.
	 */
	fun images(value: Set<CanvasImage>) {
		val gone = images.keys - value
		for (image in gone) images.remove(image)?.detach()
		for (image in value) {
			if (image in images || image.source.isEmpty()) continue
			val loaded = LoadedImage(this, animatedImages, image.source, Size.ORIGINAL) { _, drawable ->
				drawable.callback = this
				// The drawables of one resource share their color filter until they are told not to.
				if (image.grayscale) drawable.mutate().colorFilter = GRAY
				invalidate()
			}
			images[image] = loaded
			if (isAttachedToWindow) loaded.attach()
		}
	}

	override fun onAttachedToWindow() {
		super.onAttachedToWindow()
		for (image in images.values) image.attach()
	}

	override fun onDetachedFromWindow() {
		for (image in images.values) image.detach()
		super.onDetachedFromWindow()
	}

	override fun verifyDrawable(who: Drawable): Boolean = super.verifyDrawable(who) || images.values.any { it.drawable === who }

	/** Draws [value] from now on. */
	fun draw(value: Drawing) {
		drawing = value
		reportedWidth = Float.NaN
		reportedHeight = Float.NaN
		// The size is reported as the view is placed, which this makes happen after the batch.
		requestLayout()
		invalidate()
	}

	/**
	 * Draws what it draws with the numbers and colors whose channels [value] has, as [Drawing.channels] reads them, and
	 * draws nothing again if those are the ones it draws.
	 */
	fun show(value: FloatArray) {
		if (drawing.show(value)) invalidate()
	}

	/**
	 * Draws [value], with the numbers and colors whose channels [channels] has if it is given, as a driven value moves the
	 * drawing between lists. Lists of one size are laid out and reported alike, so moving between them does neither again.
	 */
	fun follow(value: Drawing, channels: FloatArray?) {
		if (value !== drawing) {
			if (value.list.width == drawing.list.width && value.list.height == drawing.list.height) {
				drawing = value
				invalidate()
			} else {
				draw(value)
			}
		}
		if (channels != null) show(channels)
	}

	/** Lays the view out at [x], [y], [width] by [height] pixels, and tells the app that size if it is to know it. */
	fun place(x: Int, y: Int, width: Int, height: Int) {
		layout(x, y, x + width, y + height)
		val list = drawing.list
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

	override fun onDraw(canvas: Canvas) = drawMirrored(canvas) {
		drawing.draw(it, width.toFloat(), height.toFloat(), resources.displayMetrics, mirrored) { image -> images[image]?.drawable }
	}
}

/** An image of a canvas: where it is loaded from, and whether it is drawn in grayscale. */
internal data class CanvasImage(val source: String, val grayscale: Boolean)

/**
 * A display list as a canvas draws it, which takes [list]. A transition moves it as channels: each number of its
 * commands is one, and each color four, as [channels] reads one.
 */
internal class Drawing(val list: Wire.DisplayList) {
	private val places = Places()

	private var steps = steps(list, places)

	/** The list's commands with each number and color zeroed. */
	private val structure = places.structure(list.commands)

	/** The images that the list draws. */
	val images: Set<CanvasImage> = steps.mapNotNullTo(HashSet()) { (it as? Step.Image)?.image }

	/** The channels that [show] last wrote into the list's commands, or null before it writes any. */
	private var shown: FloatArray? = null

	/**
	 * Whether a transition can move this to [other]: the two lists were recorded for the same size, and their commands
	 * differ in nothing but their numbers and colors.
	 */
	fun matches(other: Drawing): Boolean =
		list.width == other.list.width && list.height == other.list.height && structure.contentEquals(other.structure)

	/** The channels of the numbers and colors drawn. */
	fun channels(): FloatArray = FloatArray(places.channelCount).also(::channels)

	/** Reads into [into] the channels of the numbers and colors drawn. */
	fun channels(into: FloatArray) = places.read(list.commands, into)

	/**
	 * Draws the numbers and colors whose channels [value] has, in place of those of [list]. Returns false, and leaves
	 * what it draws as it is, if they are the ones it last wrote.
	 */
	fun show(value: FloatArray): Boolean {
		if (shown?.contentEquals(value) == true) return false
		shown = value.copyOf()
		places.write(value, list.commands)
		steps = steps(list, null)
		return true
	}

	/**
	 * Draws on [canvas], scaled from the size the list was recorded for to [width] by [height] pixels on a display that
	 * [display] describes, with each image that [image] has loaded. Where the canvas is [mirrored], its text is drawn
	 * where it is mirrored to, and not mirrored.
	 */
	fun draw(
		canvas: Canvas,
		width: Float,
		height: Float,
		display: DisplayMetrics,
		mirrored: Boolean,
		image: (CanvasImage) -> Drawable?,
	) {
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
				is Step.Text -> step.draw(canvas, display, mirrored)
				is Step.Image -> image(step.image)?.let { step.draw(canvas, display.density, it) }
			}
		}
		canvas.restoreToCount(saved)
	}
}

/** A command of a display list, as it is drawn on a [Canvas] in the list's dp. */
private sealed interface Step {
	class Draw(val path: Path, val paint: Paint) : Step

	class Clip(val rect: RectF) : Step

	class Transform(val transform: Wire.Transform) : Step

	data object End : Step

	/** A quad, drawn as a node's box is by [box]. */
	class Quad(val quad: Wire.Quad, val box: Box) : Step

	/** A line of text, which is laid out as it is drawn, in the fonts and at the font scale there are then. */
	class Text(private val line: Wire.TextLine, private val family: String, private val text: String) : Step {
		// A canvas is scaled to its size, so the text is drawn unhinted, at the places of its letters at any scale.
		private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
			color = argb(line.color)
			letterSpacing = line.letterSpacing
			isUnderlineText = line.underline
			isStrikeThruText = line.strikethrough
		}
		private val metrics = Paint.FontMetrics()

		/** Draws the line, turned back about its middle if what it is drawn in is [mirrored]. */
		fun draw(canvas: Canvas, display: DisplayMetrics, mirrored: Boolean) {
			paint.typeface = typeface(family, line.weight, line.italic)
			paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, line.size, display) / display.density
			paint.getFontMetrics(metrics)
			val width = paint.measureText(text)
			val left = line.x - width * line.anchor
			val saved = canvas.save()
			if (mirrored) canvas.scale(-1f, 1f, left + width / 2, 0f)
			canvas.drawText(text, left, line.y - (metrics.ascent + metrics.descent) / 2, paint)
			canvas.restoreToCount(saved)
		}
	}

	/** An image, fitted to [rect] and cut to it and its corners. */
	class Image(private val rect: Wire.ImageRect, val image: CanvasImage) : Step {
		private val cut = Path().apply {
			val half = min(rect.width, rect.height) / 2
			val radii = floatArrayOf(rect.topLeftRadius, rect.topRightRadius, rect.bottomRightRadius, rect.bottomLeftRadius)
			addRoundRect(RectF(0f, 0f, rect.width, rect.height), FloatArray(8) { min(radii[it / 2], half) }, Path.Direction.CW)
		}
		private val placement = Matrix()

		/** Draws [drawable], the image loaded, on a display with [density] pixels to the dp. */
		fun draw(canvas: Canvas, density: Float, drawable: Drawable) {
			val saved = canvas.save()
			canvas.translate(rect.x, rect.y)
			canvas.clipPath(cut)
			// The image is placed in pixels, as an image node places it, where one with no size of its own is given bounds.
			canvas.scale(1 / density, 1 / density)
			val width = (rect.width * density).roundToInt()
			val height = (rect.height * density).roundToInt()
			place(drawable, rect.fit, width, height, density, fromRight = false, placement)
			canvas.concat(placement)
			drawable.draw(canvas)
			canvas.restoreToCount(saved)
		}
	}
}

/** The steps that the commands of [list] draw, with where their numbers and colors are added to [places] if it is given. */
private fun steps(list: Wire.DisplayList, places: Places?): List<Step> {
	val reader = StepReader(list.commands, places)
	return List(list.count) { reader.step() }
}

/** Reads [commands] a step at a time, and adds where their numbers and colors are to [places] if it is given. */
private class StepReader(commands: ByteArray, private val places: Places?) {
	private val buffer = ByteBuffer.wrap(commands).order(ByteOrder.LITTLE_ENDIAN)

	fun step(): Step = when (val command = buffer.get().toInt()) {
		Wire.DrawCommand.FILL -> {
			val rule = buffer.get().toInt()
			val paint = paint()
			val path = readPath(buffer, places)
			path.fillType = fillType(rule)
			Step.Draw(path, paint)
		}
		Wire.DrawCommand.STROKE -> {
			val stroke = struct(Wire.Fields.STROKE) { Wire.readStroke(it) }
			val dashes = FloatArray(buffer.getInt()) { dash() }
			val paint = paint()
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
			val path = readPath(buffer, places)
			// Android draws a stroke of no width a pixel wide, where GPUI draws none.
			Step.Draw(if (stroke.width > 0f) trimmed(path, stroke.trimStart, stroke.trimEnd) else Path(), paint)
		}
		Wire.DrawCommand.CLIP -> {
			val rect = struct(Wire.Fields.CLIP_RECT) { Wire.readClipRect(it) }
			Step.Clip(RectF(rect.x, rect.y, rect.x + rect.width, rect.y + rect.height))
		}
		Wire.DrawCommand.TRANSFORM -> Step.Transform(struct(Wire.Fields.TRANSFORM) { Wire.readTransform(it) })
		Wire.DrawCommand.END -> Step.End
		Wire.DrawCommand.QUAD -> {
			val quad = struct(Wire.Fields.QUAD) { Wire.readQuad(it) }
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
		Wire.DrawCommand.TEXT -> {
			val line = struct(Wire.Fields.TEXT_LINE) { Wire.readTextLine(it) }
			Step.Text(line, Wire.readString(buffer), Wire.readString(buffer))
		}
		Wire.DrawCommand.IMAGE -> {
			val rect = struct(Wire.Fields.IMAGE_RECT) { Wire.readImageRect(it) }
			Step.Image(rect, CanvasImage(Wire.readString(buffer), rect.grayscale))
		}
		else -> throw IllegalArgumentException("unknown draw command $command")
	}

	/** Reads the length of a dash, which [places] has held at 0 or more. */
	private fun dash(): Float {
		places?.atLeastZero(buffer.position())
		return buffer.getFloat()
	}

	/** Reads a struct with [read], whose fields [fields] gives, as [Wire.Fields] does. */
	private inline fun <T> struct(fields: String, read: (ByteBuffer) -> T): T {
		places?.struct(buffer.position(), fields)
		return read(buffer)
	}

	private fun paint(): Paint {
		val paint = Paint(Paint.ANTI_ALIAS_FLAG)
		when (val kind = buffer.get().toInt()) {
			Wire.Paint.SOLID -> {
				places?.color(buffer.position())
				paint.color = argb(buffer.getInt())
			}
			Wire.Paint.LINEAR_GRADIENT -> {
				val gradient = struct(Wire.Fields.LINEAR_GRADIENT) { Wire.readLinearGradient(it) }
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
			Wire.Paint.RADIAL_GRADIENT -> {
				val gradient = struct(Wire.Fields.RADIAL_GRADIENT) { Wire.readRadialGradient(it) }
				paint.shader = radialGradient(
					gradient.centerX,
					gradient.centerY,
					gradient.radius,
					argb(gradient.startColor),
					argb(gradient.endColor),
					gradient.start,
					gradient.end,
				)
			}
			else -> throw IllegalArgumentException("unknown paint $kind")
		}
		return paint
	}
}

/** Reads the segments of an outline from [buffer]. */
internal fun readPath(buffer: ByteBuffer): Path = readPath(buffer, null)

/** Reads the segments of an outline from [buffer], and adds where their numbers are to [places] if it is given. */
private fun readPath(buffer: ByteBuffer, places: Places?): Path {
	fun number(): Float {
		places?.number(buffer.position())
		return buffer.getFloat()
	}
	val path = Path()
	repeat(buffer.getInt()) {
		when (val segment = buffer.get().toInt()) {
			Wire.PathSegment.MOVE_TO -> path.moveTo(number(), number())
			Wire.PathSegment.LINE_TO -> path.lineTo(number(), number())
			Wire.PathSegment.QUAD_TO -> path.quadTo(number(), number(), number(), number())
			Wire.PathSegment.CUBIC_TO -> path.cubicTo(number(), number(), number(), number(), number(), number())
			Wire.PathSegment.CLOSE -> path.close()
			else -> throw IllegalArgumentException("unknown path segment $segment")
		}
	}
	return path
}

internal fun fillType(rule: Int): Path.FillType =
	if (rule == Wire.FillRule.EVEN_ODD) Path.FillType.EVEN_ODD else Path.FillType.WINDING

/** The part of [path] from [start] to [end], as fractions of its length over all of its contours in turn. */
private fun trimmed(path: Path, start: Float, end: Float): Path {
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

/**
 * Where the numbers and colors of a display list's commands are. Each number is one channel of the list, and each
 * color four: its alpha, and its red, green and blue each times its alpha.
 */
private class Places {
	/** The offset of each number and color in the commands, times four, plus [NUMBER], [AT_LEAST_ZERO] or [COLOR]. */
	private var places = IntArray(16)
	private var size = 0

	var channelCount = 0
		private set

	/** The channels of a color, as it is read or written. */
	private val colorChannels = FloatArray(4)

	fun number(offset: Int) = add(offset shl 2 or NUMBER, 1)

	/** Adds a number that [write] holds at 0 or more. */
	fun atLeastZero(offset: Int) = add(offset shl 2 or AT_LEAST_ZERO, 1)

	fun color(offset: Int) = add(offset shl 2 or COLOR, 4)

	/** Adds the numbers and colors of a struct at [offset] whose fields [fields] gives, as [Wire.Fields] does. */
	fun struct(offset: Int, fields: String) {
		var at = offset
		for (field in fields) {
			when (field) {
				'n' -> number(at)
				'z' -> atLeastZero(at)
				'c' -> color(at)
			}
			at += if (field == 'b') 1 else 4
		}
	}

	private fun add(place: Int, channels: Int) {
		if (size == places.size) places = places.copyOf(size * 2)
		places[size++] = place
		channelCount += channels
	}

	/** [commands] with each number and color zeroed. */
	fun structure(commands: ByteArray): ByteArray {
		val structure = commands.copyOf()
		for (index in 0 until size) {
			val offset = places[index] shr 2
			structure.fill(0, offset, offset + 4)
		}
		return structure
	}

	/** Reads into [into] the channels of the numbers and colors in [commands]. */
	fun read(commands: ByteArray, into: FloatArray) {
		val buffer = ByteBuffer.wrap(commands).order(ByteOrder.LITTLE_ENDIAN)
		var channel = 0
		for (index in 0 until size) {
			val offset = places[index] shr 2
			if (places[index] and KIND != COLOR) {
				into[channel++] = buffer.getFloat(offset)
			} else {
				channels(argb(buffer.getInt(offset)), colorChannels)
				colorChannels.copyInto(into, channel)
				channel += 4
			}
		}
	}

	/** Writes into [commands] the numbers and colors whose channels [value] has, with each number that has a limit held at it. */
	fun write(value: FloatArray, commands: ByteArray) {
		val buffer = ByteBuffer.wrap(commands).order(ByteOrder.LITTLE_ENDIAN)
		var channel = 0
		for (index in 0 until size) {
			val offset = places[index] shr 2
			when (places[index] and KIND) {
				NUMBER -> buffer.putFloat(offset, value[channel++])
				AT_LEAST_ZERO -> buffer.putFloat(offset, max(value[channel++], 0f))
				else -> {
					value.copyInto(colorChannels, 0, channel, channel + 4)
					buffer.putInt(offset, rgba(color(colorChannels)))
					channel += 4
				}
			}
		}
	}

	private companion object {
		const val NUMBER = 0
		const val AT_LEAST_ZERO = 1
		const val COLOR = 2

		/** The bits of a place that say what is there. */
		const val KIND = 3
	}
}
