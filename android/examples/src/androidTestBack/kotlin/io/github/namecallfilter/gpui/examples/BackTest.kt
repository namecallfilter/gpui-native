package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import android.view.WindowInsets
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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
	fun aBackGestureSaysItIsOneAndTheBackKeyAfterItDoesNot() = byGestures { scenario ->
		val pages = reset(scenario)
		scenario.onActivity { click(it, "Open page") }
		scenario.onActivity { click(it, "Open page") }
		await(scenario, "Pages: ${pages + 2}")

		val (width, height) = onActivity(scenario) { it.window.decorView.width to it.window.decorView.height }
		shell("input swipe 1 ${height / 2} ${width / 2} ${height / 2} 300")
		await(scenario, "Pages: ${pages + 1}", "Last back: page ${pages + 2} gesture")
		back()
		await(scenario, "Pages: $pages", "Last back: page ${pages + 1} at once")
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureSlidesTheSheetOffTheSideItComesFromAndBackClosesItOnceItIsOff() = withAnimators {
		byGestures { scenario ->
			val pages = reset(scenario)
			for (fromRight in listOf(false, true)) {
				val (width, drawn) = openSheet(scenario, pages)
				slideOff(scenario, pages, width, drawn, fromRight)
			}
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aCancelledBackGestureSlidesTheSheetBackAndTheNextStartsFromThere() = withAnimators {
		byGestures { scenario ->
			val pages = reset(scenario)
			val lastBack = lastBack(scenario)
			val (width, drawn) = openSheet(scenario, pages)
			EdgeFinger(scenario, fromRight = false).use { finger ->
				finger.moveTo(1 / 3f)
				awaitFollowed(scenario, drawn, 1)
				finger.moveTo(0f)
			}
			await("the sheet to slide back") { onActivity(scenario) { drawn.last() } == 0f }
			await(scenario, "Pages: $pages", lastBack, sheet = "Sheet: open")

			// Had back closed the sheet, this gesture would go elsewhere, and had the sheet not slid all the way back, it
			// would not move the sheet. It comes from the other side, toward which nothing else would move the sheet.
			slideOff(scenario, pages, width, drawn, fromRight = true)
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureWhoseSheetClosesBeforeItEndsGoesNowhere() = withAnimators {
		byGestures { scenario ->
			// Back would go to the page once the sheet is closed.
			val pages = reset(scenario) + 1
			scenario.onActivity { click(it, "Open page") }
			val lastBack = lastBack(scenario)
			openSheet(scenario, pages).let { (_, drawn) ->
				EdgeFinger(scenario, fromRight = false).use { finger ->
					finger.moveTo(1 / 3f)
					awaitFollowed(scenario, drawn, 1)
					scenario.onActivity { click(it, "Sheet") }
					await(scenario, "Pages: $pages", lastBack)
					finger.moveTo(1 / 2f)
					texts(scenario) { it.size >= LINES && it[SLID].text == "Slid: 0.00" }
				}
			}

			// Had back gone to the page, it would be closed, and had the sheet's value not slid back to 0, this gesture
			// would not move the sheet.
			val (width, drawn) = openSheet(scenario, pages)
			await("the sheet to be back where it rests") { onActivity(scenario) { drawn.lastOrNull() } == 0f }
			slideOff(scenario, pages, width, drawn, fromRight = false)
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureUnderWayAsTheAppsViewDetachesLeavesTheSheetWhereItRests() = withAnimators {
		byGestures { scenario ->
			val pages = reset(scenario)
			val lastBack = lastBack(scenario)
			val (width, drawn) = openSheet(scenario, pages)
			EdgeFinger(scenario, fromRight = false).use { finger ->
				finger.moveTo(1 / 3f)
				awaitFollowed(scenario, drawn, 1)
				scenario.onActivity(::reattach)
			}
			// The app, which is told where the sheet is as it moves, makes the value again where it was last told.
			await("the sheet to be back where it rests") { onActivity(scenario) { drawn.last() } == 0f }
			await(scenario, "Pages: $pages", lastBack, sheet = "Sheet: open")
			slideOff(scenario, pages, width, drawn, fromRight = true)
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun theAppTakesTheSheetOverFromABackGestureThatThenGoesNowhere() = withAnimators {
		byGestures { scenario ->
			val pages = reset(scenario)
			val lastBack = lastBack(scenario)
			val (width, drawn) = openSheet(scenario, pages)
			EdgeFinger(scenario, fromRight = true).use { finger ->
				finger.moveTo(1 / 3f)
				awaitFollowed(scenario, drawn, -1)
				scenario.onActivity { click(it, "Slide sheet") }
			}

			// The app closes the sheet once it has slid it off to the right, as back does not.
			await(scenario, "Pages: $pages", lastBack)
			val last = onActivity(scenario) { drawn.filterNotNull().last() }
			assertEquals("the app slid the sheet all the way off to the right before it closed it", width, last, 1f)
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureWhosePageAValueHidesBeforeItEndsGoesNowhere() = withAnimators {
		byGestures { scenario ->
			// Back would go to the page beneath once the veiled page is hidden.
			val pages = reset(scenario) + 1
			scenario.onActivity { click(it, "Open page") }
			scenario.onActivity { click(it, "Veiled page") }
			await(scenario, "Pages: $pages", veiled = "Veiled page: open")
			val lastBack = lastBack(scenario)
			EdgeFinger(scenario, fromRight = false).use { finger ->
				finger.moveTo(1 / 3f)
				await("the veiled page to follow the finger") { (veiledSlid(scenario) ?: 0f) > 0 }
				scenario.onActivity { click(it, "Veil") }
				awaitShown(scenario, VEILED_TEXT, shown = false)
				finger.moveTo(1 / 2f)
			}
			// Had the gesture gone on, the page would slide all the way off and close.
			await("the veiled page to be back where it rests") { veiledSlid(scenario) == 0f }
			await(scenario, "Pages: $pages", lastBack, veiled = "Veiled page: open")
		}
	}

	// A gesture whose value hides the page it slides as it settles has settled before the page is hidden.
	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureThatSlidesItsPageOffAndSoHidesItGoesToIt() = withAnimators {
		byGestures { scenario ->
			val pages = reset(scenario)
			scenario.onActivity { click(it, "Veiled page") }
			await(scenario, "Pages: $pages", veiled = "Veiled page: open")
			EdgeFinger(scenario, fromRight = false).use { finger ->
				finger.moveTo(1 / 3f)
				await("the veiled page to follow the finger") { (veiledSlid(scenario) ?: 0f) > 0 }
			}
			await(scenario, "Pages: $pages", "Last back: veiled page settled")
		}
	}

	@Test
	fun aPageThatAValueHidesTakesNoBack() = withAnimators {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			openVeiledPageAndVeil(scenario)

			back()
			awaitLeft(scenario)
		}
	}

	@Test
	fun aPageThatAValueShowsTakesBack() = withAnimators {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			openVeiledPageAndVeil(scenario)
			// A batch while the page is hidden leaves back to Android.
			scenario.onActivity { click(it, "Hidden page") }
			await(scenario, "Pages: 0", hidden = "Hidden page: open", veiled = "Veiled page: open")
			scenario.onActivity { click(it, "Unveil") }
			awaitShown(scenario, VEILED_TEXT, shown = true)

			back()
			await(scenario, "Pages: 0", "Last back: veiled page at once", hidden = "Hidden page: open")
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureThatSlidesTheCardOffSaysItSettledItAtTheNumberTheAppHasThoughNothingObservesIt() = withAnimators {
		byGestures { scenario ->
			val pages = reset(scenario)
			for (fromRight in listOf(false, true)) {
				val side = if (fromRight) -1 else 1
				val (width, drawn) = openCard(scenario, pages)
				await("the card to slide in") { onActivity(scenario) { drawn.last() } == 0f }
				EdgeFinger(scenario, fromRight).use { finger ->
					finger.moveTo(1 / 3f)
					awaitFollowed(scenario, drawn, side)
				}
				await(scenario, "Pages: $pages", "Last back: card settled at ${if (fromRight) "-1.00" else "1.00"}")
				val last = onActivity(scenario) { drawn.filterNotNull().last() }
				assertEquals("the card was all the way off the side the gesture came from as back closed it", side * width, last, 1f)
			}
		}
	}

	@Test
	fun theBackKeySlidesTheCardOffAndThenClosesIt() = withAnimators {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val pages = reset(scenario)
			val (width, drawn) = openCard(scenario, pages)
			await("the card to slide in") { onActivity(scenario) { drawn.last() } == 0f }
			back()
			await(scenario, "Pages: $pages", "Last back: card at once")
			val last = onActivity(scenario) { drawn.filterNotNull().last() }
			assertEquals("the app slid the card all the way off to the right before it closed it", width, last, 1f)
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureThatStartsWhileTheCardSlidesInMovesNothingAndTheAppSlidesTheCardOff() = withAnimators {
		byGestures { scenario ->
			val pages = reset(scenario)
			// SystemUI cancels an edge swipe that it has not started a back gesture with a long press after the finger went
			// down, which it can be too slow to do while the app animates. Back then goes nowhere, so the test closes the
			// card and tries again.
			repeat(ATTEMPTS) {
				val (width, drawn) = openCard(scenario, pages)
				val finger = EdgeFinger(scenario, fromRight = true)
				finger.use {
					it.moveTo(1 / 3f)
					// The gesture started while the card slid in, so it does not move the card, which slides in all the
					// way under the held finger.
					await("the card to slide in under the held finger") { onActivity(scenario) { drawn.last() } == 0f }
				}
				if (finger.taken) {
					await(scenario, "Pages: $pages", "Last back: card gesture")
					val positions = onActivity(scenario) { drawn.filterNotNull() }
					assertTrue("the gesture from the right never moved the card left: $positions", positions.all { it >= 0f })
					assertEquals("the app slid the card all the way off to the right before it closed it", width, positions.last(), 1f)
					return@byGestures
				}
				scenario.onActivity { click(it, "Card") }
				await(scenario, "Pages: $pages")
			}
			fail("SystemUI started a back gesture with none of $ATTEMPTS edge swipes")
		}
	}

	@Test
	fun theBackKeyClosesTheSheetWithNoSlide() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val pages = reset(scenario)
			val (_, drawn) = openSheet(scenario, pages)
			back()
			await(scenario, "Pages: $pages", "Last back: sheet at once")
			assertEquals("the sheet stood still", listOf(0f), onActivity(scenario) { drawn.filterNotNull().distinct() })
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
	 * Opens the sheet, with [pages] open beneath it, and returns how wide it is and where it is drawn along x, now and in
	 * each frame from then on, or null in a frame without it, which only the main thread reads.
	 */
	private fun openSheet(scenario: ActivityScenario<GpuiActivity>, pages: Int): Pair<Float, List<Float?>> {
		scenario.onActivity { click(it, "Sheet") }
		await(scenario, "Pages: $pages", sheet = "Sheet: open")
		return drawn(scenario, SHEET_TEXT)
	}

	/** Opens the card, as [openSheet] opens the sheet, and returns what [openSheet] does of the card. */
	private fun openCard(scenario: ActivityScenario<GpuiActivity>, pages: Int): Pair<Float, List<Float?>> {
		scenario.onActivity { click(it, "Card") }
		await(scenario, "Pages: $pages", card = "Card: open")
		return drawn(scenario, CARD_TEXT)
	}

	/**
	 * Returns how wide the element that shows [text] is and where it is drawn along x, now and in each frame from then on,
	 * or null in a frame without it, which only the main thread reads.
	 */
	private fun drawn(scenario: ActivityScenario<GpuiActivity>, text: String): Pair<Float, List<Float?>> {
		val drawn = ArrayList<Float?>()
		val width = onActivity(scenario) { activity ->
			val element = element(activity, text)
			drawn.add(element.translationX)
			activity.window.decorView.viewTreeObserver.addOnPreDrawListener {
				drawn.add(elementOrNull(activity, text)?.translationX)
				true
			}
			element.width.toFloat()
		}
		return width to drawn
	}

	/**
	 * Has a back gesture from the right if [fromRight], or else from the left, slide the sheet, which is [width] wide and
	 * drawn where [drawn] says, and checks that back closes it, with [pages] beneath it, once the sheet is all the way off
	 * that side.
	 */
	private fun slideOff(scenario: ActivityScenario<GpuiActivity>, pages: Int, width: Float, drawn: List<Float?>, fromRight: Boolean) {
		val side = if (fromRight) -1 else 1
		EdgeFinger(scenario, fromRight).use { finger ->
			finger.moveTo(1 / 3f)
			awaitFollowed(scenario, drawn, side)
		}
		await(scenario, "Pages: $pages", "Last back: sheet settled")
		val last = onActivity(scenario) { drawn.filterNotNull().last() }
		assertEquals("the sheet was all the way off the side the gesture came from as back closed it", side * width, last, 1f)
	}

	/** Waits until what a gesture slides, drawn where [drawn] says, has been drawn moved toward [side], 1 for the right or -1 for the left. */
	private fun awaitFollowed(scenario: ActivityScenario<GpuiActivity>, drawn: List<Float?>, side: Int) {
		await("what the gesture slides to follow the finger") { (onActivity(scenario) { drawn.lastOrNull() } ?: 0f) * side > 0 }
	}

	/**
	 * Closes every page, opens the veiled page as the only one that takes back, and has a value that the host moves hide it.
	 * Returns once the host has hidden it, with no batch from the app since.
	 */
	private fun openVeiledPageAndVeil(scenario: ActivityScenario<GpuiActivity>) {
		var pages = reset(scenario)
		while (pages > 0) {
			back()
			pages -= 1
			await(scenario, "Pages: $pages")
		}
		scenario.onActivity { click(it, "Veiled page") }
		await(scenario, "Pages: 0", veiled = "Veiled page: open")
		scenario.onActivity { click(it, "Veil") }
		awaitShown(scenario, VEILED_TEXT, shown = false)
	}

	/** Where the veiled page is drawn along x, or null if it is closed. */
	private fun veiledSlid(scenario: ActivityScenario<GpuiActivity>): Float? =
		onActivity(scenario) { elementOrNull(it, VEILED_TEXT)?.translationX }

	/** Waits until the element whose text is [label] is [shown], or hidden. */
	private fun awaitShown(scenario: ActivityScenario<GpuiActivity>, label: String, shown: Boolean) {
		await("$label to be ${if (shown) "shown" else "hidden"}") { onActivity(scenario) { element(it, label).isShown } == shown }
	}

	private fun lastBack(scenario: ActivityScenario<GpuiActivity>): String = texts(scenario) { it.size >= LINES }[LAST_BACK].text

	/**
	 * Runs [test] in an activity on a device that navigates by gestures, once the window has the edges that a back gesture
	 * starts at. A device that navigates by buttons, as CI's emulator does, navigates by gestures for [test] only.
	 */
	private fun byGestures(test: (ActivityScenario<GpuiActivity>) -> Unit) {
		val mode = navigationMode()
		assumeTrue("the device navigates by a mode it can come back to", mode in OVERLAYS)
		assumeTrue("the device can navigate by gestures", OVERLAYS.getValue(GESTURAL) in shell("cmd overlay list"))
		try {
			navigateBy(GESTURAL)
			ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
				await("the window to have the edges that a back gesture starts at") {
					onActivity(scenario) { it.window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.systemGestures()).left > 0 }
				}
				test(scenario)
			}
		} finally {
			navigateBy(mode)
		}
	}

	/**
	 * Turns the guard off and closes the hidden page, the row list, the sheet, the veiled page and
	 * the card if they are not so already, and returns how many pages are open once they are. The app
	 * keeps its pages, its guard, its hidden page, its row list, its sheet, its veiled page and its
	 * card from one test's activity to the next.
	 */
	private fun reset(scenario: ActivityScenario<GpuiActivity>): Int {
		val texts = texts(scenario) { it.size >= LINES }
		if (texts[GUARD].text != "Guard: off") scenario.onActivity { click(it, "Guard") }
		if (texts[HIDDEN].text != "Hidden page: closed") scenario.onActivity { click(it, "Hidden page") }
		if (texts[ROW_LIST].text != "Row list: closed") scenario.onActivity { click(it, "Row list") }
		if (texts[SHEET].text != "Sheet: closed") scenario.onActivity { click(it, "Sheet") }
		if (texts[VEILED].text != "Veiled page: closed") scenario.onActivity { click(it, "Veiled page") }
		if (texts[CARD].text != "Card: closed") scenario.onActivity { click(it, "Card") }
		val lines = texts(scenario) {
			it.size >= LINES &&
				it[GUARD].text == "Guard: off" &&
				it[HIDDEN].text == "Hidden page: closed" &&
				it[ROW_LIST].text == "Row list: closed" &&
				it[SHEET].text == "Sheet: closed" &&
				it[VEILED].text == "Veiled page: closed" &&
				it[CARD].text == "Card: closed"
		}
		return lines[PAGES].text.removePrefix("Pages: ").toInt()
	}

	/** Waits until the app's lines say [pages], [guard], [hidden], [sheet], [veiled] and [card], and [lastBack] if it is not null. */
	private fun await(
		scenario: ActivityScenario<GpuiActivity>,
		pages: String,
		lastBack: String? = null,
		guard: String = "Guard: off",
		hidden: String = "Hidden page: closed",
		sheet: String = "Sheet: closed",
		veiled: String = "Veiled page: closed",
		card: String = "Card: closed",
	) {
		texts(scenario) {
			it.size >= LINES &&
				it[PAGES].text == pages &&
				(lastBack == null || it[LAST_BACK].text == lastBack) &&
				it[GUARD].text == guard &&
				it[HIDDEN].text == hidden &&
				it[SHEET].text == sheet &&
				it[VEILED].text == veiled &&
				it[CARD].text == card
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
		const val LINES = 9
		const val PAGES = 0
		const val LAST_BACK = 1
		const val GUARD = 2
		const val HIDDEN = 3
		const val ROW_LIST = 4
		const val SHEET = 5
		const val SLID = 6
		const val VEILED = 7
		const val CARD = 8

		/** What the sheet shows. */
		const val SHEET_TEXT = "Sheet that back slides off"

		/** What the veiled page shows. */
		const val VEILED_TEXT = "Page behind the veil"

		/** What the card shows. */
		const val CARD_TEXT = "Card that slides in"

		/** How many edge swipes a test makes before it gives up on SystemUI starting a back gesture with one. */
		const val ATTEMPTS = 3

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

/**
 * A finger that touches the screen at its edge on the right if [fromRight], or else on the left, halfway down, as a back
 * gesture starts, and lifts as it closes. Its events reach SystemUI as a user's do.
 */
private class EdgeFinger(private val scenario: ActivityScenario<GpuiActivity>, private val fromRight: Boolean) : AutoCloseable {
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

	/** Whether SystemUI started a back gesture with the finger, once it has lifted. */
	val taken: Boolean
		get() = onActivity(scenario) { cancelled }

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
		scenario.onActivity { it.window.callback = callback }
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
