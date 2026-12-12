package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.util.LruCache
import android.view.View
import java.nio.ByteBuffer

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

	// Paint color tints an ALPHA_8 mask bitmap.
	override fun onDraw(canvas: Canvas) {
		val mask = mask ?: return
		drawCut(canvas, overflow) { cut ->
			drawMirrored(cut) { it.drawBitmap(mask, 0f, ((height - mask.height) / 2).toFloat(), paint) }
		}
	}

	private companion object {
		val masks = object : LruCache<Pair<String, Int>, Bitmap>(4 shl 20) {
			override fun sizeOf(key: Pair<String, Int>, value: Bitmap) = value.byteCount
		}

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
