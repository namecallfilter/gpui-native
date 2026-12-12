package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Window
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assume.assumeTrue

// Enables gesture navigation for the test, restoring the previous mode on exit.
// Retries up to ATTEMPTS times if SystemUI drops an edge swipe on a busy device.
internal fun byGestures(test: (ActivityScenario<GpuiActivity>) -> Unit) {
	val mode = navigationMode()
	assumeTrue("the device navigates by a mode it can come back to", mode in OVERLAYS)
	assumeTrue("the device can navigate by gestures", OVERLAYS.getValue(GESTURAL) in shell("cmd overlay list"))
	try {
		navigateBy(GESTURAL)
		var dropped: Throwable? = null
		repeat(ATTEMPTS) {
			try {
				ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
					await("the window to have the edges that a back gesture starts at") {
						onActivity(scenario) { insets(it.window.decorView, WindowInsetsCompat.Type.systemGestures()).left > 0 }
					}
					test(scenario)
				}
				return
			} catch (failure: Throwable) {
				if (failure !is SwipeDropped && failure.suppressed.none { it is SwipeDropped }) throw failure
				dropped = failure
			}
		}
		throw AssertionError("each of $ATTEMPTS runs had an edge swipe that SystemUI started no back gesture with", dropped)
	} finally {
		navigateBy(mode)
	}
}

private fun navigateBy(mode: String) {
	shell("cmd overlay enable-exclusive --category ${OVERLAYS.getValue(mode)}")
	await("SystemUI to navigate by mode $mode") { navigationMode() == mode }
}

private fun navigationMode(): String = shell("settings get secure navigation_mode").trim()

private const val GESTURAL = "2"
private const val ATTEMPTS = 3

private val OVERLAYS = mapOf(
	"0" to "com.android.internal.systemui.navbar.threebutton",
	"1" to "com.android.internal.systemui.navbar.twobutton",
	GESTURAL to "com.android.internal.systemui.navbar.gestural",
)

internal class EdgeFinger(private val scenario: ActivityScenario<GpuiActivity>, private val fromRight: Boolean) : AutoCloseable {
	private val width: Int
	private val y: Float

	// Record down-time after onActivity returns; SystemUI cancels an edge swipe if too much time elapses before a back gesture starts.
	private val down: Long
	private var across = 0f
	private lateinit var callback: Window.Callback

	// SystemUI sends ACTION_CANCEL to the app window once it claims the edge swipe as a back gesture.
	private var cancelled = false

	init {
		val (width, height) = onActivity(scenario) { activity ->
			val window = activity.window
			callback = window.callback
			window.callback = object : Window.Callback by callback {
				override fun dispatchTouchEvent(event: MotionEvent): Boolean {
					if (event.actionMasked == MotionEvent.ACTION_CANCEL) cancelled = true
					return callback.dispatchTouchEvent(event)
				}
			}
			window.decorView.width to window.decorView.height
		}
		this.width = width
		y = height / 2f
		down = SystemClock.uptimeMillis()
		send(MotionEvent.ACTION_DOWN)
	}

	fun moveTo(to: Float) {
		val from = across
		for (step in 1..STEPS) {
			across = from + (to - from) * step / STEPS
			send(MotionEvent.ACTION_MOVE)
			SystemClock.sleep(16)
		}
	}

	override fun close() {
		send(MotionEvent.ACTION_UP)
		val taken = onActivity(scenario) { activity ->
			activity.window.callback = callback
			cancelled
		}
		if (!taken) throw SwipeDropped()
	}

	private fun send(action: Int) {
		val x = if (fromRight) width - 2 - across * width else 1 + across * width
		val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
		event.source = InputDevice.SOURCE_TOUCHSCREEN
		InstrumentationRegistry.getInstrumentation().uiAutomation.injectInputEvent(event, true)
		event.recycle()
	}

	private companion object {
		const val STEPS = 20
	}
}

private class SwipeDropped : Exception("SystemUI started no back gesture with the edge swipe")
