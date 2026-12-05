package io.github.namecallfilter.gpui

import android.util.SparseArray
import java.nio.ByteBuffer

/**
 * The driven values that the app has given this host, and the props of nodes that follow them. A prop that follows a
 * value is drawn from the value's number each time the number changes, with no transition.
 */
internal class DrivenValues(private val host: Host) {
	interface Host {
		/** Has the view of [node] show [value], the channels of [prop], as [Transitions.Host.show] does. */
		fun show(node: Int, prop: Int, value: FloatArray)

		/** Has the view of [node] hidden or not, as the prop Hidden does. */
		fun hide(node: Int, hidden: Boolean)

		/** Measures the translation [prop] of [node] in the unit [tag] from here on. */
		fun translateIn(node: Int, prop: Int, tag: Int)
	}

	/** Each value, by its id. */
	private val values = SparseArray<Value>()

	/** The props of each node that follow a value, by node. */
	private val bound = SparseArray<ArrayList<Binding>>()

	fun create(value: Int, number: Float) {
		values.put(value, Value(number))
	}

	/** Forgets [value], which no prop follows any more. */
	fun delete(value: Int) {
		values.remove(value)
	}

	/** Moves [value] to [number], and draws each prop that follows it there. */
	fun set(value: Int, number: Float) {
		val moved = values[value]!!
		moved.number = number
		for (binding in moved.bindings) binding.show(number)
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
	}

	private class Value(var number: Float) {
		/** The props that follow this value. */
		val bindings = ArrayList<Binding>(1)
	}

	private abstract class Binding(val node: Int, val prop: Int, val value: Value) {
		/** Draws the prop as it is with the value at [number]. */
		abstract fun show(number: Float)
	}

	private inner class HiddenAt(node: Int, value: Value, private val at: Float) :
		Binding(node, Wire.PropId.HIDDEN, value) {
		override fun show(number: Float) = host.hide(node, number == at)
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
