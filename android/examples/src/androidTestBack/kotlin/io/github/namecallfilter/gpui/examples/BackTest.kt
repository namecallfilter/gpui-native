package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowInsets
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Test
	fun backClosesTheLastPageOpened() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val pages = reset(scenario)
			scenario.onActivity { click(it, "Open page") }
			scenario.onActivity { click(it, "Open page") }
			await(scenario, "Pages: ${pages + 2}")

			back()
			await(scenario, "Pages: ${pages + 1}", "Last back: page ${pages + 2} at once")
			back()
			await(scenario, "Pages: $pages", "Last back: page ${pages + 1} at once")
		}
	}

	// Android shows a gesture's progress to a callback from Android 14 on.
	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureSaysItIsOneAndTheBackKeyAfterItDoesNot() {
		// A device that navigates by buttons, as CI's emulator does, navigates by gestures for this test only.
		val mode = navigationMode()
		assumeTrue("the device navigates by a mode it can come back to", mode in OVERLAYS)
		assumeTrue("the device can navigate by gestures", OVERLAYS.getValue(GESTURAL) in shell("cmd overlay list"))
		try {
			navigateBy(GESTURAL)
			ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
				val pages = reset(scenario)
				scenario.onActivity { click(it, "Open page") }
				scenario.onActivity { click(it, "Open page") }
				await(scenario, "Pages: ${pages + 2}")
				await("the window to have the edges that a back gesture starts at") {
					onActivity(scenario) { it.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemGestures()).left > 0 }
				}

				val (width, height) = onActivity(scenario) { it.window.decorView.width to it.window.decorView.height }
				shell("input swipe 1 ${height / 2} ${width / 2} ${height / 2} 300")
				await(scenario, "Pages: ${pages + 1}", "Last back: page ${pages + 2} gesture")
				back()
				await(scenario, "Pages: $pages", "Last back: page ${pages + 1} at once")
			}
		} finally {
			navigateBy(mode)
		}
	}

	@Test
	fun aHiddenPageTakesNoBack() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val pages = reset(scenario)
			scenario.onActivity { click(it, "Open page") }
			scenario.onActivity { click(it, "Hidden page") }
			await(scenario, "Pages: ${pages + 1}", hidden = "Hidden page: open")

			back()
			await(scenario, "Pages: $pages", "Last back: page ${pages + 1} at once", hidden = "Hidden page: open")
		}
	}

	@Test
	fun backGoesToTheRowGivenItsHandlerLastThoughTheListHoldsItOutOfSight() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val pages = reset(scenario)
			// The app keeps what took the last back from one test's activity to the next, so a page
			// takes one first.
			scenario.onActivity { click(it, "Open page") }
			await(scenario, "Pages: ${pages + 1}")
			back()
			await(scenario, "Pages: $pages", "Last back: page ${pages + 1} at once")

			// The list asks the app for the rows in sight and as many again past them, and holds those
			// too. The example's rows are tall enough that the list has all of them once it shows any.
			// A row out of sight is not hidden, so back goes to the last of them, whose handler came
			// last.
			scenario.onActivity { click(it, "Row list") }
			texts(scenario) { texts -> texts.any { it.text == "Row 0" } }
			back()
			val texts = texts(scenario) { it.size >= LINES && it[LAST_BACK].text.startsWith("Last back: Row ") }
			val row = texts[LAST_BACK].text.removePrefix("Last back: ").removeSuffix(" at once")
			assertTrue("back went to $row, which is in sight", texts.none { it.text == row })
		}
	}

	@Test
	fun withNoHandlerShownBackLeavesTheActivity() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			var pages = reset(scenario) + 1
			// A page opened and closed and a guard turned on and off in this activity take back from
			// Android and give it back.
			scenario.onActivity { click(it, "Open page") }
			scenario.onActivity { click(it, "Guard") }
			await(scenario, "Pages: $pages", guard = "Guard: on")
			scenario.onActivity { click(it, "Guard") }
			await(scenario, "Pages: $pages")
			while (pages > 0) {
				back()
				pages -= 1
				await(scenario, "Pages: $pages")
			}
			// The list's rows come in a batch of their own once the list is laid out, and only a
			// later layout puts them in its slots.
			scenario.onActivity { click(it, "Hidden page") }
			texts(scenario) { texts -> texts.any { it.text == "Hidden row 1" } }

			back()
			awaitLeft(scenario)
		}
	}

	@Test
	fun theGuardAsksBeforeItFinishesTheActivity() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val pages = reset(scenario)
			scenario.onActivity { click(it, "Open page") }
			scenario.onActivity { click(it, "Guard") }
			await(scenario, "Pages: ${pages + 1}", guard = "Guard: on")

			back()
			await(scenario, "Pages: ${pages + 1}", "Last back: guard at once", "Guard: back again leaves")
			back()
			awaitState(scenario, Lifecycle.State.DESTROYED)
		}
	}

	@Test
	fun aRecreatedActivityKeepsTheOrderOfTheBackHandlers() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val pages = reset(scenario)
			scenario.onActivity { click(it, "Open page") }
			scenario.onActivity { click(it, "Guard") }
			await(scenario, "Pages: ${pages + 1}", guard = "Guard: on")

			scenario.recreate()
			await(scenario, "Pages: ${pages + 1}", guard = "Guard: on")
			back()
			await(scenario, "Pages: ${pages + 1}", "Last back: guard at once", "Guard: back again leaves")
		}
	}

	/** Presses Back through Android, which hands it to the app's back callbacks as it does a user's. */
	private fun back() {
		instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
	}

	/**
	 * Turns the guard off and closes the hidden page and the row list if they are not so already,
	 * and returns how many pages are open once they are. The app keeps its pages, its guard, its
	 * hidden page and its row list from one test's activity to the next.
	 */
	private fun reset(scenario: ActivityScenario<GpuiActivity>): Int {
		val texts = texts(scenario) { it.size >= LINES }
		if (texts[GUARD].text != "Guard: off") scenario.onActivity { click(it, "Guard") }
		if (texts[HIDDEN].text != "Hidden page: closed") scenario.onActivity { click(it, "Hidden page") }
		if (texts[ROW_LIST].text != "Row list: closed") scenario.onActivity { click(it, "Row list") }
		val lines = texts(scenario) {
			it.size >= LINES &&
				it[GUARD].text == "Guard: off" &&
				it[HIDDEN].text == "Hidden page: closed" &&
				it[ROW_LIST].text == "Row list: closed"
		}
		return lines[PAGES].text.removePrefix("Pages: ").toInt()
	}

	/** Waits until the app's lines say [pages] and [guard] and [hidden], and [lastBack] if it is not null. */
	private fun await(
		scenario: ActivityScenario<GpuiActivity>,
		pages: String,
		lastBack: String? = null,
		guard: String = "Guard: off",
		hidden: String = "Hidden page: closed",
	) {
		texts(scenario) {
			it.size >= LINES &&
				it[PAGES].text == pages &&
				(lastBack == null || it[LAST_BACK].text == lastBack) &&
				it[GUARD].text == guard &&
				it[HIDDEN].text == hidden
		}
	}

	/** Waits until the activity is no longer in front, as when back leaves the app. */
	private fun awaitLeft(scenario: ActivityScenario<GpuiActivity>) {
		await("the activity to leave the front") { !scenario.state.isAtLeast(Lifecycle.State.RESUMED) }
	}

	private fun awaitState(scenario: ActivityScenario<GpuiActivity>, state: Lifecycle.State) {
		await("the activity to be $state, where it is ${scenario.state}") { scenario.state == state }
	}

	/** Has SystemUI navigate by [mode], a value of `navigation_mode`, and waits until it does. */
	private fun navigateBy(mode: String) {
		shell("cmd overlay enable-exclusive --category ${OVERLAYS.getValue(mode)}")
		await("SystemUI to navigate by mode $mode") { navigationMode() == mode }
	}

	private fun navigationMode(): String = shell("settings get secure navigation_mode").trim()

	private fun await(what: String, done: () -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!done()) {
			check(SystemClock.uptimeMillis() < deadline) { "waited ten seconds for $what" }
			SystemClock.sleep(16)
		}
	}

	private companion object {
		/** The lines at the top of the app, which the texts start with. */
		const val LINES = 5
		const val PAGES = 0
		const val LAST_BACK = 1
		const val GUARD = 2
		const val HIDDEN = 3
		const val ROW_LIST = 4

		/** What `navigation_mode` is with gesture navigation. */
		const val GESTURAL = "2"

		/** The overlay that has SystemUI navigate by each value of `navigation_mode`: three buttons, two, or gestures. */
		val OVERLAYS = mapOf(
			"0" to "com.android.internal.systemui.navbar.threebutton",
			"1" to "com.android.internal.systemui.navbar.twobutton",
			GESTURAL to "com.android.internal.systemui.navbar.gestural",
		)
	}
}
