package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.ViewCompat

/** The view of a node. */
internal interface NodeView {
	val node: Int
}

/** The view of a node that is not a text, whose element can have listeners. */
internal interface InteractiveView : NodeView {
	/** The [Wire.PointerEvents] of the pointer over this view that the app is told of as on [node]. */
	var pointerEvents: Int

	/** What this view tells accessibility services of itself, while it tells them anything or is clickable. */
	var accessibility: NodeAccessibility?

	/**
	 * The least width and height, in pixels, of the box centered on this view that it takes touches in, which
	 * [TouchTargets] passes it the touches of where it is larger than the view.
	 */
	var touchTarget: Float
}

/** The view of a node that can have children. */
internal interface ParentView : InteractiveView {
	/** The view that holds the views of the node's children. */
	val content: ViewGroup
}

internal class ContainerView(context: Context, override val node: Int, private val drags: Drags) :
	ViewGroup(context),
	ParentView,
	OverflowView,
	NestedScrollingParent3 {
	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override val content: ViewGroup get() = this
	override val overflow = Overflow(this)

	init {
		clipChildren = false
	}

	// `GpuiView.place` places every node's view, at any depth.
	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit

	// A container does not scroll, so a view in it is pressed as soon as a finger is on it.
	override fun shouldDelayChildPressedState(): Boolean = false

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun dispatchDraw(canvas: Canvas) = drawCut(canvas, overflow) { super.dispatchDraw(it) }

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
		drawShadows(canvas, child)
		return super.drawChild(canvas, child, drawingTime)
	}

	// The nested scrolls of content in this view move the value of the node's drag, as `Drags` decides. Android's
	// `ScrollView` sends them through the methods without a type, which are a touch's.

	override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int) =
		drags.startNested(node, this, axes, type)

	override fun onStartNestedScroll(child: View, target: View, axes: Int) =
		onStartNestedScroll(child, target, axes, ViewCompat.TYPE_TOUCH)

	override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) = Unit

	override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) =
		drags.preScrollNested(node, dy, consumed, type)

	override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray) =
		onNestedPreScroll(target, dx, dy, consumed, ViewCompat.TYPE_TOUCH)

	override fun onNestedScroll(
		target: View,
		dxConsumed: Int,
		dyConsumed: Int,
		dxUnconsumed: Int,
		dyUnconsumed: Int,
		type: Int,
		consumed: IntArray,
	) = drags.scrollNested(node, dyUnconsumed, consumed)

	override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int, type: Int) =
		drags.scrollNested(node, dyUnconsumed, null)

	override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int) =
		drags.scrollNested(node, dyUnconsumed, null)

	override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float) =
		drags.preFlingNested(node, velocityY)

	override fun onStopNestedScroll(target: View, type: Int) = drags.stopNested(node, type)

	override fun onStopNestedScroll(target: View) {
		super.onStopNestedScroll(target)
		onStopNestedScroll(target, ViewCompat.TYPE_TOUCH)
	}
}
