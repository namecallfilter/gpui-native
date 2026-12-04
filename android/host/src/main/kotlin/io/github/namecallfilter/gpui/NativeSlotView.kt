package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.view.ViewGroup

/**
 * The view of a native view node. It holds the view that the factory registered under the node's
 * name made, which it measures for the layout and gives all of its own frame.
 */
internal class NativeSlotView(context: Context, override val node: Int, private val host: GpuiView) :
	ViewGroup(context),
	InteractiveView {
	override var pointerEvents = Wire.PointerEvents.NONE

	/** Holds a view that the factory registered as [value] makes, in place of the one it holds. An empty [value] is no view. */
	fun name(value: String) {
		removeAllViews()
		if (value.isNotEmpty()) addView(GpuiView.nativeView(value, context))
	}

	/**
	 * Measures the view it holds in a `View.MeasureSpec` mode and a length in pixels for each axis, and returns the
	 * width and the height it measures as two floats in a long.
	 */
	fun measure(widthMode: Int, width: Float, heightMode: Int, height: Float): Long {
		measure(MeasureSpec.makeMeasureSpec(width.toInt(), widthMode), MeasureSpec.makeMeasureSpec(height.toInt(), heightMode))
		return (measuredWidth.toFloat().toRawBits().toLong() shl 32) or (measuredHeight.toFloat().toRawBits().toLong() and 0xFFFF_FFFF)
	}

	/** Gives this view, and the view it holds, the frame [width] by [height] pixels at ([x], [y]) in its parent. */
	fun place(x: Int, y: Int, width: Int, height: Int) {
		measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
		layout(x, y, x + width, y + height)
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val view = getChildAt(0)
		view?.measure(widthMeasureSpec, heightMeasureSpec)
		setMeasuredDimension(
			resolveSize(view?.measuredWidth ?: 0, widthMeasureSpec),
			resolveSize(view?.measuredHeight ?: 0, heightMeasureSpec),
		)
	}

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		getChildAt(0)?.layout(0, 0, right - left, bottom - top)
	}

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	// The view it holds asks for a layout when what it shows changes, which can change the size it
	// measures. ViewGroup's constructor asks for one before `host` is set.
	@Suppress("SENSELESS_COMPARISON")
	override fun requestLayout() {
		super.requestLayout()
		if (host != null) host.measureAgain(node)
	}
}
