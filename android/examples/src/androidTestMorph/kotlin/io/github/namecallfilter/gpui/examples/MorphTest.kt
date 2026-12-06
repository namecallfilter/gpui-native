package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads what each frame shows of the example's canvases as their looping values move them on the host. The app
 * outlives the activities of earlier tests, so a test reads which shape is last before it changes it.
 */
@RunWith(AndroidJUnit4::class)
class MorphTest {
	@Test
	fun theRingSweepsAndTheShapeMorphsThroughItsThreeShapesWhileTheAppThreadIsBlocked() {
		show { scenario, frames ->
			last(scenario, "Star")
			val woken = woken(scenario)
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Block") }
			texts(scenario) { texts -> texts.any { it.text == "Woken: ${woken + 1}" } }

			val blocked = onActivity(scenario) { frames.filter { it.woken == woken && it.time > clicked + 200 } }
			assertTrue(
				"the ring is drawn swept to three or more of its stages while the app is blocked: $blocked",
				blocked.map { it.swept }.toSet().size >= 3,
			)
			// The ring covers that point for over a quarter of each loop, and would for a fiftieth if it were not whole
			// past its last stop.
			assertTrue(
				"the ring is drawn whole past its last stop, in a tenth of the frames or more, while the app is blocked: $blocked",
				blocked.isNotEmpty() && blocked.count { it.closed } * 10 >= blocked.size,
			)
			// The ring covers none of its points for over a quarter of each loop, and would for a thirtieth if it were
			// not empty before its first stop.
			assertTrue(
				"the ring is drawn empty before its first stop, in a tenth of the frames or more, while the app is blocked: $blocked",
				blocked.count { it.swept == 0 } * 10 >= blocked.size,
			)
			val steps = blocked.zipWithNext { before, after -> after.swept - before.swept }
			assertTrue(
				"the ring is drawn swept further than the frame before more often than less: $blocked",
				steps.count { it > 0 } > steps.count { it < 0 },
			)
			assertTrue(
				"the shape is drawn on its way from the circle to the square while the app is blocked: $blocked",
				blocked.any { it.center.isColorBetween(RED, GREEN) },
			)
			assertTrue(
				"the shape is drawn on its way from the square to the triangle while the app is blocked: $blocked",
				blocked.any { it.center.isColorBetween(GREEN, BLUE) },
			)
			assertTrue(
				"the shape reaches the square's corner while the app is blocked: $blocked",
				blocked.any { it.corner != Color.TRANSPARENT },
			)
		}
	}

	@Test
	fun aShapeThatDoesNotMatchTheSquareReplacesItWhereTheEasingBetweenThemIsHalfway() {
		show { scenario, frames ->
			last(scenario, "Triangle")
			val starred = awaitFrame(scenario, frames) { it.center == GOLD }.time
			// The shape goes there and back a whole number of times in this long, wherever it starts, so it is as long
			// at each part of the way as at any other.
			SystemClock.sleep(LOOPS * CYCLE)

			val shown = onActivity(scenario) { frames.filter { it.time >= starred && it.time < starred + LOOPS * CYCLE } }
			assertTrue(
				"no frame shows a color between the square's and the star's: $shown",
				shown.none { it.center.isColorBetween(GREEN, GOLD) },
			)
			// An ease-in is halfway about two thirds of the way along, so the square shows for about twice as long. A
			// frame is on the screen until the next one.
			val held = shown.zipWithNext { frame, next -> frame to next.time - frame.time }
			val squares = held.filter { (frame) -> frame.center == GREEN && frame.corner == GREEN }.sumOf { it.second }
			val stars = held.filter { (frame) -> frame.center == GOLD && frame.corner == Color.TRANSPARENT }.sumOf { it.second }
			assertTrue(
				"the square is drawn for the first two thirds or so of the way between it and the star: $squares ms of the square, $stars ms of the star in $shown",
				stars > 0 && squares >= stars * 1.4 && squares <= stars * 3,
			)
			assertTrue(
				"the shape still moves from the circle to the square: $shown",
				shown.any { it.center.isColorBetween(RED, GREEN) },
			)
		}
	}

