package io.github.namecallfilter.gpui

import android.graphics.Color
import kotlin.math.roundToInt

/**
 * A value of [prop], a prop that a transition can move, as its [channels]. The channel of a length is in the unit
 * [tag], and another value's tag is 0.
 */
internal class AnimatedValue(val prop: Int, val tag: Int, val channels: FloatArray) {
	fun isSameAs(other: AnimatedValue): Boolean =
		prop == other.prop && tag == other.tag && channels.contentEquals(other.channels)
}

/**
 * Reads a value of a prop that a transition can move as its channels, which a transition moves each on its own, and
 * shows it nowhere: a number is one channel, and a color is its alpha and then its red, green and blue each times its
 * alpha, each from 0 to 1.
 */
internal class ChannelReader : Wire.AnimatedPropReader() {
	/** The prop read last. */
	var prop = 0
		private set

	/** The unit of the length read last, or 0 if the value read last is not a length. */
	var tag = 0
		private set

	private val numberChannels = FloatArray(1)
	private val colorChannels = FloatArray(4)

	/** The channels of the value read last, which the next read replaces. */
	var channels = numberChannels
		private set

	/** The value read last, which the next read leaves as it is. */
	fun value() = AnimatedValue(prop, tag, channels.copyOf())

	override fun width(tag: Int, value: Float) = readNumber(Wire.PropId.WIDTH, value, tag)

	override fun height(tag: Int, value: Float) = readNumber(Wire.PropId.HEIGHT, value, tag)

	override fun paddingTop(tag: Int, value: Float) = readNumber(Wire.PropId.PADDING_TOP, value, tag)

	override fun paddingRight(tag: Int, value: Float) = readNumber(Wire.PropId.PADDING_RIGHT, value, tag)

	override fun paddingBottom(tag: Int, value: Float) = readNumber(Wire.PropId.PADDING_BOTTOM, value, tag)

	override fun paddingLeft(tag: Int, value: Float) = readNumber(Wire.PropId.PADDING_LEFT, value, tag)

	override fun marginTop(tag: Int, value: Float) = readNumber(Wire.PropId.MARGIN_TOP, value, tag)

	override fun marginRight(tag: Int, value: Float) = readNumber(Wire.PropId.MARGIN_RIGHT, value, tag)

	override fun marginBottom(tag: Int, value: Float) = readNumber(Wire.PropId.MARGIN_BOTTOM, value, tag)

	override fun marginLeft(tag: Int, value: Float) = readNumber(Wire.PropId.MARGIN_LEFT, value, tag)

	override fun columnGap(tag: Int, value: Float) = readNumber(Wire.PropId.COLUMN_GAP, value, tag)

	override fun rowGap(tag: Int, value: Float) = readNumber(Wire.PropId.ROW_GAP, value, tag)

	override fun background(rgba: Int) = readColor(Wire.PropId.BACKGROUND, rgba)

	override fun borderColor(rgba: Int) = readColor(Wire.PropId.BORDER_COLOR, rgba)

	override fun textColor(rgba: Int) = readColor(Wire.PropId.TEXT_COLOR, rgba)

	override fun opacity(value: Float) = readNumber(Wire.PropId.OPACITY, value)

	override fun topLeftRadius(value: Float) = readNumber(Wire.PropId.TOP_LEFT_RADIUS, value)

	override fun topRightRadius(value: Float) = readNumber(Wire.PropId.TOP_RIGHT_RADIUS, value)

	override fun bottomRightRadius(value: Float) = readNumber(Wire.PropId.BOTTOM_RIGHT_RADIUS, value)

	override fun bottomLeftRadius(value: Float) = readNumber(Wire.PropId.BOTTOM_LEFT_RADIUS, value)

	override fun translateX(tag: Int, value: Float) = readNumber(Wire.PropId.TRANSLATE_X, value, tag)

