package io.github.namecallfilter.gpui

import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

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

// RadialGradient throws on radius <= 0; substitute a constant endColor shader.
internal fun radialGradient(x: Float, y: Float, radius: Float, startColor: Int, endColor: Int, start: Float, end: Float): Shader {
	val colors = intArrayOf(if (radius > 0f) startColor else endColor, endColor)
	return RadialGradient(x, y, if (radius > 0f) radius else 1f, colors, floatArrayOf(start, end), Shader.TileMode.CLAMP)
}

internal fun gradientLine(angle: Float, width: Float, height: Float): FloatArray {
	// CSS/GPUI angles: 0 deg points up, increasing clockwise.
	val radians = Math.toRadians(angle % 360.0 - 90.0).toFloat()
	var x = cos(radians)
	var y = sin(radians)
	if (width > height) y *= height / width else x *= width / height
	val span = (if (abs(x) > abs(y)) width else height) / hypot(x, y)
	x *= span
	y *= span
	return floatArrayOf((width - x) / 2, (height - y) / 2, (width + x) / 2, (height + y) / 2)
}
