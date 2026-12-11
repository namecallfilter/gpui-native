package io.github.namecallfilter.gpui

import android.content.Context
import android.graphics.Matrix
import android.util.SparseArray
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import androidx.core.view.ViewCompat
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.roundToInt

/** The snap point of a drag that settles on none, as the app is told it. */
internal const val NO_SNAP = -1

/** No node, as a drag that a finger may start has none along an axis. */
internal const val NO_DRAG = -1

/**
 * The drags that nodes declare, and those that a finger runs: one, or two along both axes of a node that declares one
 * across the other.
 *
 * When a finger comes down, the innermost node under it along each axis that declares a drag is one the touch may start,
 * as [Host.forEachNodeAt] finds the nodes a touch goes to. Once the finger has moved past touch slop, the one along the
 * axis it moved further along takes the touch from the views under the finger, as [claimant] chooses, unless one of
 * them took it first, as a view that scrolls across that axis does. The drag then moves its value as far as the finger
 * moves in the node's view: [fromHost] maps the finger's movement in the host's view, which the dragged view moving
 * does not change, through the scales and turns that the node's view was drawn with when the finger came down. The drag
 * follows only the finger that came down first. A drag that follows position first puts the value where the finger is
 * along the node, as [position] maps it from where the finger came down in the node, and a finger that lifts before it
 * moves past slop sets the value of each such drag it may start. A drag in steps keeps the value on the snap point
 * nearest to where it would follow position. When that finger lifts, or the touch is cancelled, the value settles on
 * the snap point that [snapPoint] chooses, after a fling only for a drag that follows movement, or coasts on if the drag
 * has none and a coast. The drag presses the
 * values it names from when the finger takes the touch until it lets its value go. A drag that takes the touch runs
 * together with the one across it, if its node declares both, and each moves and settles its own value.
 *
 * A drag whose value lets content in its node scroll at a bound, as a sheet that holds a list does once it is open, does
 * not take a touch that comes down on content in its node that scrolls along its axis: a list, whether or not its rows
 * fill it, or a vertical scroll container whose content is taller than it. The node's view, a [ContainerView], takes the
 * content's nested scrolls, and the value moves with them, by how far the content scrolls, as [nestedNumber] splits
 * that between the two. The value then follows whichever finger the content follows, which goes on with another finger
 * when the first lifts. When the content's last finger lifts with the value held away from that bound, the value settles
 * at the speed the finger lifts at in the node's view, which a fling of the content gives in place of the content
 * flinging if the finger is fast enough. Otherwise the content's fling moves the value on with what the content does
 * not take, until the fling ends. A finger's drag of the value, or another writer that takes it over, moves it in place
 * of the nested scrolls until they end.
 */
internal class Drags(context: Context, private val host: Host, private val values: DrivenValues) {
	interface Host {
		/**
		 * Calls [visit] with each node whose view a touch at ([x], [y]) in the host's view goes to, with that view and the
		 * point in its coordinates, from the outermost in.
		 */
		fun forEachNodeAt(x: Float, y: Float, visit: (node: Int, view: View, x: Float, y: Float) -> Unit)

		/**
		 * Takes the touch from the app's pointer and from the views around the host's view, as the host's view takes it
		 * from the views under the finger.
		 */
		fun take()

		/**
		 * Whether [view] is still the view of [node]. The view of a node with an exit is drawn for the exit once the node
		 * is gone, and the node's id is another node's once the engine gives it out again.
		 */
		fun isViewOf(node: Int, view: View): Boolean

		/** Whether the app is shown from right to left, where a finger that moves to the left moves along the horizontal axis. */
		val rtl: Boolean
	}

	private val declared = SparseArray<Wire.Drag>()

	/** The drags that nodes declare across those in [declared]. */
	private val declaredAcross = SparseArray<Wire.Drag>()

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

	/** Every finger of the touch, from when it comes down, whichever view takes it. */
	private val velocity = VelocityTracker.obtain()

