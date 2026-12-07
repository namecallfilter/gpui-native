package io.github.namecallfilter.gpui

import android.view.Window
import androidx.core.view.WindowCompat
import java.nio.ByteBuffer

/**
 * Reads the body of [Wire.OpCode.SET_SYSTEM_BAR_ICONS] from [buffer] and gives the system bars of [window], if there is
 * one, the icons it says. A bar that it gives none keeps the icons it has.
 *
 * `WindowInsetsControllerCompat` sets them with `setSystemBarsAppearance` from Android 11 on, and with the
 * `SYSTEM_UI_FLAG_LIGHT_*` flags before.
 */
internal fun setSystemBarIcons(window: Window?, buffer: ByteBuffer) {
	val status = readIcons(buffer)
	val navigation = readIcons(buffer)
	if (window == null) return
	val bars = WindowCompat.getInsetsController(window, window.decorView)
	if (status != null) bars.isAppearanceLightStatusBars = status == Wire.SystemBarIcons.DARK
	if (navigation != null) bars.isAppearanceLightNavigationBars = navigation == Wire.SystemBarIcons.DARK
}

/** A bar's icons, as a [Wire.SystemBarIcons] code, or null where the op gives the bar none. */
private fun readIcons(buffer: ByteBuffer): Int? = if (buffer.get().toInt() != 0) buffer.get().toInt() else null
