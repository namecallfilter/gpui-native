package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.PointF
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.HorizontalScrollView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.NestedScrollView
import kotlin.math.min

/** The view of a node that scrolls its children. Android scrolls it, and the app is told how far. */
internal interface ScrollNode : ParentView {
	override val content: ScrollContent

	/** Where a `ScrollTo` op asked for, in pixels, until the view has been laid out and taken there. */
	var target: PointF?

	/** Whether the host is laying the view out, so that a scroll the view makes now moves no movement value. */
	var placing: Boolean

	/** What `NestedScrollView` and `HorizontalScrollView` both have. */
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
internal class ScrollContent(context: Context) : NodeContent(context) {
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

// Made with the style of Android's own `ScrollView`, which has its scrollbar: the framework's themes give
// `NestedScrollView` no style.
internal class ScrollYView(context: Context, override val node: Int, private val host: GpuiView) :
	NestedScrollView(context, null, android.R.attr.scrollViewStyle),
	ScrollNode {
	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false
	override val content = ScrollContent(context).also { addView(it) }
	override var target: PointF? = null
	override var placing = false

	/** Whether `NestedScrollView` is being given a down while its content has nothing to scroll. */
	private var fitsOnDown = false

	/** What `NestedScrollView` tells accessibility services of itself, its scroll actions among them. */
	val scrollAccessibility: AccessibilityDelegateCompat = checkNotNull(ViewCompat.getAccessibilityDelegate(this))

	init {
		clipChildren = false
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	// Android's `ScrollView` leaves a touch to the views in it while it has nothing to scroll, where `NestedScrollView`
	// takes any that moves past touch slop. `NestedScrollView` starts and ends following a touch, and moves from a finger
	// that lifts to another, on the down, up, cancel and pointer up it is given, so it is given each, or it would measure
	// a move from the down of a touch before or follow a finger that has lifted. While nothing scrolls, the down starts no
	// nested scroll: one would keep a scroll view around this one from taking a touch that this one leaves, and stopping
	// it after it started would stop the nested scroll of each scroll view around this one too.
	override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
		if (canScrollVertically(-1) || canScrollVertically(1)) return super.onInterceptTouchEvent(ev)
		when (ev.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				fitsOnDown = true
				super.onInterceptTouchEvent(ev)
				fitsOnDown = false
			}
			MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> super.onInterceptTouchEvent(ev)
		}
		return false
	}

	override fun startNestedScroll(axes: Int, type: Int) = !fitsOnDown && super.startNestedScroll(axes, type)

	// `NestedScrollView` brings its focused view into sight on a size change only if it was in sight at the old height, and
	// with a smooth scroll. Keyboard avoidance shrinks this view on frame after frame, faster than that scroll, so it
	// scrolls at once.
	override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
		isSmoothScrollingEnabled = false
		super.onSizeChanged(w, h, oldw, oldh)
		isSmoothScrollingEnabled = true
	}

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
	override var occludes = false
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
 * in the view's size or its content's makes.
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