	/**
	 * The finger that lifts in the event that [watch] passes on, while it passes the event on, and none when none lifts in
	 * it and between events: the finger at whose speed the nested scrolls of content that end with it, or that it flings,
	 * release their value.
	 */
	private var lifted = MotionEvent.INVALID_POINTER_ID

	/** A movement or a speed that [toNode] maps into a node's view. */
	private val vector = FloatArray(2)

	/**
	 * Whether [pointer] has stayed within touch slop of where it came down, with no other finger, so that its lift is a
	 * tap.
	 */
	private var tapping = false

	/** The drags that the finger runs, each until the finger lifts or another writer takes its value over. */
	private val held = ArrayList<Held>(2)

	/** The node whose drag took the touch, or [NO_DRAG]. */
	private var takenBy = NO_DRAG

	/** Whether a drag took the touch, which the host's view then takes from the views in it. */
	val taken get() = takenBy != NO_DRAG

	/**
	 * The nested scrolls of content that go on, by the view of the node whose drag takes them. A view can go before its
	 * content ends them, so the map holds its views weakly.
	 */
	private val scrolls = WeakHashMap<View, NestedScroll>()

	/**
	 * Has [node] declare [drag], or none. A drag of a node that no longer declares one of the value it moves, by a finger
	 * or by nested scrolls, is released with no fling.
	 */
	fun declare(node: Int, drag: Wire.Drag?) = declare(declared, node, drag)

	/** Has [node] declare [drag] across the one that [declare] gives it, or none, as [declare] does. */
	fun declareAcross(node: Int, drag: Wire.Drag?) = declare(declaredAcross, node, drag)

	private fun declare(drags: SparseArray<Wire.Drag>, node: Int, drag: Wire.Drag?) {
		if (drag == null) drags.remove(node) else drags.put(node, drag)
		for (index in held.indices.reversed()) redeclare(held[index], drags, node, drag)
		for (scroll in scrolls.values) scroll.held?.let { redeclare(it, drags, node, drag) }
	}

	private fun redeclare(held: Held, drags: SparseArray<Wire.Drag>, node: Int, drag: Wire.Drag?) {
		if (held.node != node || held.drags !== drags || !held.holding) return
		if (drag?.value == held.drag.value) held.redeclare(drag) else release(held, 0f)
	}

	/** Forgets [node], which is gone. */
	fun forget(node: Int) {
		declare(node, null)
		declareAcross(node, null)
	}

	/**
	 * Follows [event] of a touch on the host's view, in its coordinates, and returns what [dispatch], which passes it on to
	 * the views in the host's view, returns.
	 */
	inline fun watch(event: MotionEvent, dispatch: () -> Boolean): Boolean {
		follow(event)
		val handled = dispatch()
		lifted = MotionEvent.INVALID_POINTER_ID
		return handled
	}

