package io.github.namecallfilter.gpui

import android.content.Context
import android.util.SparseArray
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

/** The snap point of a drag that settles on none, as the app is told it. */
internal const val NO_SNAP = -1

/** No node, as a drag that a finger may start has none along an axis. */
internal const val NO_DRAG = -1

/**
 * The drags that nodes declare, and the one that a finger runs.
 *
 * When a finger comes down, the innermost node under it along each axis that declares a drag is one the touch may start,
 * as [Host.forEachNodeAt] finds the nodes a touch goes to. Once the finger has moved past touch slop, the one along the
 * axis it moved further along takes the touch from the views under the finger, as [claimant] chooses, unless one of
 * them took it first, as a view that scrolls across that axis does. The drag then moves its value as far as the finger
 * moves, measured in the host's view, which the dragged view moving does not change, and follows only the finger that
 * came down first. A drag that follows position first puts the value where the finger is along the node, as [position]
 * maps it from where the finger came down in the node, and a finger that lifts before it moves past slop sets the value
 * of each such drag it may start. When that finger lifts, or the touch is cancelled, the value settles on the snap point
 * that [snapPoint] chooses, after a fling only for a drag that follows movement.
 */
internal class Drags(context: Context, private val host: Host, private val values: DrivenValues) {
	interface Host {
		/**
		 * Calls [visit] with each node whose view is drawn at ([x], [y]) in the host's view and takes a touch there, with
		 * that view and the point in its coordinates, from the outermost in.
		 */
		fun forEachNodeAt(x: Float, y: Float, visit: (node: Int, view: View, x: Float, y: Float) -> Unit)

		/**
		 * Takes the touch from the app's pointer and from the views around the host's view, as the host's view takes it
		 * from the views under the finger.
		 */
		fun take()
	}

	private val declared = SparseArray<Wire.Drag>()

	private val slop: Float
	private val minFling: Float
	private val maxFling: Float
	private val density = context.resources.displayMetrics.density

	init {
		val configuration = ViewConfiguration.get(context)
		slop = configuration.scaledTouchSlop.toFloat()
		minFling = configuration.scaledMinimumFlingVelocity.toFloat()
		maxFling = configuration.scaledMaximumFlingVelocity.toFloat()
	}

	/** The finger that a drag follows, while it is down and a drag may start or runs. */
	private var pointer = MotionEvent.INVALID_POINTER_ID

	/** Where [pointer] came down in the host's view. */
	private var downX = 0f
	private var downY = 0f

	/** The drag along each axis that the touch may start, or null. */
	private var horizontal: Candidate? = null
	private var vertical: Candidate? = null

	private var velocity: VelocityTracker? = null

	/**
	 * Whether [pointer] has stayed within touch slop of where it came down, with no other finger, so that its lift is a
	 * tap.
	 */
	private var tapping = false

	/** The drag that the finger runs, until it lifts or another writer takes its value over. */
	private var held: Held? = null

	/** Whether a drag took the touch, which the host's view then takes from the views in it. */
	var taken = false
		private set

	/**
	 * Has [node] declare [drag], or none. A finger's drag of a node that no longer declares one of the value it moves is
	 * released with no fling.
	 */
	fun declare(node: Int, drag: Wire.Drag?) {
		if (drag == null) declared.remove(node) else declared.put(node, drag)
		val held = held ?: return
		if (held.node != node) return
		if (drag?.value == held.drag.value) held.drag = drag else release(held, 0f)
	}

	/** Forgets [node], which is gone. */
	fun forget(node: Int) = declare(node, null)

