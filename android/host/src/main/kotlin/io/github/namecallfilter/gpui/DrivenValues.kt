package io.github.namecallfilter.gpui

import android.util.SparseArray
import android.view.Choreographer
import android.view.animation.AnimationUtils
import java.nio.ByteBuffer

/**
 * The driven values that the app has given this host, and the props of nodes that follow them. A prop that follows a
 * value is drawn from the value's number each time the number changes, with no transition.
 *
 * A frame is asked for only while a looping value runs or the app is to be told of a number: a looping value runs on
 * each frame while the Activity is started and a node bound to it is shown, and the app is told of the numbers the
 * host moves a value to while it observes the value.
 */
internal class DrivenValues(private val host: Host) : Choreographer.FrameCallback {
	interface Host {
		/** Has the view of [node] show [value], the channels of [prop], as [Transitions.Host.show] does. */
		fun show(node: Int, prop: Int, value: FloatArray)

		/** Has the view of [node] hidden or not, as the prop Hidden does. */
		fun hide(node: Int, hidden: Boolean)

		/** Measures the translation [prop] of [node] in the unit [tag] from here on. */
		fun translateIn(node: Int, prop: Int, tag: Int)

		/** Whether the view of [node] and each view it is in are visible. */
		fun isShown(node: Int): Boolean

		/** Whether each view that the view of [node] is in is visible. */
		fun isInShown(node: Int): Boolean

		/** Tells the app that the host moved [value] to [number]. */
		fun report(value: Int, number: Float)
	}

	/** Whether the Activity is started. Looping values stand still while it is stopped. */
	var started = true
		set(started) {
			field = started
			// No frame may come while the Activity is stopped, so the loops stand still from now on.
			if (!started) for (index in 0 until values.size()) values.valueAt(index).loop?.stand()
			wake()
		}

	private var posted = false

	/** Each value, by its id. */
	private val values = SparseArray<Value>()

	/** The props of each node that follow a value, by node. */
	private val bound = SparseArray<ArrayList<Binding>>()

	/** Creates [value] at the number and from the source that [buffer] has next. */
	fun create(value: Int, buffer: ByteBuffer) {
		val told = buffer.getFloat()
		val loop = if (buffer.get().toInt() == Wire.ValueSourceKind.LOOPING) {
			Loop(buffer.getFloat(), buffer.get().toInt())
		} else {
			null
		}
		// A looping value starts at 0, whatever number the app has for it.
		values.put(value, Value(if (loop == null) told else 0f, told, loop))
	}

	/** Forgets [value], which no prop follows any more. */
	fun delete(value: Int) {
		values.remove(value)
	}

	/** Moves [value] to [number], which the app set it to. */
	fun set(value: Int, number: Float) {
		val moved = values[value]!!
		moved.told = number
		move(moved, number)
	}

	/** Has the app told, or not, of the numbers the host moves [value] to. */
	fun observe(value: Int, observed: Boolean) {
		values[value]!!.observed = observed
	}

	/** Has [prop] of [node] follow the value that [buffer] names next, as the mapping after it says, from now on. */
	fun bind(node: Int, prop: Int, buffer: ByteBuffer) {
		unbind(node, prop)
		val value = values[buffer.getInt()]!!
		val binding = if (prop == Wire.PropId.HIDDEN) {
			HiddenAt(node, value, buffer.getFloat())
		} else {
			readStops(node, prop, value, buffer)
		}
		value.bindings.add(binding)
		val bindings = bound[node] ?: ArrayList<Binding>(1).also { bound.put(node, it) }
		bindings.add(binding)
		binding.show(value.number)
	}

	/** Has [prop] of [node] follow no value, if it follows one. */
	fun unbind(node: Int, prop: Int) {
		val bindings = bound[node] ?: return
		val index = bindings.indexOfFirst { it.prop == prop }
		if (index < 0) return
		val binding = bindings.removeAt(index)
		binding.value.bindings.remove(binding)
		if (bindings.isEmpty()) bound.remove(node)
	}

	/** Forgets [node], which is gone, and its id free for another. */
	fun forget(node: Int) {
		val bindings = bound[node] ?: return
		for (binding in bindings) binding.value.bindings.remove(binding)
		bound.remove(node)
	}

	fun clear() {
		values.clear()
		bound.clear()
		Choreographer.getInstance().removeFrameCallback(this)
		posted = false
	}

	/** Asks for a frame if a looping value is to run in it or the app is to be told of a number. */
	fun wake() {
		if (posted) return
		for (index in 0 until values.size()) {
			val value = values.valueAt(index)
			if (runs(value) || value.untold()) {
				post()
				return
			}
		}
	}

	override fun doFrame(frameTimeNanos: Long) {
		posted = false
		val now = AnimationUtils.currentAnimationTimeMillis()
		var running = false
		for (index in 0 until values.size()) {
			val value = values.valueAt(index)
			val loop = value.loop
			if (loop != null) {
				if (runs(value)) {
					move(value, loop.run(now))
					running = true
				} else {
					loop.stand()
				}
			}
			if (value.untold()) {
				value.told = value.number
				host.report(values.keyAt(index), value.number)
			}
		}
		if (running) post()
	}

