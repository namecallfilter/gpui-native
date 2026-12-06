package io.github.namecallfilter.gpui.examples

import android.animation.ValueAnimator
import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.roundToInt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads what each frame shows of the example's canvases as the host draws them. The app outlives the activities of
 * earlier tests, so a test reads what the canvases show before it changes them.
 */
@RunWith(AndroidJUnit4::class)
class ShapesTest {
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

	@Test
	fun aTurnThereAndBackMovesTheBarsEndsCutsAndColorOnFramesWhileTheAppThreadIsBlocked() {
		show { scenario, frames ->
			val from = barColor(scenario, frames)
			val to = if (from == RED) BLUE else RED
			val woken = woken(scenario)
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) {
				click(it, "Turn")
				click(it, "Block")
			}
			texts(scenario) { texts -> texts.any { it.text == "Woken: ${woken + 1}" } }

			val blocked = onActivity(scenario) { frames.filter { it.woken == woken && it.time > clicked + 200 } }
			assertTrue(
				"the bar is drawn in colors between red and blue while the app is blocked: $blocked",
				blocked.count { it.center.isColorBetween(from, to) } >= 5,
			)
			val arrived = awaitFrame(scenario, frames) { it.center == to }
			assertTrue("the bar gets there as it is drawn at rest: $arrived", arrived.isBarAtRest(to))
			onActivity(scenario) { click(it, "Turn") }
			val back = awaitFrame(scenario, frames) { it.center == from }
			assertTrue("the bar gets back as it is drawn at rest: $back", back.isBarAtRest(from))

			val turned = onActivity(scenario) { frames.filter { it.time > clicked } }
			assertTrue(
				"the bar covers what it covers only on its way between lying and standing: $turned",
				turned.any { Color.alpha(it.aside) > 0x80 },
			)
		}
	}

	@Test
	fun aTurnMovesByTheTransitionTheCanvasHadBeforeTheRenderThatTurnsIt() {
		show { scenario, frames ->
			if (texts(scenario) { true }.any { it.text == "Glide" }) {
				onActivity(scenario) { click(it, "Glide") }
				texts(scenario) { texts -> texts.any { it.text == "Snap" } }
			}
			val from = barColor(scenario, frames)
			val to = if (from == RED) BLUE else RED
			val snapped = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Snap") }
			awaitFrame(scenario, frames) { it.center == to }
			val glided = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Glide") }
			awaitFrame(scenario, frames) { it.center == from }
			// A turn that moved would be on its way for this long.
			SystemClock.sleep(MOVE)

			val snapping = onActivity(scenario) { frames.filter { it.time in snapped until glided } }
			assertTrue(
				"the bar moves by the transition its canvas had when the render that turns it takes that away: $snapping",
				snapping.any { it.center.isColorBetween(from, to) },
			)
			val gliding = onActivity(scenario) { frames.filter { it.time > glided } }
			assertTrue(
				"the bar turns back at once in the render that gives its canvas the transition back: $gliding",
				gliding.all { it.center == to || it.center == from },
			)
		}
	}

	@Test
	fun aShapeThatDoesNotMatchTheOneShownReplacesItAtOnce() {
		show { scenario, frames ->
			val from = barColor(scenario, frames)
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Star") }
			awaitFrame(scenario, frames) { it.center == GOLD }

			val changed = onActivity(scenario) { frames.filter { it.time > clicked } }
			assertTrue(
				"each frame shows the bar or the star: $changed",
				changed.all { it.center == from && it.aside == Color.TRANSPARENT || it.center == GOLD && it.aside == GOLD },
			)
		}
	}

	@Test
	fun aShapeThatDoesNotMatchTheOneMovingStopsItAndReplacesItAtOnce() {
		show { scenario, frames ->
			val from = barColor(scenario, frames)
			val to = if (from == RED) BLUE else RED
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) {
				click(it, "Turn")
				click(it, "Block")
			}
			// The app reads this click once the block ends, about halfway through the turn.
			SystemClock.sleep(300)
			onActivity(scenario) { click(it, "Star") }
			awaitFrame(scenario, frames) { it.center == GOLD }
			// A turn that went on moving would be on its way for no longer than this.
			SystemClock.sleep(MOVE)

			val shown = onActivity(scenario) { frames.filter { it.time > clicked } }
			val starred = shown.indexOfFirst { it.center == GOLD }
			assertTrue(
				"the bar is on its way when the star replaces it: $shown",
				starred > 0 && shown[starred - 1].center.isColorBetween(from, to),
			)
			val after = shown.drop(starred)
			assertTrue(
				"each frame from the star's first shows the star: $after",
				after.all { it.center == GOLD && it.aside == GOLD },
			)
		}
	}

	@Test
	fun aDrawingMadeAtAnotherSizeReplacesTheOneShownAtOnce() {
		show { scenario, frames ->
			val narrow = awaitFrame(scenario, frames) { it.boxLeft == GREEN }.boxWidth < 150
			val width = if (narrow) 200 else 100
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Stretch") }
			awaitFrame(scenario, frames) { it.boxWidth == width && it.boxLeft == GREEN }
			// A drawing moved from the one made at the old width would be on its way for this long.
			SystemClock.sleep(MOVE + 200)

			val stretched = onActivity(scenario) { frames.filter { it.time > clicked && it.boxWidth == width } }
			assertTrue(
				"each frame at the new width shows the box's left half filled and its right half not: $stretched",
				stretched.all { it.boxLeft == GREEN && it.boxRight == Color.TRANSPARENT },
			)
		}
	}

	@Test
	fun aDrawingMadeAtAnotherHeightReplacesTheOneShownAtOnce() {
		show { scenario, frames ->
			val short = awaitFrame(scenario, frames) { it.boxLeft == GREEN }.boxHeight < 60
			val height = if (short) 80 else 40
			// The canvas fills its left half for its top 40 dp, which is all of the short box and half of the tall one.
			val low = if (short) Color.TRANSPARENT else GREEN
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Grow") }
			// Until the drawing made at the new height comes, the one made at the old height is drawn scaled to it.
			val grown = awaitFrame(scenario, frames) { it.boxHeight == height && it.boxLeft == GREEN && it.boxLow == low }
			assertTrue(
				"the drawing made at the new height is drawn sooner than one moved from the old would be: ${grown.time - clicked} ms",
				grown.time - clicked < MOVE,
			)
		}
	}

	@Test
	fun aDrawingThatChangesItsClipMoveGradientDashesAndQuadStillMoves() {
		show { scenario, frames ->
			val from = awaitFrame(scenario, frames) { it.tile == RED || it.tile == BLUE }.tile
			val to = if (from == RED) BLUE else RED
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Shift") }
			awaitFrame(scenario, frames) { it.tile == to }

			// A drawing that did not match the one shown, as it would if any of those were taken for its structure,
			// would replace it at once.
			val shifted = onActivity(scenario) { frames.filter { it.time > clicked } }
			assertTrue(
				"the tile's quad is drawn in colors between red and blue on its way: $shifted",
				shifted.count { it.tile.isColorBetween(from, to) } >= 5,
			)
		}
	}

	@Test
	fun aNodeAddedWithNoPropsTakesNoTransitionAwayFromTheBar() {
		show { scenario, frames ->
			val from = barColor(scenario, frames)
			val to = if (from == RED) BLUE else RED
			val views = onActivity(scenario) { count(it.findViewById(android.R.id.content)) }
			onActivity(scenario) { click(it, "Space") }
			texts(scenario, { count(it.findViewById(android.R.id.content)) > views }) { true }

			// The bar's canvas is the first node whose props change after the empty box is added.
			val turned = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Turn") }
			awaitFrame(scenario, frames) { it.center == to }
			val back = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Turn") }
			awaitFrame(scenario, frames) { it.center == from }

			val there = onActivity(scenario) { frames.filter { it.time in turned until back } }
			assertTrue("the bar moves on its way there: $there", there.count { it.center.isColorBetween(from, to) } >= 5)
			val again = onActivity(scenario) { frames.filter { it.time > back } }
			assertTrue("the bar moves on its way back: $again", again.count { it.center.isColorBetween(from, to) } >= 5)
		}
	}

	@Test
	fun aSpringThatTakesAWidthALengthOrASizePastNothingHasItHeldAtNothing() {
		show { scenario, frames ->
			if (texts(scenario) { true }.any { it.text == "Swell" }) {
				onActivity(scenario) { click(it, "Swell") }
				SystemClock.sleep(SPRING)
			}
			val clicked = SystemClock.uptimeMillis()
			onActivity(scenario) { click(it, "Shrink") }
			SystemClock.sleep(SPRING)

			val shrunk = onActivity(scenario) { frames.filter { it.time > clicked } }
			assertTrue(
				"the blue line is not drawn on the frames where the spring takes its width below nothing: ${shrunk.map { Integer.toHexString(it.line) }}",
				shrunk.count { it.line == Color.TRANSPARENT } >= 3,
			)
			val past = shrunk.filter { listOf(it.pastDash, it.beforeQuad, it.besideBox, it.beforeClip).any { color -> color != Color.TRANSPARENT } }
			assertTrue(
				"nothing is drawn past where the dash reaches, before the corner the quad shrinks to, beside the box or before the clip: $past",
				past.isEmpty(),
			)
			assertTrue(
				"the line whose dashes and gaps the spring takes below nothing together is drawn solid, as GPUI draws a line whose dashes are all of no length: ${shrunk.map { it.zeroDash.map(Integer::toHexString) }}",
				shrunk.any { frame -> frame.zeroDash.all { it == RED } },
			)
			assertEquals("the blue line is drawn 1 dp wide once the spring is at rest", BLUE, shrunk.last().line)
		}
	}

	/** What a frame showed of the canvases, and how many times the app had woken from being blocked. */
	private data class Shown(
		val time: Long,
		/** The color in the middle of the shape's canvas, which every shape covers. */
		val center: Int,
		/** The color at (20, 40) dp in the shape's canvas, which the star covers, and the bar only on its way between lying and standing. */
		val aside: Int,
		/** The color at (50, 90) dp, which the standing bar covers, and neither the lying one nor the star. */
		val tip: Int,
		/** The color at (80, 50) dp, which the lying bar would cover if it were drawn whole, and no shape covers. */
		val far: Int,
		/** The color at (50, 5) dp, which the standing bar would cover if it were drawn whole. */
		val top: Int,
		/** The width and the height of the box's canvas, in dp. */
		val boxWidth: Int,
		val boxHeight: Int,
		/** The colors 20 dp down, a quarter and three quarters of the way across the box's canvas. */
		val boxLeft: Int,
		val boxRight: Int,
		/** The color a quarter of the way across the box's canvas and three quarters of the way down. */
		val boxLow: Int,
		/** The color at (70, 17) dp in the tile's canvas, which its quad covers however it is shifted. */
		val tile: Int,
		/** The color at (50, 5) dp in the spring's canvas, the middle of its blue line. */
		val line: Int,
		/** The color at (80, 17) dp, on the red line past where its dash reaches. */
		val pastDash: Int,
		/** The colors at x = 12, 30, 55 and 80 dp along the red line whose dashes and gaps shrink together. */
		val zeroDash: List<Int>,
		/** The color at (22, 40) dp, up and to the left of the corner that the green quad shrinks to. */
		val beforeQuad: Int,
		/** The color at (73, 50) dp, just left of the box with the black border. */
		val besideBox: Int,
		/** The color at (47, 67) dp, on the gold strip just left of where it is clipped. */
		val beforeClip: Int,
		val woken: Int,
	)

	/** Shows the example, records each frame it draws, and runs [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>, MutableList<Shown>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Stretch" } }
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (!ValueAnimator.areAnimatorsEnabled()) {
				check(SystemClock.uptimeMillis() < deadline) { "animations are still off" }
				SystemClock.sleep(16)
			}
			val frames = ArrayList<Shown>()
			onActivity(scenario) { activity ->
				val (shape, spring, box, tile) = canvases(activity)
				val woken = find(activity.findViewById(android.R.id.content)) { it.text()?.startsWith("Woken: ") == true }!!
				val density = box.resources.displayMetrics.density
				shape.viewTreeObserver.addOnPreDrawListener {
					val boxWidth = (box.width / density).roundToInt()
					val boxHeight = (box.height / density).roundToInt()
					val boxDrawn = Drawn(box)
					val shapeDrawn = Drawn(shape)
					val springDrawn = Drawn(spring)
					frames.add(
						Shown(
							time = SystemClock.uptimeMillis(),
							center = shapeDrawn.at(50, 50),
							aside = shapeDrawn.at(20, 40),
							tip = shapeDrawn.at(50, 90),
							far = shapeDrawn.at(80, 50),
							top = shapeDrawn.at(50, 5),
							boxWidth = boxWidth,
							boxHeight = boxHeight,
							boxLeft = boxDrawn.at(boxWidth / 4, 20),
							boxRight = boxDrawn.at(boxWidth * 3 / 4, 20),
							boxLow = boxDrawn.at(boxWidth / 4, boxHeight * 3 / 4),
							tile = Drawn(tile).at(70, 17),
							line = springDrawn.at(50, 5),
							pastDash = springDrawn.at(80, 17),
							zeroDash = springDrawn.at(12 to 27, 30 to 27, 55 to 27, 80 to 27),
							beforeQuad = springDrawn.at(22, 40),
							besideBox = springDrawn.at(73, 50),
							beforeClip = springDrawn.at(47, 67),
							woken = woken.text()!!.removePrefix("Woken: ").toInt(),
						),
					)
					true
				}
				// The screen is drawn again only once something on it changes.
				shape.invalidate()
			}
			check(scenario, frames)
		}
	}

	/** The color of the bar, once a frame shows it at rest: the star, if it is shown, is changed to the bar first. */
	private fun barColor(scenario: ActivityScenario<GpuiActivity>, frames: List<Shown>): Int {
		val shown = awaitFrame(scenario, frames) { it.center == RED || it.center == BLUE || it.center == GOLD }
		if (shown.center != GOLD) return shown.center
		onActivity(scenario) { click(it, "Star") }
		return awaitFrame(scenario, frames) { it.center == RED }.center
	}

	/**
	 * Whether this frame shows the bar of [color] as it is drawn at rest: the red one lying and cut short at its right, and
	 * the blue one standing and cut short at its top.
	 */
	private fun Shown.isBarAtRest(color: Int): Boolean = center == color && aside == Color.TRANSPARENT &&
		far == Color.TRANSPARENT && tip == (if (color == BLUE) BLUE else Color.TRANSPARENT) &&
		top == Color.TRANSPARENT

	private fun woken(scenario: ActivityScenario<GpuiActivity>): Int =
		texts(scenario) { true }.first { it.text.startsWith("Woken: ") }.text.removePrefix("Woken: ").toInt()

	/** The first view in [view] or in its children that is [wanted], depth first. */
	private fun find(view: View, wanted: (View) -> Boolean): View? = when {
		wanted(view) -> view
		view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), wanted) }
		else -> null
	}

	private fun View.text(): String? = createAccessibilityNodeInfo().text?.toString()

	/** How many views [view] and the views in it are. */
	private fun count(view: View): Int = 1 + if (view is ViewGroup) (0 until view.childCount).sumOf { count(view.getChildAt(it)) } else 0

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
		/** How long the canvases' drawings take to move, in milliseconds. */
		const val MOVE = 2000L

		/** How long the spring's canvas takes to come to rest after "Shrink" or "Swell" at most, in milliseconds. */
		const val SPRING = 4500L

		/** The shifts of a color's red, green and blue. */
		val CHANNELS = listOf(16, 8, 0)

		val RED = 0xffff0000.toInt()
		val BLUE = 0xff0000ff.toInt()
		val GOLD = 0xffffcc00.toInt()
		val GREEN = 0xff00aa00.toInt()
	}
}
