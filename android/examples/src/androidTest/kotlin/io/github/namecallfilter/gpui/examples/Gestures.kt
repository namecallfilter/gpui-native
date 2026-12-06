package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Window
import android.view.WindowInsets
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assume.assumeTrue

/**
 * Runs [test] in an activity on a device that navigates by gestures, once the window has the edges that a back gesture
 * starts at. A device that navigates by buttons, as CI's emulator does, navigates by gestures for [test] only.
 *
 * SystemUI cancels an edge swipe that it has not started a back gesture with a long press after the finger went down,
 * which it can be too slow to do on a busy device. A run in which an [EdgeFinger] lifts with no back gesture tested
 * nothing, so [test] runs again in a new activity, up to [ATTEMPTS] runs in all. A failure with every edge swipe taken
 * fails the test at once.
 */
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
						onActivity(scenario) { it.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemGestures()).left > 0 }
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

/** Has SystemUI navigate by [mode], a value of `navigation_mode`, and waits until it does. */
private fun navigateBy(mode: String) {
	shell("cmd overlay enable-exclusive --category ${OVERLAYS.getValue(mode)}")
	await("SystemUI to navigate by mode $mode") { navigationMode() == mode }
}

private fun navigationMode(): String = shell("settings get secure navigation_mode").trim()

/** What `navigation_mode` is with gesture navigation. */
private const val GESTURAL = "2"

/** How many times [byGestures] runs a test whose edge swipes SystemUI drops. */
private const val ATTEMPTS = 3

/** The overlay that has SystemUI navigate by each value of `navigation_mode`: three buttons, two, or gestures. */
private val OVERLAYS = mapOf(
	"0" to "com.android.internal.systemui.navbar.threebutton",
	"1" to "com.android.internal.systemui.navbar.twobutton",
	GESTURAL to "com.android.internal.systemui.navbar.gestural",
)

/**
 * A finger that touches the screen at its edge on the right if [fromRight], or else on the left, halfway down, as a back
 * gesture starts, and lifts as it closes. Its events reach SystemUI as a user's do. It throws [SwipeDropped] as it closes
 * if SystemUI started no back gesture with it.
 */
internal class EdgeFinger(private val scenario: ActivityScenario<GpuiActivity>, private val fromRight: Boolean) : AutoCloseable {
	private val width: Int
	private val y: Float

	// SystemUI cancels an edge swipe that it has not started a back gesture with a long press after the finger went down,
	// so the finger goes down only once the main thread, which can be slow to run onActivity while the app animates, has
	// answered.
	private val down: Long

	/** How far the finger is from the edge, as a part of the screen's width. */
	private var across = 0f

	/** The callback of the app's window before the finger's, which the main thread puts back as the finger lifts. */
	private lateinit var callback: Window.Callback

	/**
	 * Whether the app's window has had the finger's touch cancelled, which SystemUI does once it starts a back gesture
	 * with it, and not for a swipe it cancels first; only the main thread reads it.
	 */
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

	/** Moves the finger to [to] of the screen's width from the edge, in steps a frame apart. */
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

/** What an [EdgeFinger] throws as it lifts if SystemUI started no back gesture with it. */
private class SwipeDropped : Exception("SystemUI started no back gesture with the edge swipe")
