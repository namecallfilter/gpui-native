package io.github.namecallfilter.gpui.bench.macrobenchmark

import android.graphics.Point
import android.os.SystemClock
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import kotlin.math.roundToInt

/** How long a screen may take to show what is waited for, in ms. */
private const val TIMEOUT = 10_000L

/** How many flings each way the feed gets. */
private const val FLINGS = 4

/**
 * How long after a fling the next starts, in ms. A fling goes on after the finger lifts, and the apps' flings may not
 * go on alike, so each gets the same time instead of being waited out.
 */
private const val FLING_CADENCE = 1_500L

/** How long a dragged sheet gets to spring back before the next drag, in ms. */
private const val SETTLE = 1_000L

/** What the chat journey types and sends. */
val Messages = listOf("On my way", "Running a few minutes late", "Save me a seat by the window")

/** Finds what [selector] matches, waiting for it, or fails the test. */
fun UiDevice.find(selector: BySelector): UiObject2 =
	checkNotNull(wait(Until.findObject(selector), TIMEOUT)) { "Nothing matched $selector within $TIMEOUT ms" }

/** Starts the app at [screen] and waits until it shows what it is fully drawn with. */
fun MacrobenchmarkScope.start(screen: Screen) {
	val intent = screen.intent(packageName)
	if (intent == null) startActivityAndWait() else startActivityAndWait(intent)
	device.find(screen.drawn)
}

/** Flings the feed down [FLINGS] times, then up as many, in the middle of the feed. */
fun MacrobenchmarkScope.flingFeed() {
	val feed = device.find(By.res("feed")).visibleBounds
	val x = feed.centerX()
	val low = feed.bottom - feed.height() / 5
	val high = feed.top + feed.height() / 5
	repeat(FLINGS) {
		device.swipe(x, low, x, high, 10)
		SystemClock.sleep(FLING_CADENCE)
	}
	repeat(FLINGS) {
		device.swipe(x, high, x, low, 10)
		SystemClock.sleep(FLING_CADENCE)
	}
}

/** Focuses the chat's composer, which brings up the keyboard. */
fun MacrobenchmarkScope.focusComposer() {
	device.find(By.res("composer")).click()
	device.waitForIdle()
}

/** Types [message] into the focused composer, sends it, and waits for it to show at the end of the chat. */
fun MacrobenchmarkScope.typeAndSend(message: String) {
	device.executeShellCommand("input text ${message.replace(" ", "%s")}")
	device.find(By.res("composer").text(message))
	device.find(By.desc("Send").enabled(true)).click()
	device.find(By.desc("Send").enabled(false))
	device.find(By.text(message))
}

/** Opens the chat's sheet of what to attach. */
fun MacrobenchmarkScope.openSheet() {
	device.find(By.desc("Attach")).click()
	device.find(By.res("attach-sheet"))
	device.waitForIdle()
}

/** Drags the open sheet down 300 dp and back up, so that it springs back open, [times] times. */
fun MacrobenchmarkScope.dragSheet(times: Int) {
	val density = InstrumentationRegistry.getInstrumentation().context.resources.displayMetrics.density
	fun dp(value: Int) = (value * density).roundToInt()
	val sheet = device.find(By.res("attach-sheet")).visibleBounds
	val x = sheet.centerX()
	val top = sheet.top + dp(16)
	val path = listOf(0, 150, 300, 150, 16).map { Point(x, top + dp(it)) }.toTypedArray()
	repeat(times) {
		device.swipe(path, 12)
		SystemClock.sleep(SETTLE)
	}
}
