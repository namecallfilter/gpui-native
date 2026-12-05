package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import kotlin.math.min

/** The view of a node that scrolls its children. Android scrolls it, and the app is told how far. */
internal interface ScrollNode : ParentView {
	override val content: ScrollContent

	/** Where a `ScrollTo` op asked for, in pixels, until the view has been laid out and taken there. */
	var target: PointF?

	/** Whether the host is laying the view out, so that a scroll the view makes now moves no movement value. */
	var placing: Boolean

	/** What `ScrollView` and `HorizontalScrollView` both have. */
	fun smoothScrollBy(dx: Int, dy: Int)

	/**
	 * Stops a fling that is under way. A smooth scroll of no distance takes its place, and a second one within a quarter
	 * of a second ends the first, which would have the view take the next touch as a drag. `fling(0)` stops a fling
	 * too, but a `HorizontalScrollView` then takes the focus.
	 */
	fun stopFling() {
		smoothScrollBy(0, 0)
		smoothScrollBy(0, 0)
	}
}

/** What a node that scrolls shows: the views of its children, in the size the layout gives them. */
internal class ScrollContent(context: Context) : ViewGroup(context) {
	var contentWidth = 0
	var contentHeight = 0

	init {
		clipChildren = false
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
		setMeasuredDimension(contentWidth, contentHeight)

	// `GpuiView.place` places every node's view, at any depth.
	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
		drawShadows(canvas, child)
		return super.drawChild(canvas, child, drawingTime)
	}
}

internal class ScrollYView(context: Context, override val node: Int, private val host: GpuiView) :
	ScrollView(context),
	ScrollNode {
	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override val content = ScrollContent(context).also { addView(it) }
	override var target: PointF? = null
	override var placing = false

	init {
		clipChildren = false
		// A drag around this view that lets its content scroll at a bound moves its value as the content scrolls.
		isNestedScrollingEnabled = true
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun dispatchDraw(canvas: Canvas) = dispatchDrawInBounds(canvas) { super.dispatchDraw(it) }

	override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
		super.onScrollChanged(left, top, oldLeft, oldTop)
		scrolled(this, host, left - oldLeft, top - oldTop)
	}
}

internal class ScrollXView(context: Context, override val node: Int, private val host: GpuiView) :
	HorizontalScrollView(context),
	ScrollNode {
	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override val content = ScrollContent(context).also { addView(it) }
	override var target: PointF? = null
	override var placing = false

	init {
		clipChildren = false
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun dispatchDraw(canvas: Canvas) = dispatchDrawInBounds(canvas) { super.dispatchDraw(it) }

	override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
		super.onScrollChanged(left, top, oldLeft, oldTop)
		scrolled(this, host, left - oldLeft, top - oldTop)
	}
}

/**
 * Gives [view] its frame, and takes it to where a `ScrollTo` op asked for.
 *
 * A scroll view measures and places its content itself, and holds its offset within the content's
 * new size, only when it is measured and laid out as Android does it.
 */
internal fun <V> layoutScroll(view: V, left: Int, top: Int, width: Int, height: Int) where V : View, V : ScrollNode {
	view.placing = true
	placeScroll(view, left, top, width, height)
	view.placing = false
}

private fun <V> placeScroll(view: V, left: Int, top: Int, width: Int, height: Int) where V : View, V : ScrollNode {
	view.forceLayout()
	view.content.forceLayout()
	view.measure(
		MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
		MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY),
	)
	view.layout(left, top, left + width, top + height)

	val target = view.target ?: return
	view.target = null
	val x = view.scrollX
	val y = view.scrollY
	// A scroll view holds an offset within its content with a sum that overflows for one that is
	// as far as an `Int` goes.
	view.scrollTo(
		min(Math.round(target.x), view.content.contentWidth),
		min(Math.round(target.y), view.content.contentHeight),
	)
	// A fling that is under way would scroll on from where it was.
	view.stopFling()
	// The app is told where the op left the view, and a view tells of itself only when it moves.
	if (view.scrollX == x && view.scrollY == y) reportScroll(view)
}

/**
 * Tells the app where [view] is scrolled to, and moves the values that its scrolls move, by [dx] and [dy] pixels unless
 * the host is laying it out: a movement value follows no jump to where a `ScrollTo` op asks, nor a scroll that a change
 * in the content's size makes.
 */
private fun <V> scrolled(view: V, host: GpuiView, dx: Int, dy: Int) where V : View, V : ScrollNode {
	reportScroll(view)
	if (view.placing) host.scrolled(view.node, 0, 0) else host.scrolled(view.node, dx, dy)
}

private fun <V> reportScroll(view: V) where V : View, V : ScrollNode {
	val density = view.resources.displayMetrics.density
	Bridge.nativeScroll(view.node, view.scrollX / density, view.scrollY / density)
	// A fling scrolls the view as it is drawn, after the frame's other work: an overlay anchored in it is placed again
	// before it is drawn.
	Bridge.host?.scrolled()
}