	/** Follows [event] of a touch on the host's view, in its coordinates. */
	fun watch(event: MotionEvent) {
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> down(event)
			MotionEvent.ACTION_MOVE -> move(event)
			MotionEvent.ACTION_POINTER_DOWN -> tapping = false
			MotionEvent.ACTION_POINTER_UP -> if (event.getPointerId(event.actionIndex) == pointer) up(event, true)
			MotionEvent.ACTION_UP -> up(event, true)
			MotionEvent.ACTION_CANCEL -> up(event, false)
		}
	}

	/** Lets a view in the host's view keep the touch it took, unless a drag took it first. */
	fun letGo() {
		if (!taken) end()
	}

	/** Releases the drag a finger runs with no fling, as the host does before it detaches. */
	fun finish() {
		held?.let { release(it, 0f) }
		end()
	}

	fun clear() {
		declared.clear()
		held = null
		end()
	}

	private fun down(event: MotionEvent) {
		end()
		host.forEachNodeAt(event.x, event.y) { node, view, x, y ->
			val drag = declared[node] ?: return@forEachNodeAt
			val across = drag.axis == Wire.Axis.HORIZONTAL
			val size = (if (across) view.width else view.height).toFloat()
			val travel = drag.travel * if (drag.travelUnit == Wire.TravelUnit.DP) density else size
			if (travel == 0f) return@forEachNodeAt
			val candidate = if (across) Candidate(node, travel, size, event.x - x) else Candidate(node, travel, size, event.y - y)
			if (across) horizontal = candidate else vertical = candidate
		}
		if (horizontal == null && vertical == null) return
		tapping = true
		pointer = event.getPointerId(0)
		downX = event.x
		downY = event.y
		velocity = VelocityTracker.obtain().also { it.addMovement(event) }
	}

	private fun move(event: MotionEvent) {
		val index = event.findPointerIndex(pointer)
		if (index < 0) return
		velocity?.addMovement(event)
		val x = event.getX(index)
		val y = event.getY(index)
		val held = held
		if (held != null) return held.follow(if (held.horizontal) x else y)
		if (taken) return
		val horizontal = horizontal
		val vertical = vertical
		val dx = x - downX
		val dy = y - downY
		if (abs(dx) > slop || abs(dy) > slop) tapping = false
		val node = claimant(horizontal?.node ?: NO_DRAG, vertical?.node ?: NO_DRAG, dx, dy, slop)
		when (node) {
			NO_DRAG -> return
			horizontal?.node -> claim(horizontal, true, x)
			else -> claim(vertical!!, false, y)
		}
	}

	private fun claim(candidate: Candidate, horizontal: Boolean, at: Float) {
		val drag = declared[candidate.node] ?: return
		taken = true
		host.take()
		hold(candidate, drag, horizontal, at)
	}

	/**
	 * Has the finger, at [at] along the axis, run [candidate]'s [drag] from now on, which first puts the value where the
	 * finger is if the drag follows position.
	 */
	private fun hold(candidate: Candidate, drag: Wire.Drag, horizontal: Boolean, at: Float): Held {
		val held = Held(candidate.node, drag, horizontal, candidate.travel, at)
		this.held = held
		held.start = values.hold(drag.value, held)
		held.number = held.start
		if (drag.kind == Wire.DragKind.POSITION) {
			held.start = position(at - candidate.edge, candidate.size, candidate.travel, drag.min, drag.max)
			held.follow(at)
		}
		return held
	}

	/**
	 * Releases the drag that the finger runs as [event] lifts it, if it [lifted] and the touch was not cancelled, with the
	 * speed it left at if the drag follows movement. A lift that is a tap sets the value of each drag that follows
	 * position.
	 */
	private fun up(event: MotionEvent, lifted: Boolean) {
		val held = held
		val velocity = velocity
		if (held != null && velocity != null) {
			var speed = 0f
			if (lifted && held.drag.kind == Wire.DragKind.MOVEMENT) {
				velocity.addMovement(event)
				velocity.computeCurrentVelocity(1000, maxFling)
				speed = if (held.horizontal) velocity.getXVelocity(pointer) else velocity.getYVelocity(pointer)
			}
			release(held, speed)
		} else if (lifted && tapping) {
			val index = event.findPointerIndex(pointer)
			horizontal?.let { tap(it, true, event.getX(index)) }
			vertical?.let { tap(it, false, event.getY(index)) }
		}
		end()
	}

	/** Puts the value of [candidate]'s drag, if it follows position, where a tap lifted at [at] along its axis. */
	private fun tap(candidate: Candidate, horizontal: Boolean, at: Float) {
		val drag = declared[candidate.node] ?: return
		if (drag.kind == Wire.DragKind.POSITION) release(hold(candidate, drag, horizontal, at), 0f)
	}

	/** Settles the value that [held] moves, which the finger left at [speed] pixels a second along its axis. */
	private fun release(held: Held, speed: Float) {
		this.held = null
		val drag = held.drag
		val velocity = valueVelocity(speed, held.travel, drag.min, drag.max, held.number)
		val snap = snapPoint(drag.snapPoints, held.number, velocity, abs(speed) >= minFling)
		val target = if (snap == NO_SNAP) held.number else drag.snapPoints[snap]
		values.release(drag.value, snap, target, velocity, drag.settle)
	}

	private fun end() {
		pointer = MotionEvent.INVALID_POINTER_ID
		horizontal = null
		vertical = null
		tapping = false
		taken = false
		velocity?.recycle()
		velocity = null
	}

	/**
	 * A drag of [node] that a touch may start, whose finger moves [travel] pixels to take its value across its bounds, and
	 * whose view is [size] pixels long along the axis, with its left or top edge at [edge] in the host's view when the
	 * finger came down, as far as the finger was from it then. A view drawn at another scale has the finger move its
	 * value at that scale, as it does one that follows movement.
	 */
	private class Candidate(val node: Int, val travel: Float, val size: Float, val edge: Float)

	/**
	 * The drag of [node] that the finger runs, along the horizontal axis or the vertical one, which moves its value
	 * across its bounds as the finger moves [travel] pixels from [anchor], where it took the touch.
	 */
	private inner class Held(
		val node: Int,
		var drag: Wire.Drag,
		val horizontal: Boolean,
		val travel: Float,
		private val anchor: Float,
	) : DrivenValues.Holder {
		/** Where the value was when the finger took it. */
		var start = 0f

		/** Where the finger has moved the value. */
		var number = 0f

		fun follow(at: Float) {
			val drag = drag
			number = (start + (at - anchor) / travel * (drag.max - drag.min)).coerceIn(drag.min, drag.max)
			values.drag(drag.value, number)
		}

		override fun lost() {
			if (held === this) held = null
		}
	}
}

