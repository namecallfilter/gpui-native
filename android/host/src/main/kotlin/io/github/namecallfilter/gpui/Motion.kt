package io.github.namecallfilter.gpui

import android.animation.TimeInterpolator
import android.view.animation.PathInterpolator
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Channels, numbers that each move on their own, on their way to a target with a timing, or coasting on from how fast they
 * move. A spring's channels come to rest within [precision] of their target and slower than ten of them a second, and a
 * coast's within [precision] of where it ends. Its caller writes where the channels start into [value] before the first
 * [start] or [coast], and how fast they move then into [velocity] if they do.
 *
 * [durationScale] gives Android's animator duration scale: time passes for the motion at the real rate divided by it, and
 * it is 0 while the system's settings turn animations off. [easingOf] gives a tween's easing.
 */
internal class Motion(
	channels: Int,
	private val precision: Float,
	private val durationScale: () -> Float = DurationScale::current,
	private val easingOf: (Wire.Timing) -> TimeInterpolator = ::pathEasing,
) {
	/** Each channel as it is shown now. */
	val value = FloatArray(channels)

	/** How fast each channel moves now, per second. */
	val velocity = FloatArray(channels)

	/** Where each channel started from, and how fast it moved then. */
	private val from = FloatArray(channels)
	private val fromVelocity = FloatArray(channels)

	val target = FloatArray(channels)

	/** The time that the motion last moved to, and how long it had run by then as the scale has time pass, in ms. */
	private var time = 0L
	private var elapsed = 0.0

	private lateinit var timing: Wire.Timing
	private var easing: TimeInterpolator? = null

	/** How fast a coast slows, the rate of its exponential decay per second, which is below 0, or null for a timing. */
	private var decay: Float? = null

	var done = false
		private set

	/** Moves from where this is now, at the time [now] in milliseconds, to [target] with [timing]. */
	fun start(timing: Wire.Timing, target: FloatArray, now: Long) {
		value.copyInto(from)
		velocity.copyInto(fromVelocity)
		target.copyInto(this.target)
		time = now
		elapsed = 0.0
		this.timing = timing
		easing = if (timing.kind == Wire.TimingKind.TWEEN) easingOf(timing) else null
		decay = null
		done = false
	}

	/**
	 * Coasts on from where this is now, at the time [now] in milliseconds, and how fast it moves, slowing as Android's
	 * `FlingAnimation` does with [friction], until each channel comes to rest or to [min] or [max], where it stops. Its
	 * [target] is where it stops.
	 */
	fun coast(friction: Float, min: Float, max: Float, now: Long) {
		value.copyInto(from)
		velocity.copyInto(fromVelocity)
		val decay = friction * FLING_FRICTION
		for (channel in value.indices) target[channel] = (from[channel] - fromVelocity[channel] / decay).coerceIn(min, max)
		time = now
		elapsed = 0.0
		easing = null
		this.decay = decay
		done = false
	}

	/**
	 * Moves to where this is at the time [now], in milliseconds, with the time since it last moved passing at the real
	 * rate divided by the duration scale now, or to its target while the scale is 0.
	 */
	fun advance(now: Long) {
		val scale = durationScale()
		if (scale == 0f) return finish()
		if (now > time) {
			elapsed += (now - time) / scale.toDouble()
			time = now
		}
		val seconds = (elapsed / 1000).toFloat()
		val easing = easing
		val decay = decay
		when {
			decay != null -> coast(decay, seconds)
			easing != null -> tween(easing, seconds)
			else -> spring(seconds)
		}
	}

	fun finish() {
		target.copyInto(value)
		velocity.fill(0f)
		done = true
	}

	private fun tween(easing: TimeInterpolator, seconds: Float) {
		val duration = timing.duration / 1000f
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
	 * A coast that started [from] at [fromVelocity], [seconds] ago, with its speed falling as e to the power of [decay]
	 * times the time, as Android's `FlingAnimation` has it. A channel rests where it is within [precision] of its target,
	 * the end of the coast or the bound it comes to first.
	 */
	private fun coast(decay: Float, seconds: Float) {
		val falloff = exp(decay * seconds)
		var resting = true
		for (channel in value.indices) {
			val start = fromVelocity[channel]
			val x = from[channel] + start / decay * (falloff - 1)
			if ((target[channel] - x) * sign(start) < precision) {
				value[channel] = target[channel]
				velocity[channel] = 0f
			} else {
				value[channel] = x
				velocity[channel] = start * falloff
				resting = false
			}
		}
		if (resting) finish()
	}

	/** A damped spring of mass 1 that started [from] its target at [fromVelocity], [seconds] ago, solved exactly. */
	private fun spring(seconds: Float) {
		val t = seconds.toDouble()
		val omega = sqrt(timing.stiffness.toDouble())
		val zeta = timing.dampingRatio.toDouble()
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

	companion object {
		/** How fast a coast with a friction of 1 slows: Android's `FlingAnimation` and Compose's `exponentialDecay`. */
		private const val FLING_FRICTION = -4.2f

		/** The part of a tween's duration over which its speed is measured. */
		private const val SLOPE_STEP = 0.001f

		/** How near 1 a damping ratio is taken as 1, where the formulas for the other two kinds divide by nearly 0. */
		private const val CRITICAL = 0.001

		/**
		 * Whether [timing] moves anything now. A tween that takes no time does not, and no timing does while the duration
		 * scale that [durationScale] gives is 0.
		 */
		fun moves(timing: Wire.Timing, durationScale: () -> Float = DurationScale::current): Boolean =
			!(timing.kind == Wire.TimingKind.TWEEN && timing.duration <= 0f) && durationScale() != 0f
	}
}

/** The easing of the tween [timing]: the cubic Bezier curve from (0, 0) to (1, 1) that its two control points shape. */
private fun pathEasing(timing: Wire.Timing): TimeInterpolator =
	PathInterpolator(timing.x1, timing.y1, timing.x2, timing.y2)
