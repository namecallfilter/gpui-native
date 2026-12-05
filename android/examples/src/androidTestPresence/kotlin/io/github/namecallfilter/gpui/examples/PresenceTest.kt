package io.github.namecallfilter.gpui.examples

import android.animation.ValueAnimator
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads what each frame shows of the example's cards as the host draws them. The app outlives the activities of earlier
 * tests, so a test reads how many cards have been added before it adds one.
 */
@RunWith(AndroidJUnit4::class)
class PresenceTest {
	/** The system's animator duration scale before the test, which it puts back after. */
	private lateinit var scale: String

	@Before
	fun letAnimationsRun() {
		scale = shell("settings get global animator_duration_scale").trim()
		shell("settings put global animator_duration_scale 1")
	}

	@After
	fun restoreAnimations() {
		shell(if (scale == "null") "settings delete global animator_duration_scale" else "settings put global animator_duration_scale $scale")
	}

	/** A new Activity is sent the whole screen, which runs no entrance, whether or not the app has rendered before. */
	@Test
	fun eachCardIsDrawnAsItIsFromTheFirstFrameOfAnActivity() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val frames = ArrayList<List<Card>>()
			onActivity(scenario) { activity ->
				val content = activity.findViewById<View>(android.R.id.content)
				content.viewTreeObserver.addOnPreDrawListener {
					frames.add(cards(content).map { card(it) })
					true
				}
			}
			val added = added(scenario)
			awaitFrames(scenario, frames, 30)

