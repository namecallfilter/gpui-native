package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.PowerManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assume.assumeTrue

/**
 * The device's night mode, which a test turns on and off with [set] and puts back with [restore], from the night mode,
 * battery saver and battery state the device has as this is made.
 */
internal class NightMode {
	private val nightMode = shell("cmd uimode night").substringAfter("Night mode: ").trim()

	/** Whether battery saver was on, and whether [set] changed it or the battery's state. */
	private val powerSave =
		InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(PowerManager::class.java).isPowerSaveMode
	private var batterySaver = false

	/**
	 * Turns the device's night mode [on] or off. Before Android 11 the shell may not set it, as only from then does it
	 * hold `MODIFY_DAY_NIGHT_MODE`, so this turns battery saver on instead, which there turns night mode on too. It
	 * tells Android the battery is unplugged first, as Android keeps battery saver off while the device charges. Night
	 * mode that the device has on of itself, battery saver does not turn off.
	 */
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
