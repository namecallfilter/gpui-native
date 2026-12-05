package io.github.namecallfilter.gpui

import kotlin.math.max

/**
 * The layout props of a node that a transition can move, each a length in a unit as the wire tags one: what the node's
 * view shows of each, and what the layout has, which a batch gives it before the host hears of it.
 */
internal class LayoutLengths {
	private val tags = IntArray(COUNT) { if (it < PADDING) Wire.LengthTag.AUTO else Wire.LengthTag.DP }
	private val lengths = FloatArray(COUNT)
	private val laidOutTags = tags.copyOf()
	private val laidOutLengths = FloatArray(COUNT)

	/** The unit of [prop] that the view shows. */
	fun tag(prop: Int): Int = tags[index(prop)]

	/** The length of [prop] that the view shows. */
	fun length(prop: Int): Float = lengths[index(prop)]

	/** Records that a batch has given the layout [length] of [prop] in the unit [tag]. */
	fun laidOut(prop: Int, tag: Int, length: Float) {
		val index = index(prop)
		laidOutTags[index] = tag
		laidOutLengths[index] = length
	}

	/**
	 * Has the view show [length] of [prop] in the unit [tag]. A spring that overshoots does not take a size, a padding or
	 * a gap below 0.
	 */
	fun show(prop: Int, tag: Int, length: Float) {
		val index = index(prop)
		tags[index] = tag
		lengths[index] = if (index in MARGIN until GAP) length else max(length, 0f)
	}

	/** Gives the layout of [node] what its view shows of [prop], if the layout has another length, and returns whether it did. */
	fun layOut(node: Int, prop: Int): Boolean {
		val index = index(prop)
		if (laidOutTags[index] == tags[index] && laidOutLengths[index] == lengths[index]) return false
		laidOutTags[index] = tags[index]
		laidOutLengths[index] = lengths[index]
		Bridge.nativeShowLayout(node, prop, tags[index], lengths[index])
		return true
	}

	companion object {
		/** Where in the arrays the width, the height, the padding, the margin and the gaps are. */
		private const val PADDING = 2
		private const val MARGIN = 6
		private const val GAP = 10
		private const val COUNT = 12

		/** Whether [prop] is a layout prop that a transition can move. */
		fun has(prop: Int): Boolean =
			prop in Wire.PropId.WIDTH..Wire.PropId.PADDING_LEFT || prop in Wire.PropId.MARGIN_TOP..Wire.PropId.ROW_GAP

		/** The unit of [prop] on a new node. */
		fun defaultTag(prop: Int): Int = if (index(prop) < PADDING) Wire.LengthTag.AUTO else Wire.LengthTag.DP

		/** Whether [length] in the unit [tag] is the value of [prop] on a new node. */
		fun isDefault(prop: Int, tag: Int, length: Float): Boolean = tag == defaultTag(prop) && length == 0f

		private fun index(prop: Int): Int = when (prop) {
			in Wire.PropId.WIDTH..Wire.PropId.PADDING_LEFT -> prop - Wire.PropId.WIDTH
			in Wire.PropId.MARGIN_TOP..Wire.PropId.ROW_GAP -> prop - Wire.PropId.MARGIN_TOP + MARGIN
			else -> throw IllegalArgumentException("no transition moves the layout prop $prop")
		}
	}
}
