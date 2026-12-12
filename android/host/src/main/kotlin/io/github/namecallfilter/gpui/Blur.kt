package io.github.namecallfilter.gpui

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import kotlin.math.max

// Skia converts blur radius to sigma via sigma = 0.57735 * radius + 0.5; invert that here.
internal fun blurRadius(deviation: Float): Float = max(deviation - 0.5f, 0f) / 0.57735f

internal fun blur(view: View, deviation: Float) {
	if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
	val radius = blurRadius(deviation)
	view.setRenderEffect(if (radius > 0f) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL) else null)
}