	/** What a frame showed of the canvases, and how many times the app had woken from being blocked. */
	private data class Shown(
		val time: Long,
		/** How many of the points a quarter of the way apart around the ring, from near its top, the ring covers. */
		val swept: Int,
		/** Whether the ring covers the point just before its top, where it ends, which it does only once it is whole. */
		val closed: Boolean,
		/** The color in the middle of the shape's canvas, which every shape covers. */
		val center: Int,
		/** The color at (8, 8) dp in the shape's canvas, which the square covers and no other shape does. */
		val corner: Int,
		val woken: Int,
	)

	/** Shows the example, records each frame it draws, and runs [check] with animations on. */
	private fun show(check: (ActivityScenario<GpuiActivity>, MutableList<Shown>) -> Unit) = ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
		withAnimators {
			texts(scenario) { texts -> texts.any { it.text == "Block" } }
			val frames = ArrayList<Shown>()
			onActivity(scenario) { activity ->
				val (ring, shape) = canvases(activity)
				val woken = find(activity.findViewById(android.R.id.content)) { it.text()?.startsWith("Woken: ") == true }!!
				shape.viewTreeObserver.addOnPreDrawListener {
					val ringDrawn = Drawn(ring)
					val shapeDrawn = Drawn(shape)
					frames.add(
						Shown(
							time = SystemClock.uptimeMillis(),
							swept = ringDrawn.at(65 to 13, 90 to 50, 50 to 90, 10 to 50).count { it != Color.TRANSPARENT },
							closed = ringDrawn.at(40, 11) != Color.TRANSPARENT,
							center = shapeDrawn.at(50, 50),
							corner = shapeDrawn.at(8, 8),
							woken = woken.text()!!.removePrefix("Woken: ").toInt(),
						),
					)
					true
				}
			}
			check(scenario, frames)
		}
	}

	/** Has the shape end in the triangle, if [button] is "Star", or the star, if it is "Triangle". */
	private fun last(scenario: ActivityScenario<GpuiActivity>, button: String) {
		if (texts(scenario) { true }.none { it.text == button }) {
			onActivity(scenario) { click(it, if (button == "Star") "Triangle" else "Star") }
			texts(scenario) { texts -> texts.any { it.text == button } }
		}
	}

	private fun woken(scenario: ActivityScenario<GpuiActivity>): Int =
		texts(scenario) { true }.first { it.text.startsWith("Woken: ") }.text.removePrefix("Woken: ").toInt()

	/** The first view in [view] or in its children that is [wanted], depth first. */
	private fun find(view: View, wanted: (View) -> Boolean): View? = when {
		wanted(view) -> view
		view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), wanted) }
		else -> null
	}

	private fun View.text(): String? = createAccessibilityNodeInfo().text?.toString()

	/** The last frame drawn, once it is one that [shows] accepts, and fails if none is in ten seconds. */
	private fun awaitFrame(scenario: ActivityScenario<GpuiActivity>, frames: List<Shown>, shows: (Shown) -> Boolean): Shown {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			onActivity(scenario) { frames.lastOrNull()?.takeIf(shows) }?.let { return it }
			check(SystemClock.uptimeMillis() < deadline) { "no frame showed it: ${onActivity(scenario) { frames.takeLast(5) }}" }
			SystemClock.sleep(16)
		}
	}

	private fun Int.channel(shift: Int): Int = (this shr shift) and 0xff

	/**
	 * Whether this opaque color is on its way from [a] to [b]: each of its red, green and blue that differs between the
	 * two is strictly between them, and each that does not is the same.
	 */
	private fun Int.isColorBetween(a: Int, b: Int): Boolean = Color.alpha(this) == 0xff &&
		CHANNELS.all {
			val (low, high) = minOf(a.channel(it), b.channel(it)) to maxOf(a.channel(it), b.channel(it))
			if (low == high) channel(it) == low else channel(it) in (low + 1) until high
		}

	private companion object {
		/** How long the shape takes from the circle to the last shape and back, in milliseconds. */
		const val CYCLE = 2000L

		/** How many times the star test has the shape go there and back. */
		const val LOOPS = 4

		/** The shifts of a color's red, green and blue. */
		val CHANNELS = listOf(16, 8, 0)

		val RED = 0xffff0000.toInt()
		val GREEN = 0xff00aa00.toInt()
		val BLUE = 0xff0000ff.toInt()
		val GOLD = 0xffffcc00.toInt()
	}
}
