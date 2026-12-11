package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import android.view.View
import java.nio.ByteBuffer

/**
 * The view of an SVG node. It draws its document scaled until it is as wide as the view, in the
 * middle of the view, in one color. Its parent cuts it to the view.
 */
internal class SvgNodeView(context: Context, override val node: Int) : View(context), DrawingView, OverflowView {
	class InspectionCompanion : NodeInspection<SvgNodeView>()

	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false
	override val overflow = Overflow(this)
	override var mirrored = false
		set(value) {
			field = value
			invalidate()
		}

	private var document = ""

	private var mask: Bitmap? = null

	private val paint = Paint()

	/** Shows the SVG document [value]. An empty one is no SVG. */
	fun document(value: String) {
		document = value
		render()
	}

	val color: Int get() = paint.color

	fun color(argb: Int) {
		paint.color = argb
		invalidate()
	}

	override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
		super.onSizeChanged(width, height, oldWidth, oldHeight)
		render()
	}

	private fun render() {
		mask = if (document.isEmpty() || width == 0) null else maskOf(document, width)
		invalidate()
	}

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	// The paint's color is drawn where an alpha-only bitmap covers.
	override fun onDraw(canvas: Canvas) {
		val mask = mask ?: return
		drawCut(canvas, overflow) { cut ->
			drawMirrored(cut) { it.drawBitmap(mask, 0f, ((height - mask.height) / 2).toFloat(), paint) }
		}
	}

	private companion object {
		/** The masks last drawn, by document and width, up to 4 MiB of them. */
		val masks = object : LruCache<Pair<String, Int>, Bitmap>(4 shl 20) {
			override fun sizeOf(key: Pair<String, Int>, value: Bitmap) = value.byteCount
		}

		/** The mask of [document] at [width] pixels wide, or null if the app's library cannot render it. */
		fun maskOf(document: String, width: Int): Bitmap? {
			val key = Pair(document, width)
			masks.get(key)?.let { return it }
			val alpha = Bridge.nativeSvgMask(document, width) ?: return null
			val mask = Bitmap.createBitmap(width, alpha.size / width, Bitmap.Config.ALPHA_8)
			mask.copyPixelsFromBuffer(ByteBuffer.wrap(alpha))
			masks.put(key, mask)
			return mask
		}
	}
}
