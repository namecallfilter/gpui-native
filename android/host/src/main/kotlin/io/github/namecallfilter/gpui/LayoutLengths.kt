package io.github.namecallfilter.gpui

import kotlin.math.max

/**
 * The layout props of a node that a transition can move, each a length in a unit as the wire tags one, and the widths
 * of its border, in dp: what the node's view shows of each, and what the layout has, which a batch gives it before the
 * host hears of it.
 */
internal class LayoutLengths {
	private val tags = IntArray(COUNT) { defaultTagAt(it) }
	private val lengths = FloatArray(COUNT)
	private val laidOutTags = tags.copyOf()

	/** The unit of where each prop goes, which a length of 0 is laid out in. */
	private val targetTags = tags.copyOf()
	private val laidOutLengths = FloatArray(COUNT)

	/**
	 * The widths and heights, a bit for each, that go to auto and that the layout has auto until it gives them the size
	 * they go to, while the view shows each as it was.
	 */
	private var measuringAuto = 0

	/** The unit of [prop] that the view shows. */
	fun tag(prop: Int): Int = tags[index(prop)]

	/** The length of [prop] that the view shows. */
	fun length(prop: Int): Float = lengths[index(prop)]

	/** The unit of where [prop] goes, or of where it is if it is not moving. */
	fun targetTag(prop: Int): Int = targetTags[index(prop)]

	/**
	 * Has [prop] go to [target], a length in the unit [tag], which the view shows it in unless it keeps its own unit, and
	 * returns how it changes unit.
	 */
	fun measureIn(prop: Int, tag: Int, target: Float): UnitChange {
		val index = index(prop)
		val change = unitChange(tags[index], lengths[index], tag, target)
		if (change != UnitChange.KEEP) tags[index] = tag
		targetTags[index] = tag
		measured(prop)
		return change
	}

	/**
	 * Has [prop], a width or a height that the view shows as a length in dp or as 0, go to auto. The layout has it auto
	 * until [measured], to learn the size it goes to, and the view shows the length in dp until then and as it moves there.
	 */
	fun measureAuto(prop: Int) {
		val index = index(prop)
		tags[index] = Wire.LengthTag.DP
		targetTags[index] = Wire.LengthTag.AUTO
		measuringAuto = measuringAuto or (1 shl index)
	}

	/** Whether the layout has [prop] auto to learn the size it goes to. */
	fun isMeasuring(prop: Int): Boolean = measuringAuto and (1 shl index(prop)) != 0

	/** Has the layout have what the view shows of [prop] again, once it has given it the size that auto gives it. */
	fun measured(prop: Int) {
		measuringAuto = measuringAuto and (1 shl index(prop)).inv()
	}

	/**
	 * Has [prop], an auto width or height that the layout gave [size] in dp, go to a length in the unit [tag] from that
	 * size, which the view shows in dp until then and as it moves there.
	 */
	fun leaveAuto(prop: Int, size: Float, tag: Int) {
		val index = index(prop)
		tags[index] = Wire.LengthTag.DP
		lengths[index] = size
		targetTags[index] = tag
	}

	/** Has the view show [prop] in the unit [tag] from here on, as a binding's lengths are, a length of 0 as well. */
	fun bindIn(prop: Int, tag: Int) {
		val index = index(prop)
		tags[index] = tag
		targetTags[index] = tag
		measured(prop)
	}

	/** Records that a batch has given the layout [length] of [prop] in the unit [tag]. */
	fun laidOut(prop: Int, tag: Int, length: Float) {
		val index = index(prop)
		laidOutTags[index] = tag
		laidOutLengths[index] = length
	}

	/**
	 * Has the view show [length] of [prop] in the unit [tag]. A spring that overshoots does not take a size, a padding, a
	 * gap or a border's width below 0.
	 */
	fun show(prop: Int, tag: Int, length: Float) {
		val index = index(prop)
		tags[index] = tag
		lengths[index] = if (index in MARGIN until GAP) length else max(length, 0f)
	}

	/**
	 * Gives the layout of [node] what its view shows of [prop], if the layout has another length, and returns whether it
	 * did. A length of 0 is laid out in the unit of where the prop goes, unless it goes to auto: it is a length in every
	 * unit, and a size of 0 in a fraction of a parent that its children size is none. A prop that [isMeasuring] is laid
	 * out auto.
	 */
	fun layOut(node: Int, prop: Int): Boolean {
		val index = index(prop)
		val tag = when {
			isMeasuring(prop) -> Wire.LengthTag.AUTO
			lengths[index] == 0f && targetTags[index] != Wire.LengthTag.AUTO -> targetTags[index]
			else -> tags[index]
		}
		val length = if (tag == Wire.LengthTag.AUTO) 0f else lengths[index]
		if (laidOutTags[index] == tag && laidOutLengths[index] == length) return false
		laidOutTags[index] = tag
		laidOutLengths[index] = length
		Bridge.nativeShowLayout(node, prop, tag, length)
		return true
	}

	/** Gives the layout of [node] what its view shows of each prop, as [layOut] does, and returns whether it gave it any. */
	fun layOutAll(node: Int): Boolean {
		var changed = false
		for (prop in PROPS) changed = layOut(node, prop) or changed
		return changed
	}

	companion object {
		/** Where in the arrays the width, the height, the padding, the margin, the gaps and the border's widths are. */
		private const val PADDING = 2
		private const val MARGIN = 6
		private const val GAP = 10
		private const val BORDER = 12
		private const val COUNT = 16

		private val PROPS = (Wire.PropId.WIDTH..Wire.PropId.PADDING_LEFT) + (Wire.PropId.MARGIN_TOP..Wire.PropId.ROW_GAP) +
			(Wire.PropId.BORDER_TOP_WIDTH..Wire.PropId.BORDER_LEFT_WIDTH)

		/** Whether [prop] is one of these lengths that comes in units: a size, a padding, a margin or a gap. */
		fun has(prop: Int): Boolean =
			prop in Wire.PropId.WIDTH..Wire.PropId.PADDING_LEFT || prop in Wire.PropId.MARGIN_TOP..Wire.PropId.ROW_GAP

		/** The unit of [prop] on a new node. */
		fun defaultTag(prop: Int): Int = defaultTagAt(index(prop))

		/** Whether [length] in the unit [tag] is the value of [prop] on a new node. */
		fun isDefault(prop: Int, tag: Int, length: Float): Boolean = tag == defaultTag(prop) && length == 0f

		private fun defaultTagAt(index: Int): Int = if (index < PADDING) Wire.LengthTag.AUTO else Wire.LengthTag.DP

		private fun index(prop: Int): Int = when (prop) {
			in Wire.PropId.WIDTH..Wire.PropId.PADDING_LEFT -> prop - Wire.PropId.WIDTH
			in Wire.PropId.MARGIN_TOP..Wire.PropId.ROW_GAP -> prop - Wire.PropId.MARGIN_TOP + MARGIN
			in Wire.PropId.BORDER_TOP_WIDTH..Wire.PropId.BORDER_LEFT_WIDTH -> prop - Wire.PropId.BORDER_TOP_WIDTH + BORDER
			else -> throw IllegalArgumentException("no transition moves the layout prop $prop")
		}
	}
}
