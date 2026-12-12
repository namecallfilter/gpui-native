package io.github.namecallfilter.gpui

import android.util.SparseArray
import android.view.Choreographer
import android.view.animation.AnimationUtils

internal class Transitions(private val host: Host) : Choreographer.FrameCallback {
	interface Host {
		fun shown(node: Int, prop: Int, into: FloatArray)

		fun show(node: Int, prop: Int, value: FloatArray)

		fun settled(node: Int)
	}

	private val given = SparseArray<List<Wire.Transition>>()
	private val motions = ArrayList<Moving>()
	private var posted = false
	private val arrived = ArrayList<Int>()

	fun set(node: Int, transitions: List<Wire.Transition>) {
		if (transitions.isEmpty()) given.remove(node) else given.put(node, transitions)
	}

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

	fun moves(node: Int, prop: Int): Boolean {
		val timing = timing(node, prop)
		return timing != null && Motion.moves(timing)
	}

	private fun timing(node: Int, prop: Int): Wire.Timing? = given[node]?.firstOrNull { it.prop == prop }?.timing

	fun target(node: Int, prop: Int, into: FloatArray): Boolean {
		val moving = motions.firstOrNull { it.node == node && it.prop == prop } ?: return false
		moving.motion.target.copyInto(into)
		return true
	}

	fun isMoving(node: Int): Boolean = motions.any { it.node == node }

	fun isMoving(node: Int, prop: Int): Boolean = motions.any { it.node == node && it.prop == prop }

	fun rename(node: Int, to: Int, keeps: (prop: Int) -> Boolean) {
		given[node]?.let { given.put(to, it) }
		given.remove(node)
		motions.removeAll { it.node == node && !keeps(it.prop) }
		for (moving in motions) if (moving.node == node) moving.node = to
	}

	fun stop(node: Int, prop: Int) {
		motions.removeAll { it.node == node && it.prop == prop }
	}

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
		// Use AnimationUtils clock rather than frameTimeNanos so transitions started during the same frame share one monotonic clock.
		val now = AnimationUtils.currentAnimationTimeMillis()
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

private class Moving(var node: Int, val prop: Int, val motion: Motion)
