package io.github.namecallfilter.gpui.examples

import androidx.test.core.app.ActivityScenario
import io.github.namecallfilter.gpui.GpuiActivity

/**
 * Chooses the gallery's set named [name] in its row, which makes the set anew. The app outlives the
 * activities of earlier tests, and the set they chose with it, so a test chooses its own set first.
 */
internal fun choose(scenario: ActivityScenario<GpuiActivity>, name: String) {
	texts(scenario) { texts -> texts.any { it.text == "Baseline colors" } }
	scenario.onActivity { click(it, name) }
}
