package io.github.namecallfilter.gpui

import android.graphics.Color
import kotlin.math.roundToInt

internal class AnimatedValue(val prop: Int, val tag: Int, val channels: FloatArray) {
	fun isSameAs(other: AnimatedValue): Boolean =
		prop == other.prop && tag == other.tag && channels.contentEquals(other.channels)
}

internal class ChannelReader : Wire.AnimatedPropReader() {
	var prop = 0
		private set

	var tag = 0
		private set

	private val numberChannels = FloatArray(1)
	private val colorChannels = FloatArray(4)

	// Reused buffer overwritten by the next read; call value() to snapshot.
	var channels = numberChannels
		private set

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

internal enum class UnitChange {
	KEEP,
	TAKE,
	JUMP,
}

internal fun unitChange(tag: Int, length: Float, targetTag: Int, target: Float): UnitChange = when {
	tag == targetTag -> UnitChange.KEEP
	tag == Wire.LengthTag.AUTO || targetTag == Wire.LengthTag.AUTO -> UnitChange.JUMP
	target == 0f -> UnitChange.KEEP
	length == 0f -> UnitChange.TAKE
	else -> UnitChange.JUMP
}

internal fun channelCount(prop: Int): Int = when (prop) {
	Wire.PropId.BACKGROUND, Wire.PropId.BORDER_COLOR, Wire.PropId.TEXT_COLOR -> 4
	else -> 1
}

// Premultiplied [a, r*a, g*a, b*a] in [0, 1] so color interpolation blends cleanly through transparent.
internal fun channels(argb: Int, into: FloatArray) {
	val alpha = Color.alpha(argb) / 255f
	into[0] = alpha
	into[1] = Color.red(argb) / 255f * alpha
	into[2] = Color.green(argb) / 255f * alpha
	into[3] = Color.blue(argb) / 255f * alpha
}

internal fun color(channels: FloatArray): Int {
	val alpha = channels[0].coerceIn(0f, 1f)
	if (alpha == 0f) return Color.TRANSPARENT
	fun byte(channel: Float) = (channel.coerceIn(0f, 1f) * 255).roundToInt()
	return Color.argb(byte(alpha), byte(channels[1] / alpha), byte(channels[2] / alpha), byte(channels[3] / alpha))
}