	private fun follow(event: MotionEvent) {
		velocity.addMovement(event)
		val action = event.actionMasked
		// Content ends the nested scrolls of its touch once the event in which its last finger lifts reaches it. A view
		// that another finger is on has the content see that finger's own touch, which can end while the host's goes on.
		val lifting = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP
		if (lifting) lifted = event.getPointerId(event.actionIndex)
		when (action) {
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
		if (taken) return
		end()
	}

	/** Whether a pinch of [node] can take the touch, which the drag of another node keeps once it took it. */
	fun leaveTouchTo(node: Int) = !taken || takenBy == node

	/** Releases the drags that the finger runs with no fling, and has it start none, as a pinch that takes the touch does. */
	fun stop() {
		while (held.isNotEmpty()) release(held[0], 0f)
		end()
	}

	/** Releases the drags a finger or nested scrolls run with no fling, as the host does before it detaches. */
	fun finish() {
		stop()
		for (scroll in scrolls.values) scroll.held?.takeIf { it.holding }?.let { release(it, 0f) }
		scrolls.clear()
	}

	fun clear() {
		declared.clear()
		declaredAcross.clear()
		held.clear()
		scrolls.clear()
		end()
	}

	private fun down(event: MotionEvent) {
		end()
		host.forEachNodeAt(event.x, event.y) { node, view, x, y ->
			val around = vertical?.let { declared[it.node] }
			if (around != null && around.scrollsContentAt != Wire.ContentScroll.NEVER && scrollsUpAndDown(view)) vertical = null
			val drag = candidate(declared, node, view, x, y) ?: return@forEachNodeAt
			val across = candidate(declaredAcross, node, view, x, y)
			drag.across = across
			across?.across = drag
			for (candidate in listOfNotNull(drag, across)) {
				if (candidate.horizontal) horizontal = candidate else vertical = candidate
			}
		}
		if (horizontal == null && vertical == null) return
		tapping = true
		pointer = event.getPointerId(0)
		downX = event.x
		downY = event.y
	}

	/**
	 * The drag of [node] in [drags] that a finger at ([x], [y]) in the node's [view] may start, or null if it has none that
	 * the finger can move.
	 */
	private fun candidate(drags: SparseArray<Wire.Drag>, node: Int, view: View, x: Float, y: Float): Candidate? {
		val drag = dragOf(drags, node, view) ?: return null
		val horizontal = drag.axis == Wire.Axis.HORIZONTAL
		val size = (if (horizontal) view.width else view.height).toFloat()
		val travel = drag.travel * if (drag.travelUnit == Wire.TravelUnit.DP) density else size
		if (travel == 0f) return null
		val along = if (!horizontal) y else if (host.rtl) size - x else x
		return Candidate(drags, node, view, horizontal, travel, size, along, fromHost(view))
	}

	private fun move(event: MotionEvent) {
		val index = event.findPointerIndex(pointer)
		if (index < 0) return
		val x = event.getX(index)
		val y = event.getY(index)
		for (at in held.indices) held[at].follow(x, y)
		if (taken) return
		val horizontal = horizontal
		val vertical = vertical
		// Slop is measured along each axis in the view of the node that the finger may drag along it, or of the other node
		// if none, as Android's views measure it in their own.
		val dx = along(x - downX, y - downY, (horizontal ?: vertical)?.fromHost, horizontal = true)
		val dy = along(x - downX, y - downY, (vertical ?: horizontal)?.fromHost, horizontal = false)
		if (abs(dx) > slop || abs(dy) > slop) tapping = false
		val node = claimant(horizontal?.node ?: NO_DRAG, vertical?.node ?: NO_DRAG, dx, dy, slop)
		when (node) {
			NO_DRAG -> return
			horizontal?.node -> claim(horizontal, x, y)
			else -> claim(vertical!!, x, y)
		}
	}

	private fun claim(candidate: Candidate, x: Float, y: Float) {
		val drag = dragOf(candidate) ?: return
		takenBy = candidate.node
		host.take()
		// The host's view takes the touch from the views under the finger after this, so a value they press too stays pressed.
		hold(candidate, drag, x, y).press()
		val across = candidate.across ?: return
		dragOf(across)?.let { hold(across, it, x, y).press() }
	}

	/**
	 * Has the finger, at ([x], [y]) in the host's view, run [candidate]'s [drag] from now on, which first puts the value
	 * where the finger is if the drag follows position: as far from where it came down in the node as it has moved since.
	 */
	private fun hold(candidate: Candidate, drag: Wire.Drag, x: Float, y: Float): Held {
		val movement = drag.kind == Wire.DragKind.MOVEMENT
		val (anchorX, anchorY) = if (movement) x to y else downX to downY
		val held = candidate.run { Held(drags, node, drag, horizontal, travel, fromHost, anchorX, anchorY) }
		this.held.add(held)
		held.start = values.hold(drag.value, held)
		held.number = held.start
		if (!movement) {
			held.start = position(candidate.along, candidate.size, candidate.travel, drag.min, drag.max)
			held.follow(x, y)
		}
		return held
	}

	/**
	 * Whether the drag of [node], whose view is [view], takes the nested scrolls of [type] along [axes] of content in the
	 * view: if it lets that content scroll at a bound, which only a vertical drag does, and the touch may not start it.
	 * Only content that scrolls up and down tells the views around it of its scrolls.
	 */
	fun startNested(node: Int, view: View, axes: Int, type: Int): Boolean {
		val drag = dragOf(declared, node, view) ?: return false
		if (drag.scrollsContentAt == Wire.ContentScroll.NEVER) return false
		if ((axes and View.SCROLL_AXIS_VERTICAL) == 0 || vertical != null) return false
		val travel = drag.travel * if (drag.travelUnit == Wire.TravelUnit.DP) density else view.height.toFloat()
		if (travel == 0f) return false
		val scroll = scrolls[view] ?: NestedScroll(node, travel, fromHost(view)).also { scrolls[view] = it }
		scroll.types = scroll.types or (1 shl type)
		return true
	}

	/**
	 * Moves the value of the drag of [view]'s node with [dy] pixels that content in the view is about to scroll, of either
	 * type, as far as it moves toward the bound where the content scrolls, and adds the pixels it takes to [consumed].
	 */
	fun preScrollNested(view: View, dy: Int, consumed: IntArray) = moveNested(view, dy, consumed, true)

	/**
	 * Moves the value of the drag of [view]'s node with [dy] pixels that content in the view did not scroll, of either
	 * type, and adds the pixels it takes to [consumed], if the content asks.
	 */
	fun scrollNested(view: View, dy: Int, consumed: IntArray?) = moveNested(view, dy, consumed, false)

	private fun moveNested(view: View, dy: Int, consumed: IntArray?, first: Boolean) {
		val scroll = scrolls[view] ?: return
		val node = scroll.node
		val drag = dragOf(declared, node, view) ?: return
		val held = scroll.held
		if (dy == 0 || held?.holding == false || this.held.any { it.drag.value == drag.value }) return
		// The content scrolls toward its end as the finger moves up.
		val change = -dy / scroll.travel * (drag.max - drag.min)
		val number = held?.number ?: values.number(drag.value)
		val to = nestedNumber(number, change, drag.min, drag.max, contentBound(drag), first)
		if (to == number) return
		val moving = held ?: Held(declared, node, drag, false, scroll.travel, scroll.fromHost, 0f, 0f).also {
			scroll.held = it
			it.start = values.hold(drag.value, it)
		}
		moving.moveTo(to)
		if (consumed != null) consumed[1] += (dy * (to - number) / change).roundToInt()
	}

	/**
	 * Whether the drag of [view]'s node takes a fling of content in the view, as the content scrolls: it settles its value
	 * instead, at the speed of the finger whose lift starts the fling, if nested scrolls hold the value away from the bound
	 * where the content scrolls.
	 */
	fun preFlingNested(view: View): Boolean {
		val held = scrolls[view]?.held?.takeIf { it.holding } ?: return false
		if (held.number == contentBound(held.drag)) return false
		// Under a scale the content's own speed is not the finger's: a RecyclerView or a NestedScrollView adds how far
		// nested scrolls moved it, in the window's pixels, to touch points in its own.
		release(held, speed(lifted, held.fromHost, horizontal = false))
		return true
	}

	/**
	 * Ends the nested scrolls of [type] of content in [view], and releases the value of its node's drag once none goes on:
	 * at the speed of the finger whose lift ends them in the view, if one does and they hold the value away from the bound
	 * where the content scrolls, as a fling of the content would, and else with no fling.
	 */
	fun stopNested(view: View, type: Int) {
		val scroll = scrolls[view] ?: return
		scroll.types = scroll.types and (1 shl type).inv()
		if (scroll.types != 0) return
		scrolls.remove(view)
		val held = scroll.held?.takeIf { it.holding } ?: return
		val lifting = type == ViewCompat.TYPE_TOUCH && lifted != MotionEvent.INVALID_POINTER_ID &&
			held.number != contentBound(held.drag)
		release(held, if (lifting) speed(lifted, held.fromHost, horizontal = false) else 0f)
	}

	/** The drag that [node] has in [drags], if [view] is still the node's view. */
	private fun dragOf(drags: SparseArray<Wire.Drag>, node: Int, view: View): Wire.Drag? =
		drags[node]?.takeIf { host.isViewOf(node, view) }

	/** The drag that [candidate] is of, if its node still declares one. */
	private fun dragOf(candidate: Candidate): Wire.Drag? = dragOf(candidate.drags, candidate.node, candidate.view)

	private fun contentBound(drag: Wire.Drag) = if (drag.scrollsContentAt == Wire.ContentScroll.END) drag.max else drag.min

	/**
	 * Releases the drags that the finger runs as [event] lifts it, if it [lifted] and the touch was not cancelled, with the
	 * speed it left at for a drag that follows movement. A lift that is a tap sets the value of each drag that follows
	 * position.
	 */
	private fun up(event: MotionEvent, lifted: Boolean) {
		while (held.isNotEmpty()) {
			val first = held[0]
			val movement = first.drag.kind == Wire.DragKind.MOVEMENT
			release(first, if (lifted && movement) speed(pointer, first.fromHost, first.horizontal) else 0f)
		}
		if (lifted && tapping) {
			val index = event.findPointerIndex(pointer)
			val x = event.getX(index)
			val y = event.getY(index)
			horizontal?.let { tap(it, x, y) }
			vertical?.let { tap(it, x, y) }
		}
		end()
	}

	/**
	 * How fast [pointer] moves, or moved as it lifted, along the horizontal axis or the vertical one of the view that
	 * [fromHost] maps the host's view into, or of the host's view if it is null, in pixels a second.
	 */
	private fun speed(pointer: Int, fromHost: Matrix?, horizontal: Boolean): Float {
		velocity.computeCurrentVelocity(1000)
		val speed = along(velocity.getXVelocity(pointer), velocity.getYVelocity(pointer), fromHost, horizontal)
		// Capped in the node's view, as Android's views cap a fling in their own.
		return speed.coerceIn(-maxFling, maxFling)
	}

	/**
	 * Of ([x], [y]), a movement or a speed in the host's view, the part along the horizontal axis or the vertical one of
	 * the view that [fromHost] maps the host's view into, or of the host's view if it is null. The horizontal axis goes the
	 * way the app is shown.
	 */
	private fun along(x: Float, y: Float, fromHost: Matrix?, horizontal: Boolean): Float {
		val moved = toNode(x, y, fromHost)
		return if (!horizontal) moved[1] else if (host.rtl) -moved[0] else moved[0]
	}

	/**
	 * ([x], [y]), a movement or a speed in the host's view, in the view that [fromHost] maps the host's view into, or in
	 * the host's view if it is null, in [vector], which the next call overwrites.
	 */
	private fun toNode(x: Float, y: Float, fromHost: Matrix?): FloatArray {
		vector[0] = x
		vector[1] = y
		fromHost?.mapVectors(vector)
		return vector
	}

	/** Puts the value of [candidate]'s drag, if it follows position, where a tap lifted at ([x], [y]) in the host's view. */
	private fun tap(candidate: Candidate, x: Float, y: Float) {
		val drag = dragOf(candidate) ?: return
		if (drag.kind != Wire.DragKind.MOVEMENT) release(hold(candidate, drag, x, y), 0f)
	}

	/** Settles the value that [held] moves, which the finger left at [speed] pixels a second along its axis. */
	private fun release(held: Held, speed: Float) {
		held.stop()
		this.held.remove(held)
		val drag = held.drag
		val velocity = valueVelocity(speed, held.travel, drag.min, drag.max, held.number)
		val flung = abs(speed) >= (drag.velocityThreshold?.let { it * density } ?: minFling)
		val threshold = drag.positionalThreshold?.let { valueDistance(it * density, held.travel, drag.min, drag.max) }
		val snap = snapPoint(drag.snapPoints, held.number, velocity, flung, threshold)
		val coast = drag.coast
		if (snap == NO_SNAP && coast != null) return values.coast(drag.value, velocity, coast, drag.min, drag.max)
		val target = if (snap == NO_SNAP) held.number else drag.snapPoints[snap]
		values.release(drag.value, snap, target, velocity, drag.settle)
	}

	private fun end() {
		pointer = MotionEvent.INVALID_POINTER_ID
		horizontal = null
		vertical = null
		tapping = false
		takenBy = NO_DRAG
	}

	/**
	 * The drag of [node] in [drags] that a touch may start, along the horizontal axis or the vertical one of the node's
	 * [view], whose finger moves [travel] pixels in the view to take its value across its bounds, and whose view is [size]
	 * pixels long along the axis, which the finger came down on [along] pixels from its top edge or the edge it starts at,
	 * and which [fromHost] maps the host's view into.
	 */
	private class Candidate(
		val drags: SparseArray<Wire.Drag>,
		val node: Int,
		val view: View,
		val horizontal: Boolean,
		val travel: Float,
		val size: Float,
		val along: Float,
		val fromHost: Matrix?,
	) {
		/** The drag that the touch starts together with this one, if the node declares both. */
		var across: Candidate? = null
	}

	/**
	 * The nested scrolls of content in the view of [node] that its drag takes, which move its value across its bounds as
	 * the content scrolls [travel] pixels, and the view that [fromHost] maps the host's view into.
	 */
	private class NestedScroll(val node: Int, val travel: Float, val fromHost: Matrix?) {
		/** The types of the scrolls that go on, a bit for each, as a list's fling follows its touch. */
		var types = 0

		/** The drag that the scrolls run, from when they first move the value. */
		var held: Held? = null
	}

	/**
	 * The [drag] of [node] in [drags] that the finger runs, or nested scrolls do, along the horizontal axis or the vertical
	 * one, which moves its value across its bounds as the finger moves [travel] pixels in the node's view, which [fromHost]
	 * maps the host's view into, from ([anchorX], [anchorY]) in the host's view.
	 */
	private inner class Held(
		val drags: SparseArray<Wire.Drag>,
		val node: Int,
		var drag: Wire.Drag,
		val horizontal: Boolean,
		val travel: Float,
		val fromHost: Matrix?,
		private val anchorX: Float,
		private val anchorY: Float,
	) : DrivenValues.Holder {
		/** Where the value was when the finger took it. */
		var start = 0f

		/** Where the finger has moved the value. */
		var number = 0f

		/** Whether the drag still moves the value, until it is released or another writer takes the value over. */
		var holding = true
			private set

		/**
		 * The values that the drag presses while it holds its value, from when the finger took the touch: none for a tap
		 * or nested scrolls.
		 */
		private var pressed: IntArray? = null

		fun press() {
			pressed = drag.presses.also { values.press(it, true) }
		}

		/** Moves and presses as [drag], of the same value, says from here on. */
		fun redeclare(drag: Wire.Drag) {
			this.drag = drag
			val pressed = pressed ?: return
			// Pressing before releasing leaves a value that the drag still presses where it is going.
			values.press(drag.presses, true)
			values.press(pressed, false)
			this.pressed = drag.presses
		}

		/** Stops moving the value, and pressing what the drag presses. */
		fun stop() {
			holding = false
			pressed?.let { values.press(it, false) }
			pressed = null
		}

		/** Moves the value as far as the finger, now at ([x], [y]) in the host's view, has moved. */
		fun follow(x: Float, y: Float) {
			val drag = drag
			val moved = along(x - anchorX, y - anchorY, fromHost, horizontal)
			val number = (start + moved / travel * (drag.max - drag.min)).coerceIn(drag.min, drag.max)
			val step = if (drag.kind == Wire.DragKind.STEPS) snapPoint(drag.snapPoints, number, 0f, false, null) else NO_SNAP
			moveTo(if (step == NO_SNAP) number else drag.snapPoints[step])
		}

		fun moveTo(number: Float) {
			this.number = number
			values.drag(drag.value, number)
		}

		override fun lost() {
			stop()
			held.remove(this)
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
 * Where a value at [number] from [min] to [max] moves to as content in its drag's node scrolls by as much as would move
 * it [change], while the content scrolls at [bound], one of the two. Before the content scrolls, which is [first], it
 * moves only toward [bound], up to it. After the content, it moves with what the content did not take, either way,
 * within its bounds.
 */
internal fun nestedNumber(number: Float, change: Float, min: Float, max: Float, bound: Float, first: Boolean): Float =
	if (first && (bound - number) * change <= 0) number else (number + change).coerceIn(min, max)

/**
 * What maps a movement or a speed in the host's view into [view]'s, through the matrices of the views from [view] up to
 * the host's view, as Android maps where a touch is into a view: null if together they leave every point where it is,
 * and if one is scaled to nothing, which no touch reaches.
 */
private fun fromHost(view: View): Matrix? {
	val toHost = Matrix()
	var at = view
	while (at !is GpuiView) {
		toHost.postConcat(at.matrix)
		at = at.parent as View
	}
	if (toHost.isIdentity) return null
	return Matrix().takeIf { toHost.invert(it) }
}

/**
 * Whether [view] scrolls content up and down and tells the views around it of each scroll: a list that is not
 * horizontal whether or not its rows fill it, as it does then too, and a vertical scroll container whose content is
 * taller than it.
 */
private fun scrollsUpAndDown(view: View) =
	view is ListView && !view.horizontal ||
		view is ScrollYView && (view.canScrollVertically(1) || view.canScrollVertically(-1))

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
 * How far a value from [min] to [max] moves while the finger moves [distance] pixels, either way, along a [travel] of
 * pixels that takes it across its bounds.
 */
internal fun valueDistance(distance: Float, travel: Float, min: Float, max: Float): Float = distance / abs(travel) * (max - min)

/**
 * The index in [snapPoints], which ascend, of the one that a value released at [number], moving [velocity] a second,
 * settles on, as Compose's anchored drags choose it: if it was [flung], the first beyond the number the way it moves, or
 * the last that way if none is; at rest, the nearest; and otherwise, of the last at or below the number and the first at
 * or above it, the one ahead if the number is [threshold] or further past the one behind, or half the way between the
 * two if [threshold] is null, and else the one behind. The one there is if the number has snap points on one side of it
 * only, and [NO_SNAP] if there are none.
 *
 * Two ties differ from Compose's. At rest, of two as near, it is the lower, where Compose's is the one declared last. A
 * value flung from on a snap point goes on to the next, where Compose's stays: a finger that moves back from past a bound
 * moves Compose's value off it at once, and holds this one at the bound until the finger is back there.
 */
internal fun snapPoint(snapPoints: FloatArray, number: Float, velocity: Float, flung: Boolean, threshold: Float?): Int {
	if (snapPoints.isEmpty()) return NO_SNAP
	if (flung && velocity > 0) return snapPoints.indexOfFirst { it > number }.takeIf { it >= 0 } ?: snapPoints.lastIndex
	if (flung && velocity < 0) return snapPoints.indexOfLast { it < number }.takeIf { it >= 0 } ?: 0
	val below = snapPoints.indexOfLast { it <= number }
	val above = snapPoints.indexOfFirst { it >= number }
	if (below < 0) return above
	if (above < 0) return below
	if (velocity == 0f) return if (number - snapPoints[below] <= snapPoints[above] - number) below else above
	val behind = if (velocity > 0) below else above
	val ahead = if (velocity > 0) above else below
	val past = abs(number - snapPoints[behind])
	return if (past >= (threshold ?: ((snapPoints[above] - snapPoints[below]) / 2))) ahead else behind
}