	private fun post() {
		posted = true
		Choreographer.getInstance().postFrameCallback(this)
	}

	private fun runs(value: Value) = value.loop != null && started && value.bindings.any { it.isShown() }

	/** Moves [value] to [number], and draws each prop that follows it there. */
	private fun move(value: Value, number: Float) {
		value.number = number
		for (binding in value.bindings) binding.show(number)
	}

	/** A value at [number], which the app has as [told], and which [loop] runs if it is looping. */
	private class Value(var number: Float, var told: Float, val loop: Loop?) {
		/** The props that follow this value. */
		val bindings = ArrayList<Binding>(1)

		/** Whether the app observes the value, so that it is told of each number the host moves the value to. */
		var observed = false

		/** Whether the app observes the value and has another number for it. */
		fun untold() = observed && number != told
	}

	/** Runs a value from 0 to 1 over [period] milliseconds, and on as [repeat] says. */
	private class Loop(private val period: Float, private val repeat: Int) {
		/** How long the loop has run, in milliseconds. */
		private var elapsed = 0L

		/** The time of the last frame the loop ran in, or null if it stood still in that frame. */
		private var ranAt: Long? = null

		/** Runs the loop to the frame at [now], and returns its number there. */
		fun run(now: Long): Float {
			ranAt?.let { elapsed += now - it }
			ranAt = now
			val periods = elapsed / period.toDouble()
			val number = if (repeat == Wire.Repeat.REVERSE) {
				val turn = periods % 2.0
				if (turn <= 1.0) turn else 2.0 - turn
			} else {
				periods % 1.0
			}
			return number.toFloat()
		}

		/** Has the loop stand still in this frame. */
		fun stand() {
			ranAt = null
		}
	}

	private abstract inner class Binding(val node: Int, val prop: Int, val value: Value) {
		/** Draws the prop as it is with the value at [number]. */
		abstract fun show(number: Float)

		/** Whether the node is shown, so that a looping value it follows runs. */
		open fun isShown() = host.isShown(node)
	}

	private inner class HiddenAt(node: Int, value: Value, private val at: Float) :
		Binding(node, Wire.PropId.HIDDEN, value) {
		override fun show(number: Float) = host.hide(node, number == at)

		// The value hides the node, so the node counts as shown while what it is in is: a looping value that hid it
		// would otherwise stand still at the number that hides it.
		override fun isShown() = host.isInShown(node)
	}

	/**
	 * Stops that give the prop's channels at numbers of the value, [inputs] in ascending order, and [outputs] the
	 * channels at each one after another. Between two stops each channel is on the line between them, and outside them
	 * it is at the nearer one.
	 */
	private inner class Stops(
		node: Int,
		prop: Int,
		value: Value,
		private val inputs: FloatArray,
		private val outputs: FloatArray,
	) : Binding(node, prop, value) {
		/** The channels as they are drawn. */
		private val shown = FloatArray(outputs.size / inputs.size)

		override fun show(number: Float) {
			val channels = shown.size
			val after = inputs.indexOfFirst { it > number }
			when (after) {
				0 -> outputs.copyInto(shown, 0, 0, channels)
				-1 -> outputs.copyInto(shown, 0, outputs.size - channels, outputs.size)
				else -> {
					val before = after - 1
					val fraction = (number - inputs[before]) / (inputs[after] - inputs[before])
					for (channel in 0 until channels) {
						val from = outputs[before * channels + channel]
						val to = outputs[after * channels + channel]
						shown[channel] = from + (to - from) * fraction
					}
				}
			}
			host.show(node, prop, shown)
		}
	}

	/** Reads the stops of [prop] of [node] from [buffer], where the value's channels at each are in the prop's own encoding. */
	private fun readStops(node: Int, prop: Int, value: Value, buffer: ByteBuffer): Stops {
		val count = buffer.getInt()
		val channels = if (prop == Wire.PropId.BACKGROUND || prop == Wire.PropId.BORDER_COLOR) 4 else 1
		val inputs = FloatArray(count)
		val outputs = FloatArray(count * channels)
		// A translation's stops are in one unit, apart from those at 0, which is the same in either.
		var tag = Wire.LengthTag.DP
		val stop = FloatArray(channels)
		for (index in 0 until count) {
			inputs[index] = buffer.getFloat()
			when (prop) {
				Wire.PropId.BACKGROUND, Wire.PropId.BORDER_COLOR -> channels(argb(buffer.getInt()), stop)
				Wire.PropId.TRANSLATE_X, Wire.PropId.TRANSLATE_Y -> {
					val unit = buffer.get().toInt()
					stop[0] = buffer.getFloat()
					if (stop[0] != 0f) tag = unit
				}
				else -> stop[0] = buffer.getFloat()
			}
			stop.copyInto(outputs, index * channels)
		}
		if (prop == Wire.PropId.TRANSLATE_X || prop == Wire.PropId.TRANSLATE_Y) host.translateIn(node, prop, tag)
		return Stops(node, prop, value, inputs, outputs)
	}
}
