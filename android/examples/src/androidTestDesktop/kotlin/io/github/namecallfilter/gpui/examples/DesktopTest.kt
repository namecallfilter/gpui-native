package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.KeyEvent
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DesktopTest {
	// Tab and the arrows move focus in Android's routing of a key, so they are sent through Android.
	private val keyboard = InstrumentationRegistry.getInstrumentation()

	@Test
	fun tabGoesThroughTheStopsInTheOrderOfTheirIndexesAndShiftTabTheOtherWay() = unfocused { scenario ->
		val order = listOf("To", "Subject", "File 1", "File 2", "Draft 1", "Draft 3", "Draft 4", "Draft 5", "Send", "Discard")
		for (label in order + "To") {
			keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
			focused(scenario, label)
		}
		for (label in order.reversed()) {
			shiftTab()
			focused(scenario, label)
		}
	}

	@Test
	fun theArrowsGoToTheNearestStopAndPassOverWhatIsNone() = unfocused { scenario ->
		val moves = listOf(
			// The first key leaves touch mode, and gives the focus to the first stop.
			KeyEvent.KEYCODE_DPAD_DOWN to "To",
			KeyEvent.KEYCODE_DPAD_RIGHT to "Subject",
			KeyEvent.KEYCODE_DPAD_LEFT to "To",
			KeyEvent.KEYCODE_DPAD_DOWN to "File 1",
			KeyEvent.KEYCODE_DPAD_DOWN to "File 2",
			KeyEvent.KEYCODE_DPAD_DOWN to "Draft 1",
			KeyEvent.KEYCODE_DPAD_DOWN to "Draft 3",
			KeyEvent.KEYCODE_DPAD_UP to "Draft 1",
			KeyEvent.KEYCODE_DPAD_UP to "File 2",
			KeyEvent.KEYCODE_DPAD_UP to "File 1",
			KeyEvent.KEYCODE_DPAD_UP to "To",
			KeyEvent.KEYCODE_DPAD_UP to "Send",
			KeyEvent.KEYCODE_DPAD_RIGHT to "Discard",
			// The button for help is to the right of this one.
			KeyEvent.KEYCODE_DPAD_RIGHT to "Discard",
		)
		for ((key, label) in moves) {
			keyboard.sendKeyDownUpSync(key)
			focused(scenario, label)
		}
	}

	@Test
	fun theAppMovesFocusToTheNextStopAndTheOneBefore() = unfocused { scenario ->
		keyboard.sendKeyDownUpSync(KeyEvent.KEYCODE_TAB)
		focused(scenario, "To")
		scenario.onActivity { click(it, "Previous stop") }
		focused(scenario, "Discard")
		scenario.onActivity { click(it, "Next stop") }
		focused(scenario, "To")
	}

	/** Runs [test] once the app is shown with nothing focused, in touch mode. */
	private fun unfocused(test: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			tap(texts(scenario) { texts -> texts.any { it.text == "Previous stop" } }.first { it.text == "To" })
			focused(scenario, null)
			test(scenario)
		}
	}

	private fun shiftTab() {
		val down = SystemClock.uptimeMillis()
		for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
			keyboard.sendKeySync(
				KeyEvent(down, SystemClock.uptimeMillis(), action, KeyEvent.KEYCODE_TAB, 0, KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON),
			)
		}
	}

	/** Waits until the view of the element labelled [label] has input focus and is lightened, or until no view has focus. */
	private fun focused(scenario: ActivityScenario<GpuiActivity>, label: String?) = await("$label to have focus") {
		onActivity(scenario) { activity ->
			val focused = activity.currentFocus as? ViewGroup
			val text = focused?.getChildAt(0)?.createAccessibilityNodeInfo()?.text?.toString()
			text == label && (label == null || color(activity, label) == FOCUSED)
		}
	}

	private companion object {
		const val FOCUSED = 0xff6d6f78.toInt()
	}
}
