package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pushes, pops and replaces the numbered screens of the gallery's navigator, each with a button that counts its taps and
 * a note. The navigator shows its top screen and hides the ones under it, which keep what they show.
 */
@RunWith(AndroidJUnit4::class)
class NavigatorTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Test
	fun aPopShowsTheScreenUnderTheTopAsItWas() {
		show { scenario ->
			tap(text(scenario, "Tap screen 1"))
			tap(text(scenario, "Tap screen 1"))
			text(scenario, "Screen 1 tapped 2 times")
			focus(scenario, 1)
			scenario.onActivity { type(it, "kept") }
			until(scenario, "the note on screen 1 to say kept") { note(it, 1).text.toString() == "kept" }

			tap(text(scenario, "Push screen 2"))
			awaitTop(scenario, listOf(1, 2))
			tap(text(scenario, "Pop screen 2"))
			awaitTop(scenario, listOf(1))
			text(scenario, "Screen 1 tapped 2 times")
			check(onActivity(scenario) { note(it, 1).text.toString() } == "kept") { "the note on screen 1 lost its text" }
		}
	}

	@Test
	fun backPopsTheTopScreenUntilOneIsLeft() {
		show { scenario ->
			tap(text(scenario, "Push screen 2"))
			awaitTop(scenario, listOf(1, 2))
			tap(text(scenario, "Push screen 3"))
			awaitTop(scenario, listOf(1, 2, 3))

			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			awaitTop(scenario, listOf(1, 2))
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			awaitTop(scenario, listOf(1))
		}
	}

	@Test
	fun aReplacePutsTheNextScreenInPlaceOfTheTopAndPopToTheFirstUnmountsTheScreensBetween() {
		show { scenario ->
			tap(text(scenario, "Push screen 2"))
			awaitTop(scenario, listOf(1, 2))
			tap(text(scenario, "Replace with screen 3"))
			awaitTop(scenario, listOf(1, 3))
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			awaitTop(scenario, listOf(1))

			for (next in 2..4) {
				tap(text(scenario, "Push screen $next"))
				awaitTop(scenario, (1..next).toList())
			}
			tap(text(scenario, "Pop to the first from 4"))
			awaitTop(scenario, listOf(1))
		}
	}

	@Test
	fun aNoteOnAScreenThatAnotherCoversGivesUpFocusAndTheKeyboardAndAfterAPopNothingHasFocus() {
		show { scenario ->
			focus(scenario, 1)
			until(scenario, "the keyboard to show for the note on screen 1") { keyboardShown(note(it, 1)) }

			tap(text(scenario, "Push screen 2"))
			awaitTop(scenario, listOf(1, 2))
			until(scenario, "the note on screen 1 to give up focus and the keyboard") {
				val note = note(it, 1)
				!note.isFocused && !keyboardShown(note)
			}

			tap(text(scenario, "Pop screen 2"))
			awaitTop(scenario, listOf(1))
			val deadline = SystemClock.uptimeMillis() + 1_000
			while (SystemClock.uptimeMillis() < deadline) {
				check(onActivity(scenario) { it.currentFocus == null && !keyboardShown(note(it, 1)) }) {
					"a view took focus, or the keyboard showed, as a pop showed screen 1"
				}
				SystemClock.sleep(16)
			}
		}
	}

	@Test
	fun aPushScalesTheScreenUpAndFadesItInOverTheOneItCoversOver700MsAndAPopTakesItOut() = withAnimators {
		show { scenario ->
			var started = SystemClock.uptimeMillis()
			tap(text(scenario, "Push screen 2"))
			val entered = midway(scenario, 2, under = 1) { activity ->
				val screen = screen(activity, 2)
				screen != null && screen.scaleX == 1f && screen.alpha == 1f && !title(activity, 1)!!.isShown
			}
			val pushed = SystemClock.uptimeMillis() - started
			check(entered.any(Seen::partway)) { "screen 2 was never seen part of the way in over screen 1: $entered" }
			check(pushed >= MOTION) { "the push took $pushed ms" }

			started = SystemClock.uptimeMillis()
			tap(text(scenario, "Pop screen 2"))
			val left = midway(scenario, 2, under = 1) { activity -> title(activity, 2) == null }
			val popped = SystemClock.uptimeMillis() - started
			check(left.any(Seen::partway)) { "screen 2 was never seen part of the way out over screen 1: $left" }
			check(popped >= MOTION) { "the pop took $popped ms" }
			awaitTop(scenario, listOf(1))
		}
	}

	// Android shows a gesture's progress to a callback from Android 14 on.
	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureScalesTheTopScreenDownOverTheOneUnderItAndPopsItOnceItCompletes() = withAnimators {
		byGestures { scenario ->
			choose(scenario, "Navigator")
			tap(text(scenario, "Push screen 2"))
			awaitTop(scenario, listOf(1, 2))

			EdgeFinger(scenario, fromRight = false).use { finger ->
				finger.moveTo(1 / 3f)
				awaitFollowed(scenario)
			}
			awaitTop(scenario, listOf(1))
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aCancelledBackGestureLeavesTheTopScreenShownAloneAndItStillTakesBack() = withAnimators {
		byGestures { scenario ->
			choose(scenario, "Navigator")
			tap(text(scenario, "Push screen 2"))
			awaitTop(scenario, listOf(1, 2))

			EdgeFinger(scenario, fromRight = true).use { finger ->
				finger.moveTo(1 / 3f)
				awaitFollowed(scenario)
				finger.moveTo(0f)
			}
			until(scenario, "screen 2 to come back alone") { activity ->
				screen(activity, 2)!!.scaleX == 1f && !title(activity, 1)!!.isShown
			}
			awaitTop(scenario, listOf(1, 2))
			instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
			awaitTop(scenario, listOf(1))
		}
	}

	/** Shows the gallery's navigator, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose(scenario, "Navigator")
			awaitTop(scenario, listOf(1))
			check(scenario)
		}
	}

	/**
	 * Waits until the screens [mounted] are mounted and no others, and the last of them is shown alone. A screen that
	 * moves out stays mounted, and takes touches, until it is out.
	 */
	private fun awaitTop(scenario: ActivityScenario<GpuiActivity>, mounted: List<Int>) {
		until(scenario, "screens $mounted to be mounted with screen ${mounted.last()} shown alone") { activity ->
			(1..SCREENS).all { number ->
				val title = title(activity, number)
				(title != null) == (number in mounted) && (title?.isShown == true) == (number == mounted.last())
			}
		}
	}

	/** Waits until a back gesture has scaled screen 2 down, with screen 1 shown under it. */
	private fun awaitFollowed(scenario: ActivityScenario<GpuiActivity>) {
		until(scenario, "the gesture to scale screen 2 down over screen 1") { activity ->
			screen(activity, 2)!!.scaleX < 0.95f && title(activity, 1)!!.isShown
		}
	}

	/**
	 * Waits until [done] holds of the activity, and returns how screen [number] was seen on the way, each time it or screen
	 * [under] changed.
	 */
	private fun midway(scenario: ActivityScenario<GpuiActivity>, number: Int, under: Int, done: (GpuiActivity) -> Boolean): List<Seen> {
		val seen = mutableListOf<Seen>()
		until(scenario, "screen $number to finish moving") { activity ->
			val screen = screen(activity, number)
			if (screen != null) {
				val now = Seen(screen.scaleX, screen.alpha, title(activity, under)!!.isShown)
				if (seen.lastOrNull() != now) seen += now
			}
			done(activity)
		}
		return seen
	}

	/** A moving screen's scale and opacity, and whether the screen under it was shown. */
	private data class Seen(val scale: Float, val alpha: Float, val underShown: Boolean) {
		/** Whether the screen was scaled and faded part of the way between shown and dismissed, over the one under it. */
		val partway: Boolean
			get() = scale > DISMISSED_SCALE && scale < 1f && alpha > 0f && alpha < 1f && underShown
	}

	/** Taps the note on screen [number] and waits until it has focus. */
	private fun focus(scenario: ActivityScenario<GpuiActivity>, number: Int) {
		tap(Text("", onActivity(scenario) { onScreen(note(it, number)) }))
		until(scenario, "the note on screen $number to take focus") { note(it, number).isFocused }
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, text: String): Text =
		texts(scenario) { texts -> texts.any { it.text == text } }.first { it.text == text }

	/** The title of screen [number], if it is mounted. */
	private fun title(activity: GpuiActivity, number: Int): View? = elementOrNull(activity, "Screen $number")

	/** The element of screen [number] that the navigator scales and fades, if the screen is mounted. */
	private fun screen(activity: GpuiActivity, number: Int): View? = title(activity, number)?.parent?.parent as View?

	/** The note on screen [number]. */
	private fun note(activity: GpuiActivity, number: Int): EditText =
		views(activity.findViewById(android.R.id.content)).filterIsInstance<EditText>().single {
			it.hint?.toString() == "Note on screen $number"
		}

	private fun keyboardShown(view: View): Boolean = view.rootWindowInsets.isVisible(WindowInsets.Type.ime())

	/** Waits until [condition] holds of the activity, which is [what]. */
	private fun until(scenario: ActivityScenario<GpuiActivity>, what: String, condition: (GpuiActivity) -> Boolean) =
		await(what) { onActivity(scenario, condition) }

	private companion object {
		/** More screens than any test mounts. */
		const val SCREENS = 6

		/** How long a push or a pop takes, in ms: Navigation 3's. */
		const val MOTION = 700

		/** The scale of a screen that is dismissed all the way: that of Navigation 3's predictive pop. */
		const val DISMISSED_SCALE = 0.7f
	}
}
