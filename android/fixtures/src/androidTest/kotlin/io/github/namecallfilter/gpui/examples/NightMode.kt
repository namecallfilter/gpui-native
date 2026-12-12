package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.PowerManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue

internal class NightMode {
	private val nightMode = shell("cmd uimode night").substringAfter("Night mode: ").trim()
	private val powerSave =
		InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(PowerManager::class.java).isPowerSaveMode
	private var batterySaver = false

	// Pre-API 30 shell lacks MODIFY_DAY_NIGHT_MODE; fall back to battery saver (after unplugging) as a proxy for night mode.
	fun set(on: Boolean) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			shell("cmd uimode night ${if (on) "yes" else "no"}")
			return
		}
		assumeTrue("the shell may not turn off the device's night mode, $nightMode, before Android 11", nightMode == "no")
		batterySaver = true
		if (on) shell("dumpsys battery unplug")
		shell("cmd power set-mode ${if (on) 1 else 0}")
	}

	fun restore() {
		shell("cmd uimode night $nightMode")
		if (batterySaver) {
			shell("cmd power set-mode ${if (powerSave) 1 else 0}")
			shell("dumpsys battery reset")
		}
	}
}
