package io.github.namecallfilter.gpui

import android.graphics.Matrix
import android.util.SparseArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.IEEErem
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The pinches that nodes declare, and the one that fingers run.
 *
 * Of the nodes under the first two fingers that came down on any that declares a pinch, the innermost under both is the
 * one they may pinch. It takes the touch from the views under the fingers, and from a drag of its own node, once the
 * fingers have moved past touch slop toward, away from or around each other, or one of them has for a pinch that pans,
 * each from where it came down, as a view that scrolls measures its first finger. That is no later than such a view
 * takes the touch, as this sees each event before the views do, unless the fingers move side by side. A view or the drag
 * of another node that took the touch first keeps it.
 *
 * The pinch then moves each value it names as [PinchMotion] has the element under the fingers move, in the pixels of the
 * parent of the node's view, which the pinch moving the view does not change. It follows the two fingers that came down
 * first, and goes on from where the values are as a finger lifts or comes down, wherever that is. Once the last finger
 * lifts, or the touch is cancelled, it leaves the values where they are.
 */
internal class Pinches(
	private val hostView: View,
	private val host: Drags.Host,
	private val values: DrivenValues,
	private val drags: Drags,
) {
	private val declared = SparseArray<Wire.Pinch>()

	private val slop = ViewConfiguration.get(hostView.context).scaledTouchSlop.toFloat()
	private val density = hostView.resources.displayMetrics.density

	/**
	 * The fingers that are down, in the order they came down: those on a node that declares a pinch, and any that comes
	 * down once a pinch took the touch.
	 */
	private val fingers = ArrayList<Finger>(2)

	/** Whether a view took the touch, which then starts no pinch. */
	private var refused = false

	/** Whether a pinch took the touch, which the host's view then takes from the views in it. */
	var taken = false
		private set

	private var running: Running? = null

	/** Has [node] declare [pinch], or none. A pinch that runs ends if its node no longer declares one of the same values. */
	fun declare(node: Int, pinch: Wire.Pinch?) {
		if (pinch == null) declared.remove(node) else declared.put(node, pinch)
		val running = running?.takeIf { it.node == node } ?: return
		if (pinch != null && pinch.movesValuesOf(running.pinch)) running.redeclare(pinch) else release()
	}

	/** Follows [event] of a touch on the host's view, in its coordinates, before [Drags] and the views in it do. */
	fun follow(event: MotionEvent) {
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				finish()
				down(event)
			}
			MotionEvent.ACTION_POINTER_DOWN -> down(event)
			MotionEvent.ACTION_MOVE -> move(event)
			MotionEvent.ACTION_POINTER_UP -> lift(event.getPointerId(event.actionIndex))
			MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> finish()
		}
	}

	/** Lets a view in the host's view keep the touch it took, unless a pinch took it first. */
	fun letGo() {
		if (taken) return
		refused = true
		fingers.clear()
	}

	/** Ends the pinch that runs, if one does, and forgets the touch, as the host does before it detaches. */
	fun finish() {
		release()
		fingers.clear()
		refused = false
		taken = false
	}

	fun clear() = declared.clear()

	private fun down(event: MotionEvent) {
		if (refused) return
		val index = event.actionIndex
		val x = event.getX(index)
		val y = event.getY(index)
		val under = ArrayList<Target>()
		if (!taken) {
			host.forEachNodeAt(x, y) { node, view, _, _ -> if (pinchOf(node, view) != null) under.add(Target(node, view)) }
			if (under.isEmpty()) return
		}
		fingers.add(Finger(event.getPointerId(index), x, y, under))
		running?.hold()
	}

	private fun move(event: MotionEvent) {
		for (index in fingers.indices) {
			val finger = fingers[index]
			val at = event.findPointerIndex(finger.pointer)
			finger.x = event.getX(at)
			finger.y = event.getY(at)
		}
		val running = running
		if (running != null) running.follow() else if (!taken && fingers.size > 1) start(fingers[0], fingers[1])
	}

	private fun lift(pointer: Int) {
		if (!fingers.removeAll { it.pointer == pointer }) return
		if (fingers.isEmpty()) release() else running?.hold()
	}

	/** Has [first] and [second] run the pinch of the innermost node under both, once they have moved far enough for it. */
	private fun start(first: Finger, second: Finger) {
		val (node, view) = first.under.lastOrNull { it in second.under } ?: return
		val pinch = pinchOf(node, view) ?: return
		if (!drags.leaveTouchTo(node)) return
		val pans = pinch.panX != null || pinch.panY != null
		val apart = hypot(second.movedX - first.movedX, second.movedY - first.movedY)
		val moved = if (pans) maxOf(apart, hypot(first.movedX, first.movedY), hypot(second.movedX, second.movedY)) else apart
		if (moved <= slop) return
		val toMiddle = toMiddle(view) ?: return
		taken = true
		host.take()
		// The pinch takes the values that its node's drag moves over before that drag is released, so that none settles.
		running = Running(node, pinch, toMiddle)
		drags.stop()
	}

	private fun release() {
		val ended = running ?: return
		running = null
		ended.release()
	}

	/** The pinch that [node] declares, if [view] is still the node's view. */
	private fun pinchOf(node: Int, view: View): Wire.Pinch? = declared[node]?.takeIf { host.isViewOf(node, view) }

	/**
	 * What maps a point in the host's view to where it is from the point that [view] is scaled and turned about, where the
	 * view is laid out, in the pixels of its parent: null if the view is in none, or in one scaled to nothing.
	 */
	private fun toMiddle(view: View): Matrix? {
		val parent = view.parent as? View ?: return null
		val toMiddle = Matrix()
		if (!Matrix().also(parent::transformMatrixToGlobal).invert(toMiddle)) return null
		toMiddle.preConcat(Matrix().also(hostView::transformMatrixToGlobal))
		toMiddle.postTranslate(parent.scrollX - view.left - view.pivotX, parent.scrollY - view.top - view.pivotY)
		return toMiddle
	}

	/** A [node] that declares a pinch, whose [view] a finger came down on. */
	private data class Target(val node: Int, val view: View)

	/**
	 * The finger [pointer], which came down at ([downX], [downY]) in the host's view, on the nodes [under] it that declare a
	 * pinch, from the outermost in.
	 */
	private class Finger(val pointer: Int, private val downX: Float, private val downY: Float, val under: List<Target>) {
		var x = downX
		var y = downY

		val movedX get() = x - downX
		val movedY get() = y - downY
	}

	/** The [pinch] of [node] that [fingers] run, where [toMiddle] maps a point in the host's view to. */
	private inner class Running(val node: Int, pinch: Wire.Pinch, private val toMiddle: Matrix) {
		var pinch = pinch
			private set

		private val scale = pinch.scale?.let { Held(it, 1f) }
		private val rotation = pinch.rotation?.let { Held(it, 1f) }
		private val panX = pinch.panX?.let { Held(it, if (host.rtl) -density else density) }
		private val panY = pinch.panY?.let { Held(it, density) }

		private val motion = PinchMotion()
		private val points = FloatArray(4)

		init {
			hold()
		}

		/** Moves the values from where they are now, with the fingers that are down now. */
		fun hold() {
			val scales = if (scale?.holding == true) pinch.minScale..pinch.maxScale else 1f..1f
			motion.hold(
				fingersAt(),
				scale = (scale?.number ?: 1f).coerceIn(scales),
				scales = scales,
				rotation = rotation?.number ?: 0f,
				rotates = rotation?.holding == true,
				x = panX?.number ?: 0f,
				y = panY?.number ?: 0f,
			)
		}

		fun follow() {
			motion.follow(fingersAt())
			scale?.moveTo(motion.scale)
			rotation?.moveTo(motion.rotation)
			panX?.moveTo(motion.x)
			panY?.moveTo(motion.y)
		}

		/** Goes on as [pinch], of the same values, says from here on. */
		fun redeclare(pinch: Wire.Pinch) {
			this.pinch = pinch
			hold()
		}

		fun release() {
			scale?.release()
			rotation?.release()
			panX?.release()
			panY?.release()
		}

		/** Where the two fingers that the pinch follows are, or the one that is down twice, as [PinchMotion] takes them. */
		private fun fingersAt(): FloatArray {
			val first = fingers[0]
			val second = fingers.getOrElse(1) { first }
			points[0] = first.x
			points[1] = first.y
			points[2] = second.x
			points[3] = second.y
			toMiddle.mapPoints(points)
			return points
		}

		/** The driven value [value], which the pinch moves until another writer takes it over, where one of it is [unit]. */
		private inner class Held(private val value: Int, private val unit: Float) : DrivenValues.Holder {
			/** Where the pinch has moved the value, in [unit]s of it. */
			var number = values.hold(value, this) * unit
				private set

			var holding = true
				private set

			fun moveTo(number: Float) {
				if (!holding) return
				this.number = number
				values.drag(value, number / unit)
			}

			fun release() {
				if (holding) values.leave(value)
				holding = false
			}

			override fun lost() {
				holding = false
				hold()
			}
		}
	}
}

