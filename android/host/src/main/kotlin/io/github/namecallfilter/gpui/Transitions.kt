package io.github.namecallfilter.gpui

import android.animation.ValueAnimator
import android.util.SparseArray
import android.view.Choreographer
import android.view.animation.AnimationUtils
import android.view.animation.PathInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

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
	}

	/** Each node's transitions, by node. */
	private val given = SparseArray<List<Wire.Transition>>()

	private val moving = ArrayList<Motion>()

	private var posted = false

	fun set(node: Int, transitions: List<Wire.Transition>) {
		if (transitions.isEmpty()) given.remove(node) else given.put(node, transitions)
	}

	/**
	 * Starts moving [prop] of [node] to [target] from where it is now, keeping its speed, and returns whether it does.
	 * Only a prop with a transition moves, and only while the system's settings let animations run. A prop that does
	 * not move stops moving, and the caller shows [target] at once.
	 */
	fun move(node: Int, prop: Int, target: FloatArray): Boolean {
		val transition = given[node]?.firstOrNull { it.prop == prop }
		var motion = moving.firstOrNull { it.node == node && it.prop == prop }
		val instant = transition == null ||
			(transition.kind == Wire.TimingKind.TWEEN && transition.duration <= 0f) ||
			!ValueAnimator.areAnimatorsEnabled()
		if (instant) {
			if (motion != null) moving.remove(motion)
			return false
		}
		val now = AnimationUtils.currentAnimationTimeMillis()
		if (motion == null) {
			motion = Motion(node, prop, target.size)
			host.shown(node, prop, motion.value)
			moving.add(motion)
		} else {
			motion.advance(now)
		}
		motion.start(transition!!, target, now)
		if (!posted) {
			posted = true
			Choreographer.getInstance().postFrameCallback(this)
		}
		return true
	}

	/** Reads into [into] the channels that [prop] of [node] is moving to, and returns whether it is moving. */
	fun target(node: Int, prop: Int, into: FloatArray): Boolean {
		val motion = moving.firstOrNull { it.node == node && it.prop == prop } ?: return false
		motion.target.copyInto(into)
		return true
	}

	/** Stops moving [prop] of [node], where it is. */
	fun stop(node: Int, prop: Int) {
		moving.removeAll { it.node == node && it.prop == prop }
	}

	/** Forgets [node], which is gone, and its id free for another. */
	fun forget(node: Int) {
		given.remove(node)
		moving.removeAll { it.node == node }
	}

	fun clear() {
		given.clear()
		moving.clear()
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
		// Animations that the system's settings turn off while a prop moves end at once.
		val enabled = ValueAnimator.areAnimatorsEnabled()
		// Showing a value starts and stops no motion, so the list stays as it is while this goes through it.
		val motions = moving.iterator()
		while (motions.hasNext()) {
			val motion = motions.next()
			if (enabled) motion.advance(now) else motion.finish()
			host.show(motion.node, motion.prop, motion.value)
			if (motion.done) motions.remove()
		}
		if (moving.isNotEmpty()) {
			posted = true
			Choreographer.getInstance().postFrameCallback(this)
		}
	}
}

/** One prop of one node on its way to its target. */
private class Motion(val node: Int, val prop: Int, channels: Int) {
	/** Each channel as it is shown now. */
	val value = FloatArray(channels)

	/** How fast each channel moves now, per second. */
	private val velocity = FloatArray(channels)

	/** Where each channel started from, at [startTime], and how fast it moved then. */
	private val from = FloatArray(channels)
	private val fromVelocity = FloatArray(channels)

	val target = FloatArray(channels)
	private var startTime = 0L
	private lateinit var transition: Wire.Transition
	private var easing: PathInterpolator? = null

	/** How close to its target, and how slow, each channel of a spring is at rest. */
	private val precision = if (prop == Wire.PropId.ROTATION) 0.01f else 0.001f

	var done = false
		private set

	/** Moves from where this is now, at the time [now] in milliseconds, to [target] with [transition]. */
	fun start(transition: Wire.Transition, target: FloatArray, now: Long) {
		value.copyInto(from)
		velocity.copyInto(fromVelocity)
		target.copyInto(this.target)
		startTime = now
		this.transition = transition
		easing = if (transition.kind == Wire.TimingKind.TWEEN) {
			PathInterpolator(transition.x1, transition.y1, transition.x2, transition.y2)
		} else {
			null
		}
		done = false
	}

	/** Moves to where this is at the time [now], in milliseconds. */
	fun advance(now: Long) {
		val seconds = max(0L, now - startTime) / 1000f
		val easing = easing
		if (easing != null) tween(easing, seconds) else spring(seconds)
	}

	fun finish() {
		target.copyInto(value)
		velocity.fill(0f)
		done = true
	}

	private fun tween(easing: PathInterpolator, seconds: Float) {
		val duration = transition.duration / 1000f
		if (seconds >= duration) return finish()
		val fraction = seconds / duration
		val eased = easing.getInterpolation(fraction)
		val ahead = min(fraction + SLOPE_STEP, 1f)
		// How fast the eased fraction grows, per second.
		val slope = (easing.getInterpolation(ahead) - eased) / (ahead - fraction) / duration
		for (channel in value.indices) {
			val distance = target[channel] - from[channel]
			value[channel] = from[channel] + distance * eased
			velocity[channel] = distance * slope
		}
	}

	/**
	 * A damped spring of mass 1 that started [from] its target at [fromVelocity], [seconds] ago, solved exactly. It
	 * comes to rest once each channel is within [precision] of its target and slower than ten of them a second.
	 */
	private fun spring(seconds: Float) {
		val t = seconds.toDouble()
		val omega = sqrt(transition.stiffness.toDouble())
		val zeta = transition.dampingRatio.toDouble()
		var resting = true
		for (channel in value.indices) {
			val x0 = (from[channel] - target[channel]).toDouble()
			val v0 = fromVelocity[channel].toDouble()
			val x: Double
			val v: Double
			when {
				abs(zeta - 1) < CRITICAL -> {
					val decay = exp(-omega * t)
					val rate = v0 + omega * x0
					x = decay * (x0 + rate * t)
					v = decay * (v0 - omega * rate * t)
				}
				zeta < 1 -> {
					val decayRate = zeta * omega
					val damped = omega * sqrt(1 - zeta * zeta)
					val decay = exp(-decayRate * t)
					val b = (v0 + decayRate * x0) / damped
					val cos = cos(damped * t)
					val sin = sin(damped * t)
					x = decay * (x0 * cos + b * sin)
					v = decay * ((b * damped - decayRate * x0) * cos - (x0 * damped + decayRate * b) * sin)
				}
				else -> {
					val root = sqrt(zeta * zeta - 1)
					val r1 = -omega * (zeta - root)
					val r2 = -omega * (zeta + root)
					val c2 = (v0 - r1 * x0) / (r2 - r1)
					val c1 = x0 - c2
					val e1 = exp(r1 * t)
					val e2 = exp(r2 * t)
					x = c1 * e1 + c2 * e2
					v = c1 * r1 * e1 + c2 * r2 * e2
				}
			}
			value[channel] = target[channel] + x.toFloat()
			velocity[channel] = v.toFloat()
			if (abs(x) >= precision || abs(v) >= precision * 10) resting = false
		}
		if (resting) finish()
	}

	private companion object {
		/** The part of a tween's duration over which its speed is measured. */
		const val SLOPE_STEP = 0.001f

		/** How near 1 a damping ratio is taken as 1, where the formulas for the other two kinds divide by nearly 0. */
		const val CRITICAL = 0.001
	}
}
