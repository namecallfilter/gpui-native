package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.core.view.NestedScrollingParent3

internal interface NodeView {
	val node: Int
}

internal interface InteractiveView : NodeView {
	var pointerEvents: Int
	var accessibility: NodeAccessibility?
	var touchTarget: Float
	var occludes: Boolean
}

internal interface ParentView : InteractiveView {
	val content: ChildrenView
}

// Android only forwards parent drawable state to children that had duplicateParentState enabled when added;
// refresh manually because gpui enables it dynamically via props.
internal fun ViewGroup.refreshDuplicates() {
	for (index in 0 until childCount) {
		val child = getChildAt(index)
		if (child.isDuplicateParentStateEnabled) child.refreshDrawableState()
	}
}

internal abstract class ChildrenView(context: Context) : ViewGroup(context) {
	override fun drawableStateChanged() {
		super.drawableStateChanged()
		refreshDuplicates()
	}

	// Reparent via temporary detach so the view stays window-attached (preserving focus, IME, and scroll state).
	fun take(view: View, index: Int) {
		val from = view.parent as ChildrenView
		view.dispatchStartTemporaryDetach()
		// Clear old parent's mFocused link so it doesn't later blur the reparented view.
		if (view.hasFocus()) from.clearChildFocus(view)
		from.detachViewFromParent(view)
		attachViewToParent(view, index, view.layoutParams)
		view.dispatchFinishTemporaryDetach()
	}
}

// Intermediate wrapper duplicates parent drawable state so descendants inheriting state still receive it.
internal abstract class NodeContent(context: Context) : ChildrenView(context) {
	init {
		isDuplicateParentStateEnabled = true
	}
}

internal open class ContainerView(context: Context, final override val node: Int, private val drags: Drags) :
	ChildrenView(context),
	ParentView,
	OverflowView,
	NestedScrollingParent3 {
	class InspectionCompanion : NodeInspection<ContainerView>()

	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false
	override val content: ChildrenView get() = this
	final override val overflow = Overflow(this)

	init {
		clipChildren = false
	}

	// Layout is driven top-down by GpuiView.place.
	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit

	override fun shouldDelayChildPressedState(): Boolean = false

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun dispatchDraw(canvas: Canvas) = drawCut(canvas, overflow) { super.dispatchDraw(it) }

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
		drawShadows(canvas, child)
		return super.drawChild(canvas, child, drawingTime)
	}

	override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int) =
		drags.startNested(node, this, axes, type)

	override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) = Unit

	override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) =
		drags.preScrollNested(this, dy, consumed)

	override fun onNestedScroll(
		target: View,
		dxConsumed: Int,
		dyConsumed: Int,
		dxUnconsumed: Int,
		dyUnconsumed: Int,
		type: Int,
		consumed: IntArray,
	) = drags.scrollNested(this, dyUnconsumed, consumed)

	override fun onNestedScroll(target: View, dxConsumed: Int, dyConsumed: Int, dxUnconsumed: Int, dyUnconsumed: Int, type: Int) =
		drags.scrollNested(this, dyUnconsumed, null)

	override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float) = drags.preFlingNested(this)

	override fun onStopNestedScroll(target: View, type: Int) = drags.stopNested(this, type)
}
