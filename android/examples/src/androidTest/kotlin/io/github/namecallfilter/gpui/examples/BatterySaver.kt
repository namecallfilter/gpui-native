package io.github.namecallfilter.gpui.examples

import android.animation.ValueAnimator
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assume.assumeTrue

/**
 * Battery saver, which a test turns on and off with [set] and puts back with [restore], from the policy, battery saver
 * and battery state the device has as this is made.
 */
internal class BatterySaver {
	private val policy = shell("settings get global battery_saver_constants").trim()
	private val powerSave =
		InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(PowerManager::class.java).isPowerSaveMode

	/** Whether [set] changed battery saver, its policy or the battery's state. */
	private var changed = false

	/**
	 * Turns battery saver [on], with a policy that turns animators off in it, or off, and waits until this process sees
	 * animators turned off or on. Android keeps battery saver off while the device charges, so this tells it the
	 * battery is unplugged first. A device whose window manager keeps animators on in battery saver whatever the policy
	 * says skips the test.
	 */
	fun set(scenario: ActivityScenario<GpuiActivity>, on: Boolean) {
		changed = true
		if (on) {
			// Android 10 names the policy's key `animation_disabled`, and later Android `disable_animation`. Night mode
			// stays off, as its change to the configuration would itself tell the app of the scale.
			shell("settings put global battery_saver_constants animation_disabled=true,disable_animation=true,enable_night_mode=false")
			shell("dumpsys battery unplug")
		}
		shell("cmd power set-mode ${if (on) 1 else 0}")
		if (on) {
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (ValueAnimator.areAnimatorsEnabled() && SystemClock.uptimeMillis() < deadline) SystemClock.sleep(16)
			val animation = shell("dumpsys power").lines().filter { "animation" in it }
			assumeTrue("animators stay on in battery saver, whose policy has $animation", !ValueAnimator.areAnimatorsEnabled())
		} else {
			awaitAnimators(scenario, true)
		}
	}

	fun restore() {
		if (!changed) return
		shell("cmd power set-mode ${if (powerSave) 1 else 0}")
		shell("dumpsys battery reset")
		shell(
			if (policy == "null") {
				"settings delete global battery_saver_constants"
			} else {
				"settings put global battery_saver_constants $policy"
			},
		)
	}
}
