package io.github.namecallfilter.gpui.examples

import android.animation.ValueAnimator
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assume.assumeTrue

internal class BatterySaver {
	private val policy = shell("settings get global battery_saver_constants").trim()
	private val powerSave =
		InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(PowerManager::class.java).isPowerSaveMode
	private var changed = false

	// Unplugs battery because Android suppresses battery saver while charging; skips if the device keeps animators on.
	fun set(scenario: ActivityScenario<GpuiActivity>, on: Boolean) {
		changed = true
		if (on) {
			// API 29 uses `animation_disabled`; newer versions use `disable_animation`.
			// Keep night mode off so its config change doesn't separately notify the app of the scale.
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