	override fun translateY(tag: Int, value: Float) = readNumber(Wire.PropId.TRANSLATE_Y, value, tag)

	override fun scaleX(value: Float) = readNumber(Wire.PropId.SCALE_X, value)

	override fun scaleY(value: Float) = readNumber(Wire.PropId.SCALE_Y, value)

	override fun rotation(value: Float) = readNumber(Wire.PropId.ROTATION, value)

	override fun elevation(value: Float) = readNumber(Wire.PropId.ELEVATION, value)

	override fun blur(value: Float) = readNumber(Wire.PropId.BLUR, value)

	override fun borderTopWidth(value: Float) = readNumber(Wire.PropId.BORDER_TOP_WIDTH, value, Wire.LengthTag.DP)

	override fun borderRightWidth(value: Float) = readNumber(Wire.PropId.BORDER_RIGHT_WIDTH, value, Wire.LengthTag.DP)

	override fun borderBottomWidth(value: Float) = readNumber(Wire.PropId.BORDER_BOTTOM_WIDTH, value, Wire.LengthTag.DP)

	override fun borderLeftWidth(value: Float) = readNumber(Wire.PropId.BORDER_LEFT_WIDTH, value, Wire.LengthTag.DP)

	override fun borderGapStart(value: Float) = readNumber(Wire.PropId.BORDER_GAP_START, value)

	override fun borderGapLength(value: Float) = readNumber(Wire.PropId.BORDER_GAP_LENGTH, value)

	private fun readNumber(prop: Int, value: Float, tag: Int = 0) {
		this.prop = prop
		this.tag = tag
		numberChannels[0] = value
		channels = numberChannels
	}

	private fun readColor(prop: Int, rgba: Int) {
		this.prop = prop
		tag = 0
		channels(argb(rgba), colorChannels)
		channels = colorChannels
	}
}

/** How a length that moves goes to one in another unit, as [unitChange] says. */
internal enum class UnitChange {
	/** It keeps its unit: the unit is the same, or the new length is 0, which is a length in every unit. */
	KEEP,

	/** It is at 0, so it takes the new unit and moves from rest. */
	TAKE,

	/** It goes to the new length at once: auto is no length, and another length is none in the new unit. */
	JUMP,
}

/** How a length drawn as [length] in the unit [tag] goes to [target] in the unit [targetTag]. */
internal fun unitChange(tag: Int, length: Float, targetTag: Int, target: Float): UnitChange = when {
	tag == targetTag -> UnitChange.KEEP
	tag == Wire.LengthTag.AUTO || targetTag == Wire.LengthTag.AUTO -> UnitChange.JUMP
	target == 0f -> UnitChange.KEEP
	length == 0f -> UnitChange.TAKE
	else -> UnitChange.JUMP
}

/** How many channels a value of [prop], a prop that a transition can move, has. */
internal fun channelCount(prop: Int): Int = when (prop) {
	Wire.PropId.BACKGROUND, Wire.PropId.BORDER_COLOR, Wire.PropId.TEXT_COLOR -> 4
	else -> 1
}

/** Reads into [into] the channels of the color [argb]: its alpha, then its red, green and blue each times its alpha. */
internal fun channels(argb: Int, into: FloatArray) {
	val alpha = Color.alpha(argb) / 255f
	into[0] = alpha
	into[1] = Color.red(argb) / 255f * alpha
	into[2] = Color.green(argb) / 255f * alpha
	into[3] = Color.blue(argb) / 255f * alpha
}

/** The color whose [channels] these are, each kept from 0 to 1. */
internal fun color(channels: FloatArray): Int {
	val alpha = channels[0].coerceIn(0f, 1f)
	if (alpha == 0f) return Color.TRANSPARENT
	fun byte(channel: Float) = (channel.coerceIn(0f, 1f) * 255).roundToInt()
	return Color.argb(byte(alpha), byte(channels[1] / alpha), byte(channels[2] / alpha), byte(channels[3] / alpha))
}
