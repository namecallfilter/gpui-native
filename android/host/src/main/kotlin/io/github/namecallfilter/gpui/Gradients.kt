package io.github.namecallfilter.gpui

import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** What paints a box [width] by [height], which are above 0, with [gradient]. */
internal fun shader(gradient: Wire.Gradient, width: Float, height: Float): Shader {
	val startColor = argb(gradient.startColor)
	val endColor = argb(gradient.endColor)
	if (gradient.kind == Wire.GradientKind.RADIAL) {
		val radius = min(width, height) * gradient.radius
		return radialGradient(width * gradient.centerX, height * gradient.centerY, radius, startColor, endColor, gradient.start, gradient.end)
	}
	val (startX, startY, endX, endY) = gradientLine(gradient.angle, width, height)
	val colors = intArrayOf(startColor, endColor)
	return LinearGradient(startX, startY, endX, endY, colors, floatArrayOf(gradient.start, gradient.end), Shader.TileMode.CLAMP)
}

/**
 * A gradient out from [x] and [y], from [startColor] at [start] to [endColor] at [end], each a fraction of [radius]. One
 * of no radius is all past its end, where Android throws.
 */
internal fun radialGradient(x: Float, y: Float, radius: Float, startColor: Int, endColor: Int, start: Float, end: Float): Shader {
	val colors = intArrayOf(if (radius > 0f) startColor else endColor, endColor)
	return RadialGradient(x, y, if (radius > 0f) radius else 1f, colors, floatArrayOf(start, end), Shader.TileMode.CLAMP)
}

/**
 * The start and the end, each its x and its y, of the line that a linear gradient of [angle] spans in a box [width] by
 * [height], which are above 0, as GPUI's shaders place it and the engine places one that paints a path.
 */
internal fun gradientLine(angle: Float, width: Float, height: Float): FloatArray {
	// GPUI's angles are CSS's: 0 points up and they turn clockwise.
	val radians = Math.toRadians(angle % 360.0 - 90.0).toFloat()
	var x = cos(radians)
	var y = sin(radians)
	if (width > height) y *= height / width else x *= width / height
	val span = (if (abs(x) > abs(y)) width else height) / hypot(x, y)
	x *= span
	y *= span
	return floatArrayOf((width - x) / 2, (height - y) / 2, (width + x) / 2, (height + y) / 2)
}
