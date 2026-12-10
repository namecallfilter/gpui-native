package io.github.namecallfilter.gpui

import android.util.SparseArray
import android.view.Choreographer
import android.view.animation.AnimationUtils

/**
 * Moves each prop that a node has a transition for to each new value it is given, a frame at a time, on the host's own
 * frames, so the app has no part in it. A prop's value is one or more channels, numbers that each move on their own,
 * which [Host] reads from the node's view and shows on it.
 */
internal class Transitions(private val host: Host) : Choreographer.FrameCallback {
	interface Host {
		/** Reads into [into] the channels of [prop] that the view of [node] shows now. */
		fun shown(node: Int, prop: Int, into: FloatArray)

		/** Has the view of [node] show [value], the channels of [prop]. */
		fun show(node: Int, prop: Int, value: FloatArray)

		/** Tells that the last of the props of [node] that were moving has got where it was going. */
		fun settled(node: Int)
	}

	/** Each node's transitions, by node. */
	private val given = SparseArray<List<Wire.Transition>>()

	private val motions = ArrayList<Moving>()

	private var posted = false

	/** The nodes a prop of which got where it was going in this frame. */
	private val arrived = ArrayList<Int>()

	fun set(node: Int, transitions: List<Wire.Transition>) {
		if (transitions.isEmpty()) given.remove(node) else given.put(node, transitions)
	}

	/**
	 * Starts moving [prop] of [node] to [target] from where it is now, keeping its speed, and returns whether it does.
	 * Only a prop with a transition moves, and only while the system's settings let animations run. A prop that does
	 * not move stops moving, and the caller shows [target] at once.
	 */
	fun move(node: Int, prop: Int, target: FloatArray): Boolean {
		val timing = timing(node, prop)
		var moving = motions.firstOrNull { it.node == node && it.prop == prop }
		if (timing == null || !Motion.moves(timing)) {
			if (moving != null) motions.remove(moving)
			return false
		}
		val now = AnimationUtils.currentAnimationTimeMillis()
		if (moving == null) {
			val precision = if (prop == Wire.PropId.ROTATION) 0.01f else 0.001f
			moving = Moving(node, prop, Motion(target.size, precision))
			host.shown(node, prop, moving.motion.value)
			motions.add(moving)
		} else {
			moving.motion.advance(now)
		}
		moving.motion.start(timing, target, now)
		if (!posted) {
			posted = true
			Choreographer.getInstance().postFrameCallback(this)
		}
		return true
	}

	/** Whether [move] would move [prop] of [node]. */
	fun moves(node: Int, prop: Int): Boolean {
		val timing = timing(node, prop)
		return timing != null && Motion.moves(timing)
	}

	private fun timing(node: Int, prop: Int): Wire.Timing? = given[node]?.firstOrNull { it.prop == prop }?.timing

	/** Reads into [into] the channels that [prop] of [node] is moving to, and returns whether it is moving. */
	fun target(node: Int, prop: Int, into: FloatArray): Boolean {
		val moving = motions.firstOrNull { it.node == node && it.prop == prop } ?: return false
		moving.motion.target.copyInto(into)
		return true
	}

	/** Whether a prop of [node] is moving. */
	fun isMoving(node: Int): Boolean = motions.any { it.node == node }

	/** Whether [prop] of [node] is moving, which it is not as it is shown where it was going. */
	fun isMoving(node: Int, prop: Int): Boolean = motions.any { it.node == node && it.prop == prop }

	/**
	 * Has [to], which has none, take the transitions of [node] and the motions of its props that [keeps] accepts, and
	 * [node] keep none. The other props of [node] stop moving.
	 */
	fun rename(node: Int, to: Int, keeps: (prop: Int) -> Boolean) {
		given[node]?.let { given.put(to, it) }
		given.remove(node)
		motions.removeAll { it.node == node && !keeps(it.prop) }
		for (moving in motions) if (moving.node == node) moving.node = to
	}

	/** Stops moving [prop] of [node], where it is. */
	fun stop(node: Int, prop: Int) {
		motions.removeAll { it.node == node && it.prop == prop }
	}

	/** Forgets [node], which is gone, and its id free for another. */
	fun forget(node: Int) {
		given.remove(node)
		motions.removeAll { it.node == node }
	}

	fun clear() {
		given.clear()
		motions.clear()
		if (posted) {
			Choreographer.getInstance().removeFrameCallback(this)
			posted = false
		}
	}

	override fun doFrame(frameTimeNanos: Long) {
		posted = false
		// Not `frameTimeNanos`: a batch that moves a prop is applied in the same frame and times it by this clock, which
		// can be a frame ahead of it.
		val now = AnimationUtils.currentAnimationTimeMillis()
		// Showing a value starts and stops no motion, so the list stays as it is while this goes through it.
		val each = motions.iterator()
		while (each.hasNext()) {
			val moving = each.next()
			val motion = moving.motion
			motion.advance(now)
			if (motion.done) {
				each.remove()
				if (moving.node !in arrived) arrived.add(moving.node)
			}
			host.show(moving.node, moving.prop, motion.value)
		}
		for (node in arrived) if (!isMoving(node)) host.settled(node)
		arrived.clear()
		if (motions.isNotEmpty()) {
			posted = true
			Choreographer.getInstance().postFrameCallback(this)
		}
	}
}

/** [motion] moving [prop] of [node]. */
private class Moving(var node: Int, val prop: Int, val motion: Motion)
