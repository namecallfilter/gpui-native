package io.github.namecallfilter.gpui

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.view.View
import kotlin.math.max

/**
 * The radius that Android blurs with a standard deviation of [deviation] pixels, which it takes as 0.57735 times the
 * radius plus a half pixel, or 0 for a blur too small for it to draw.
 */
internal fun blurRadius(deviation: Float): Float = max(deviation - 0.5f, 0f) / 0.57735f

/** Has [view] drawn blurred with a standard deviation of [deviation] pixels, from Android 12 on, which can first do it. */
internal fun blur(view: View, deviation: Float) {
	if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
	val radius = blurRadius(deviation)
	view.setRenderEffect(if (radius > 0f) RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.DECAL) else null)
}
