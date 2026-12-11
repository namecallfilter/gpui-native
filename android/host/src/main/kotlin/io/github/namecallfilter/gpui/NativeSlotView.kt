package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import org.json.JSONObject

/**
 * The view of a native view node. It holds the view that the factory registered under the node's
 * name made, which it measures for the layout and gives its frame less the node's padding and border.
 */
internal class NativeSlotView(context: Context, override val node: Int, private val host: GpuiView) :
	ViewGroup(context),
	InteractiveView,
	OverflowView {
	class InspectionCompanion : NodeInspection<NativeSlotView>()

	override var pointerEvents = Wire.PointerEvents.NONE
	override var accessibility: NodeAccessibility? = null
	override var touchTarget = 0f
	override var occludes = false
	override val overflow = Overflow(this)

	/** How far in from each of its edges, in pixels, it shows the view it holds. */
	private val insets = Rect()

	/** The name of the factory whose view it holds, as the app sent it. An empty one is no view. */
	var name = ""

	/** The arguments of the view it holds, the text of a JSON object as the app sent it. An empty one has no members. */
	var arguments = ""

	/** The factory that made the view it holds, which is registered as [made]. */
	private var factory: NativeViewFactory<View>? = null
	private var made = ""

	/** The arguments that it last gave the view it holds. */
	private var given: String? = null

	init {
		// A view it holds that can take focus takes it in the slot's place, so a key does not stop at the slot as well and
		// the app's focus lands inside. The slot takes focus itself only when the view it holds cannot.
		descendantFocusability = FOCUS_AFTER_DESCENDANTS
		clipChildren = false
	}

	override fun getChildVisibleRect(child: View, r: Rect, offset: Point?) =
		inSight(super.getChildVisibleRect(child, r, offset), r)

	/**
	 * Holds a view that the factory registered as [name] makes, if it holds one of another factory, and gives the view
	 * [arguments] if they changed. The host calls this once it has set the node's props.
	 */
	fun show() {
		if (name != made) {
			removeAllViews()
			made = name
			given = null
			@Suppress("UNCHECKED_CAST")
			factory = if (name.isEmpty()) null else GpuiView.nativeViewFactory(name) as NativeViewFactory<View>
			factory?.let { addView(it.create(context)) }
		}
		val factory = factory ?: return
		if (arguments == given) return
		given = arguments
		factory.update(getChildAt(0), JSONObject(arguments.ifEmpty { "{}" }))
	}

	/**
	 * Measures the view it holds in a `View.MeasureSpec` mode and a length in pixels for each axis, and returns the
	 * width and the height it measures as two floats in a long.
	 */
	fun measure(widthMode: Int, width: Float, heightMode: Int, height: Float): Long {
		val view = getChildAt(0) ?: return 0
		// The layout measures the view while it lays the nodes out, and cannot be told then to measure it again. A
		// request for a layout stops at a view group that has asked for one, so this stops those that the view makes
		// as it is measured, as the view groups that Android measures in a layout pass do.
		forceLayout()
		view.measure(MeasureSpec.makeMeasureSpec(width.toInt(), widthMode), MeasureSpec.makeMeasureSpec(height.toInt(), heightMode))
		return (view.measuredWidth.toFloat().toRawBits().toLong() shl 32) or (view.measuredHeight.toFloat().toRawBits().toLong() and 0xFFFF_FFFF)
	}

	/** Shows the view it holds [left], [top], [right] and [bottom] pixels in from its edges. */
	fun inset(left: Int, top: Int, right: Int, bottom: Int) {
		if (insets.left == left && insets.top == top && insets.right == right && insets.bottom == bottom) return
		insets.set(left, top, right, bottom)
		// The layout tells it this before it is placed, which can be at the size it had, and so measures and lays out
		// the view it holds again only if this asks.
		forceLayout()
	}

	/** Gives this view the frame [width] by [height] pixels at ([x], [y]) in its parent, and the view it holds the frame less its insets. */
	fun place(x: Int, y: Int, width: Int, height: Int) {
		measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
		layout(x, y, x + width, y + height)
	}

	override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
		val width = MeasureSpec.getSize(widthMeasureSpec)
		val height = MeasureSpec.getSize(heightMeasureSpec)
		getChildAt(0)?.measure(
			MeasureSpec.makeMeasureSpec((width - insets.left - insets.right).coerceAtLeast(0), MeasureSpec.EXACTLY),
			MeasureSpec.makeMeasureSpec((height - insets.top - insets.bottom).coerceAtLeast(0), MeasureSpec.EXACTLY),
		)
		setMeasuredDimension(width, height)
	}

	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
		getChildAt(0)?.layout(insets.left, insets.top, right - left - insets.right, bottom - top - insets.bottom)
	}

	override fun draw(canvas: Canvas) = drawBox(canvas) { super.draw(it) }

	override fun dispatchDraw(canvas: Canvas) = drawCut(canvas, overflow) { super.dispatchDraw(it) }

	// The view it holds asks for a layout when what it shows changes, which can change the size it
	// measures. ViewGroup's constructor asks for one before `host` is set.
	@Suppress("SENSELESS_COMPARISON")
	override fun requestLayout() {
		super.requestLayout()
		if (host != null) host.measureAgain(node)
	}
}
