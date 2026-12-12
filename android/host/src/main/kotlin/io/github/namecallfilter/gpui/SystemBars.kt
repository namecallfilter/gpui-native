package io.github.namecallfilter.gpui

import android.view.Window
import androidx.core.view.WindowCompat
import java.nio.ByteBuffer

internal fun setSystemBarIcons(window: Window?, buffer: ByteBuffer) {
	val status = readIcons(buffer)
	val navigation = readIcons(buffer)
	if (window == null) return
	val bars = WindowCompat.getInsetsController(window, window.decorView)
	if (status != null) bars.isAppearanceLightStatusBars = status == Wire.SystemBarIcons.DARK
	if (navigation != null) bars.isAppearanceLightNavigationBars = navigation == Wire.SystemBarIcons.DARK
}

private fun readIcons(buffer: ByteBuffer): Int? = if (buffer.get().toInt() != 0) buffer.get().toInt() else null