/** Whether this pinch moves the values that [other] does, each as it does, within whichever bounds. */
private fun Wire.Pinch.movesValuesOf(other: Wire.Pinch) =
	copy(minScale = other.minScale, maxScale = other.maxScale) == other

/**
 * Where fingers have moved an element that they hold: it is drawn [scale] times its size and turned [rotation] degrees
 * clockwise about its middle, which is ([x], [y]) from where it is laid out. The point of the element that was halfway
 * between two fingers when they took hold of it stays there, it grows as many times as the distance between them does,
 * and turns as far as the line from one to the other.
 *
 * The fingers are four numbers, where one finger is and where the other is, from where the element's middle is laid out.
 * One finger that is both moves the element, and neither scales nor turns it.
 */
internal class PinchMotion {
	var scale = 1f
		private set
	var rotation = 0f
		private set
	var x = 0f
		private set
	var y = 0f
		private set

	private var scales = 1f..1f
	private var rotates = false

	/** The scale and the rotation when the fingers took hold of the element, and how far apart they were. */
	private var heldScale = 1f
	private var heldRotation = 0f
	private var heldSpan = 1f

	/** Where the point halfway between the fingers was from the element's middle when they took hold of it. */
	private var heldX = 0f
	private var heldY = 0f

	/** Which way one finger is from the other, and how far that has turned since they took hold of the element. */
	private var angle = 0f
	private var turned = 0f

