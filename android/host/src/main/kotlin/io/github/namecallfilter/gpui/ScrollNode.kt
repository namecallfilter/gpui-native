package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.animation.AnimationUtils
import android.widget.HorizontalScrollView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.widget.NestedScrollView
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The view of a node that scrolls its children. Android scrolls it, and the app is told how far. */
internal interface ScrollNode : ParentView {
	override val content: ScrollContent

	/** Where a `ScrollTo` or `AnimateScrollTo` op asked for, until the view has been laid out and taken or sent there. */
	var target: ScrollTarget?

	/** What takes the view to where an `AnimateScrollTo` op asked, a frame at a time. */
	val glide: Glide<*>

	/**
	 * Whether the host scrolls the view, as it lays the view out or glides it where an op asked, so that a scroll the
	 * view makes now moves no movement value.
	 */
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
	override var target: ScrollTarget? = null
	override val glide = Glide(this)
	override var placing = false

	/** Whether `NestedScrollView` is being given a down while its content has nothing to scroll. */
	private var fitsOnDown = false

	/** What `NestedScrollView` tells accessibility services of itself, its scroll actions among them. */
	val scrollAccessibility: AccessibilityDelegateCompat = checkNotNull(ViewCompat.getAccessibilityDelegate(this))

	init {
		clipChildren = false
		// `NestedScrollView` reads this only as it brings its focused view into sight on a size change, which it does only
		// if the view was in sight at the old height. Keyboard avoidance shrinks this view on frame after frame, faster
		// than a smooth scroll, so it scrolls at once.
		isSmoothScrollingEnabled = false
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

	override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
		if (ev.actionMasked == MotionEvent.ACTION_DOWN) glide.stop()
		return super.dispatchTouchEvent(ev)
	}

	// Android's arrow keys look for the next view to focus in the scroll view itself first.
	override fun addFocusables(views: ArrayList<View>, direction: Int, focusableMode: Int) {
		val from = views.size
		super.addFocusables(views, direction, focusableMode)
		host.tabOrder.arrange(views, from, direction)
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
	override var target: ScrollTarget? = null
	override val glide = Glide(this)
	override var placing = false

	init {
		clipChildren = false
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
		if (ev.actionMasked == MotionEvent.ACTION_DOWN) glide.stop()
		return super.dispatchTouchEvent(ev)
	}

	// Android's arrow keys look for the next view to focus in the scroll view itself first.
	override fun addFocusables(views: ArrayList<View>, direction: Int, focusableMode: Int) {
		val from = views.size
		super.addFocusables(views, direction, focusableMode)
		host.tabOrder.arrange(views, from, direction)
	}

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun dispatchDraw(canvas: Canvas) = dispatchDrawInBounds(canvas) { super.dispatchDraw(it) }

	override fun onScrollChanged(left: Int, top: Int, oldLeft: Int, oldTop: Int) {
		super.onScrollChanged(left, top, oldLeft, oldTop)
		scrolled(this, host, left - oldLeft, top - oldTop)
	}
}

/** Where a `ScrollTo` or `AnimateScrollTo` op asked a scroll view to go, in pixels, and the timing to glide there with. */
internal class ScrollTarget(val x: Float, val y: Float, val timing: Wire.Timing?)

/**
 * Takes [view] to where an `AnimateScrollTo` op asked, from where it is, a frame at a time, on the host's own frames. A
 * touch that goes down on the view stops it where it is, as it stops a fling, and so do a scroll that the host does not
 * make and an op that takes the view somewhere at once. Another glide takes over from where the view is, and a spring
 * at the speed this one has. A view that is out of its window on a frame stops, and one moved among its siblings, which
 * is out of its window only within a turn, glides on.
 */
internal class Glide<V>(private val view: V) : Choreographer.FrameCallback where V : View, V : ScrollNode {
	private val motion = Motion(2, PRECISION)
	private var running = false

	/** Glides to [x] and [y], in pixels, with [timing]. */
	fun start(x: Float, y: Float, timing: Wire.Timing) {
		val now = AnimationUtils.currentAnimationTimeMillis()
		if (running) {
			motion.advance(now)
		} else {
			motion.velocity.fill(0f)
			running = true
			Choreographer.getInstance().postFrameCallback(this)
		}
		// The view holds a scroll within its content, which can have shrunk under the glide.
		motion.value[0] = view.scrollX.toFloat()
		motion.value[1] = view.scrollY.toFloat()
		motion.start(timing, floatArrayOf(x, y), now)
	}

	fun stop() {
		if (!running) return
		running = false
		Choreographer.getInstance().removeFrameCallback(this)
	}

	override fun doFrame(frameTimeNanos: Long) {
		if (!view.isAttachedToWindow) {
			running = false
			return
		}
		motion.advance(AnimationUtils.currentAnimationTimeMillis())
		view.placing = true
		view.scrollTo(motion.value[0].roundToInt(), motion.value[1].roundToInt())
		view.placing = false
		if (motion.done) running = false else Choreographer.getInstance().postFrameCallback(this)
	}

	private companion object {
		/** How near its target, in pixels, a glide comes to rest. */
		const val PRECISION = 0.5f
	}
}

/**
 * Gives [view] its frame, and takes it to where a `ScrollTo` op asked for, or starts it gliding to where an
 * `AnimateScrollTo` op asked for.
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
	val timing = target.timing
	if (timing != null && Motion.moves(timing)) {
		// A fling that is under way would scroll on from where it was.
		view.stopFling()
		val endX = max(0, view.content.contentWidth - view.width + view.paddingLeft + view.paddingRight)
		val endY = max(0, view.content.contentHeight - view.height + view.paddingTop + view.paddingBottom)
		view.glide.start(target.x.coerceIn(0f, endX.toFloat()), target.y.coerceIn(0f, endY.toFloat()), timing)
		return
	}
	view.glide.stop()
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
 * the host scrolls it: a movement value follows no jump or glide to where an op asks, nor a scroll that a change in the
 * view's size or its content's makes. Any other scroll, such as a drag, a fling or what an accessibility service or a
 * keyboard scrolls, stops a glide.
 */
private fun <V> scrolled(view: V, host: GpuiView, dx: Int, dy: Int) where V : View, V : ScrollNode {
	reportScroll(view)
	if (view.placing) {
		host.scrolled(view.node, 0, 0)
	} else {
		view.glide.stop()
		host.scrolled(view.node, dx, dy)
	}
}

private fun <V> reportScroll(view: V) where V : View, V : ScrollNode {
	val density = view.resources.displayMetrics.density
	Bridge.nativeScroll(view.node, view.scrollX / density, view.scrollY / density)
	// A fling scrolls the view as it is drawn, after the frame's other work: an overlay anchored in it is placed again
	// before it is drawn.
	Bridge.host?.scrolled()
}