			val shown = onActivity(scenario) { frames.filter { it.isNotEmpty() } }
			assertTrue("the cards are drawn: $shown", shown.isNotEmpty() && shown.last().size == minOf(added, SHOWN))
			assertTrue("each card is drawn as it is in each frame: $shown", shown.flatten().all { it.isAtRest() })
		}
	}

	@Test
	fun anAddedCardRisesAndFadesInFromRedToItsOwnBlue() {
		show(animations = true) { scenario, frames, card ->
			onActivity(scenario) { click(it, "Add") }
			awaitFrame(scenario, frames) { it.card?.isAtRest() == true }

			val entering = onActivity(scenario) { frames.mapNotNull { it.card } }
			val first = entering.first()
			assertTrue("card $card starts from its entrance: $entering", first.alpha < 0.1f && abs(first.y - RISE) < 2f)
			assertTrue("card $card starts red: $entering", first.color.isNear(RED, 16))
			assertTrue(
				"card $card is drawn on its way: $entering",
				entering.count { it.alpha > 0.05f && it.alpha < 0.95f && it.y.isBetween(0f, RISE) } >= 5,
			)
			assertTrue(
				"card $card rises and fades in, frame after frame: $entering",
				entering.zipWithNext().all { (earlier, later) -> later.alpha >= earlier.alpha && later.y <= earlier.y },
			)
		}
	}

	@Test
	fun anAddedCardEntersOnFramesWhileTheAppThreadIsBlocked() {
		show(animations = true) { scenario, frames, card ->
			val woken = woken(scenario)
			onActivity(scenario) { click(it, "Add and block") }
			texts(scenario) { texts -> texts.any { it.text == "Woken: ${woken + 1}" } }

			val blocked = onActivity(scenario) { frames.filter { it.woken == woken }.mapNotNull { it.card } }
			assertTrue("card $card is drawn on its way while the app is blocked: $blocked", blocked.count { it.alpha > 0.05f && it.alpha < 0.95f } >= 5)
			assertTrue("card $card gets where it goes while the app is blocked: $blocked", blocked.any { it.isAtRest() })
		}
	}

	@Test
	fun withAnimationsTurnedOffAnAddedCardIsDrawnAsItIsAtOnce() {
		shell("settings put global animator_duration_scale 0")
		show(animations = false) { scenario, frames, card ->
			onActivity(scenario) { click(it, "Add") }
			awaitFrame(scenario, frames) { it.card != null }
			// Long enough for an entrance to be seen, if one were run.
			SystemClock.sleep(300)

			val shown = onActivity(scenario) { frames.mapNotNull { it.card } }
			assertTrue("card $card is drawn as it is in each frame: $shown", shown.all { it.isAtRest() })
		}
	}

	/** How a card was drawn: its opacity, how far below where it is laid out in dp, and its color. */
	private data class Card(val alpha: Float, val y: Float, val color: Int) {
		fun isAtRest(): Boolean = alpha == 1f && y == 0f && color == BLUE
	}

	/** What a frame showed: the card that the test adds, if it is drawn, and what "Woken" said. */
	private data class Shown(val card: Card?, val woken: Int)

	/**
	 * Shows the app, once laid out with the window shown and animations turned on or off as the system's settings were
	 * last told, to [check], with what each frame shows from then on of the card that is added next, and its number.
	 */
	private fun show(animations: Boolean, check: (ActivityScenario<GpuiActivity>, MutableList<Shown>, Int) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val card = added(scenario) + 1
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (ValueAnimator.areAnimatorsEnabled() != animations) {
				check(SystemClock.uptimeMillis() < deadline) { "animations are still ${if (animations) "off" else "on"}" }
				SystemClock.sleep(16)
			}
			val frames = ArrayList<Shown>()
			onActivity(scenario) { activity ->
				val content = activity.findViewById<View>(android.R.id.content)
				val woken = find(content) { it.text()?.startsWith("Woken: ") == true }!!
				content.viewTreeObserver.addOnPreDrawListener {
					val shown = elementOrNull(activity, "Card $card")?.let(::card)
					frames.add(Shown(shown, woken.text()!!.removePrefix("Woken: ").toInt()))
					true
				}
			}
			check(scenario, frames, card)
		}
	}

	private fun card(view: View): Card {
		val density = view.resources.displayMetrics.density
		return Card(view.alpha, view.translationY / density, Drawn(view).at(20, 20))
	}

	/** The views of the cards in [content], which are the children of the row they are in. */
	private fun cards(content: View): List<View> {
		val first = find(content) { it.text()?.startsWith("Card ") == true } ?: return emptyList()
		val row = first.parent.parent as ViewGroup
		return (0 until row.childCount).map { row.getChildAt(it) }
	}

	/** How many cards "Added" says have been added, once the app shows it. */
	private fun added(scenario: ActivityScenario<GpuiActivity>): Int =
		texts(scenario) { texts -> texts.any { it.text.startsWith("Added: ") } }
			.first { it.text.startsWith("Added: ") }.text.removePrefix("Added: ").toInt()

	private fun woken(scenario: ActivityScenario<GpuiActivity>): Int =
		texts(scenario) { true }.first { it.text.startsWith("Woken: ") }.text.removePrefix("Woken: ").toInt()

	/** Waits until a frame that [shows] accepts is drawn, and fails if none is in ten seconds. */
	private fun awaitFrame(scenario: ActivityScenario<GpuiActivity>, frames: List<Shown>, shows: (Shown) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario) { frames.lastOrNull()?.let(shows) == true }) {
			check(SystemClock.uptimeMillis() < deadline) { "no frame showed it: ${onActivity(scenario) { frames.takeLast(5) }}" }
			SystemClock.sleep(16)
		}
	}

	/** Waits until [count] frames are drawn, and fails if they are not in ten seconds. */
	private fun awaitFrames(scenario: ActivityScenario<GpuiActivity>, frames: List<*>, count: Int) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (onActivity(scenario) { frames.size } < count) {
			check(SystemClock.uptimeMillis() < deadline) { "only ${onActivity(scenario) { frames.size }} frames were drawn" }
			// Something must ask for frames, as no motion does.
			onActivity(scenario) { it.findViewById<View>(android.R.id.content).invalidate() }
			SystemClock.sleep(16)
		}
	}

	/** The first view in [view] or in its children that is [wanted], depth first. */
	private fun find(view: View, wanted: (View) -> Boolean): View? = when {
		wanted(view) -> view
		view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), wanted) }
		else -> null
	}

	private fun View.text(): String? = createAccessibilityNodeInfo().text?.toString()

	private fun Float.isBetween(a: Float, b: Float): Boolean = this > minOf(a, b) + 0.5f && this < maxOf(a, b) - 0.5f

	/** Whether each of this color's red, green and blue is within [tolerance] of that of [other]. */
	private fun Int.isNear(other: Int, tolerance: Int): Boolean =
		listOf(16, 8, 0).all { abs((this shr it and 0xff) - (other shr it and 0xff)) <= tolerance }

	private companion object {
		/** How far below where it is laid out a card's entrance starts it, in dp. */
		const val RISE = 24f

		/** How many of the cards added last the row holds. */
		const val SHOWN = 5

		val RED = 0xffc03030.toInt()
		val BLUE = 0xff3b6ea5.toInt()
	}
}