	/**
	 * Has [fingers] hold the element where it is now, as the properties of the same names say, and from here on move it
	 * with its scale kept in [scales], and turn it only if it [rotates].
	 */
	fun hold(
		fingers: FloatArray,
		scale: Float,
		scales: ClosedFloatingPointRange<Float>,
		rotation: Float,
		rotates: Boolean,
		x: Float,
		y: Float,
	) {
		this.scale = scale
		this.scales = scales
		this.rotation = rotation
		this.rotates = rotates
		this.x = x
		this.y = y
		heldScale = scale
		heldRotation = rotation
		heldSpan = span(fingers)
		heldX = (fingers[0] + fingers[2]) / 2 - x
		heldY = (fingers[1] + fingers[3]) / 2 - y
		angle = angle(fingers)
		turned = 0f
	}

	/** Moves the element with the fingers that hold it, which are now at [fingers]. */
	fun follow(fingers: FloatArray) {
		scale = (heldScale * span(fingers) / heldSpan).coerceIn(scales)
		val angle = angle(fingers)
		// The shorter way around, so that the line between the fingers goes on past half a turn.
		if (rotates) turned += (angle - this.angle).IEEErem(360f)
		this.angle = angle
		rotation = heldRotation + turned
		val turn = Math.toRadians(turned.toDouble()).toFloat()
		val cos = cos(turn) * scale / heldScale
		val sin = sin(turn) * scale / heldScale
		x = (fingers[0] + fingers[2]) / 2 - (cos * heldX - sin * heldY)
		y = (fingers[1] + fingers[3]) / 2 - (sin * heldX + cos * heldY)
	}

	/** How far apart [fingers] are, at least a pixel, as how many times further apart they come is measured against it. */
	private fun span(fingers: FloatArray) = hypot(fingers[2] - fingers[0], fingers[3] - fingers[1]).coerceAtLeast(1f)

	/** Which way the second of [fingers] is from the first, in degrees clockwise. */
	private fun angle(fingers: FloatArray) =
		Math.toDegrees(atan2(fingers[3] - fingers[1], fingers[2] - fingers[0]).toDouble()).toFloat()
}