/**
 * Of the nodes under a finger that declare a drag along each axis, [horizontal] and [vertical], or [NO_DRAG], the one
 * that takes the touch now that the finger has moved [dx] and [dy] pixels from where it came down: the one along the
 * axis it has moved further along, once that is past [slop]. A move mostly along the other axis is left to the views
 * under the finger, as a list that scrolls across a row's drag takes it. [NO_DRAG] if none.
 */
internal fun claimant(horizontal: Int, vertical: Int, dx: Float, dy: Float, slop: Float): Int = when {
	abs(dx) >= abs(dy) -> if (abs(dx) > slop) horizontal else NO_DRAG
	else -> if (abs(dy) > slop) vertical else NO_DRAG
}

/**
 * The number that a drag from [min] to [max] that follows position puts its value at when the finger is [along] pixels
 * from the left or top edge of a view [size] pixels long: [min] at the start of [travel] pixels from that edge, or from
 * the other edge if it is negative, and [max] at its end. Beyond those it is outside the bounds, which the drag keeps the
 * value within.
 */
internal fun position(along: Float, size: Float, travel: Float, min: Float, max: Float): Float =
	min + (along - if (travel > 0) 0f else size) / travel * (max - min)

/**
 * How fast a value at [number] from [min] to [max] moves, a second, when the finger leaves it at [speed] pixels a second
 * along a [travel] of pixels that takes it across its bounds: as fast as the finger moves it, or not at all if the
 * finger moves on past the bound it is held at.
 */
internal fun valueVelocity(speed: Float, travel: Float, min: Float, max: Float, number: Float): Float {
	val velocity = speed / travel * (max - min)
	return if (velocity > 0 && number >= max || velocity < 0 && number <= min) 0f else velocity
}

/**
 * The index in [snapPoints], which ascend, of the one that a value released at [number], moving [velocity] a second,
 * settles on: if it was [flung], the first beyond the number in the direction it moves, or the last that way if none is
 * beyond it, and if not, the nearest. [NO_SNAP] if there are none.
 */
internal fun snapPoint(snapPoints: FloatArray, number: Float, velocity: Float, flung: Boolean): Int = when {
	snapPoints.isEmpty() -> NO_SNAP
	flung && velocity > 0 -> snapPoints.indexOfFirst { it > number }.takeIf { it >= 0 } ?: snapPoints.lastIndex
	flung && velocity < 0 -> snapPoints.indexOfLast { it < number }.takeIf { it >= 0 } ?: 0
	else -> snapPoints.indices.minBy { abs(snapPoints[it] - number) }
}
