package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Reads what each frame lays out of the example's boxes as the host draws it. The app outlives the activities of earlier
 * tests, so a test reads where the boxes are before it moves them.
 */
@RunWith(AndroidJUnit4::class)
class ReflowTest {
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

	/** "Wide" widens the first box over three seconds, and "Narrow" turns it back on its way. */
	@Test
	fun aWidthTurnedBackOnItsWayGoesBackFromWhereItIsAndTheBoxAfterItStaysNextToIt() {
		show(animations = true) { _, activity, frames ->
			narrow(activity, frames)
			val start = onMain { frames.size }
			onMain { click(activity, "Wide") }
			awaitFrame(frames) { it.width > SIZE + (WIDE - SIZE) * 0.1f }
			onMain { click(activity, "Narrow") }
			awaitFrame(frames) { it.width.isNear(SIZE) }

			val shown = onMain { frames.drop(start) }
			val turn = shown.indices.maxBy { shown[it].width }
			val out = shown.take(turn + 1)
			val back = shown.drop(turn)
			val turned = shown[turn].width
			assertTrue("no frame lays the box out as wide as it was going: $shown", turned < WIDE - 0.5f)
			assertTrue("the box widens a frame at a time: $out", out.zipWithNext().all { (a, b) -> b.width >= a.width && b.width - a.width < STEP })
			assertTrue("the box is laid out on its way out: $out", out.count { it.width.isBetween(SIZE, turned) } >= 5)
			assertTrue("the box narrows a frame at a time from where it was turned: $back", back.zipWithNext().all { (a, b) -> b.width <= a.width && a.width - b.width < STEP })
			assertTrue("the box is laid out on its way back: $back", back.count { it.width.isBetween(SIZE, turned) } >= 5)
			val margin = shown.first().margin
			assertTrue("the box after it is laid out next to it in each frame: $shown", shown.all { abs(it.margin - margin) < 1f })
		}
	}

	/** "Half" gives the first box half its row, "Auto" no width of its own, and "Narrow" one in dp again. */
	@Test
	fun aWidthOfAnotherUnitOrToOrFromAutoIsLaidOutAtOnce() {
		show(animations = true) { _, activity, frames ->
			narrow(activity, frames)
			val start = onMain { frames.size }
			onMain { click(activity, "Half") }
			awaitFrame(frames) { it.width.isNear(STAGE / 2) }
			onMain { click(activity, "Auto") }
			awaitFrame(frames) { !it.width.isNear(STAGE / 2) }
			val auto = onMain { frames.last().width }
			onMain { click(activity, "Narrow") }
			awaitFrame(frames) { it.width.isNear(SIZE) }

			val shown = onMain { frames.drop(start) }
			assertTrue("the label is narrower than half the row and wider than the box: $auto", auto.isBetween(SIZE, STAGE / 2))
			assertTrue(
				"each frame lays the box out at one of the widths it is given: $shown",
				shown.all { frame -> listOf(SIZE, STAGE / 2, auto).any { frame.width.isNear(it) } },
			)
		}
	}

	/**
	 * "Pad" pads the padded box over three seconds, from no padding to a fraction of its row, and unpads it, which resets
	 * its padding, on its way. A length of 0 is one in every unit, so the box moves both ways.
	 */
	@Test
	fun aPaddingTakenAwayOnItsWayMovesBackFromWhereItIs() {
		show(animations = true) { _, activity, frames ->
			unpad(activity, frames)
			val start = onMain { frames.size }
			onMain { click(activity, "Pad") }
			awaitFrame(frames) { it.padding > PADDING * 0.1f }
			val clicked = onMain { frames.size }
			onMain { click(activity, "Pad") }
			awaitFrame(frames) { it.padding == 0f }

			val padding = onMain { frames.subList(start, clicked).toList() }
			assertTrue("the padding grows from 0: $padding", padding.all { it.padding < PADDING / 2 })
			val unpadding = onMain { frames.drop(clicked) }
			val peak = unpadding.maxOf { it.padding }
			assertTrue("the padding goes back from where it was: $unpadding", peak < PADDING / 2)
			val back = unpadding.dropWhile { it.padding < peak }
			assertTrue(
				"the padding goes back to 0 on each frame from where it was: $back",
				back.zipWithNext().all { (a, b) -> b.padding <= a.padding } && back.count { it.padding.isBetween(0f, peak) } >= 5,
			)
		}
	}

	@Test
	fun withAnimationsTurnedOffAWidthIsLaidOutAtOnceAndTheAppIsToldOfIt() {
		shell("settings put global animator_duration_scale 0")
		show(animations = false) { scenario, activity, frames ->
			narrow(activity, frames)
			val start = onMain { frames.size }
			onMain { click(activity, "Wide") }
			awaitFrame(frames) { it.width.isNear(WIDE) }
			texts(scenario) { texts -> texts.any { it.text == "Width: ${WIDE.toInt()}.0" } }

			val shown = onMain { frames.drop(start) }
			assertTrue("each frame lays the box out as wide as it was or as it is now: $shown", shown.all { it.width.isNear(SIZE) || it.width.isNear(WIDE) })
		}
	}

	@Test
	fun aPressedBoxMovesItsPaddingToHowItIsPressedAndBack() {
		show(animations = true) { scenario, activity, frames ->
			unpad(activity, frames)
			val box = texts(scenario) { true }.first { it.text == "Padded" }
			val start = onMain { frames.size }
			val down = SystemClock.uptimeMillis()
			touch(box, MotionEvent.ACTION_DOWN, down)
			try {
				awaitFrame(frames) { it.padding.isNear(PRESSED_PADDING) && it.top.isNear(PRESSED_TOP) }
			} finally {
				touch(box, MotionEvent.ACTION_UP, down)
			}
			awaitFrame(frames) { it.padding == 0f && it.top == 0f }

			val shown = onMain { frames.drop(start) }
			val pressed = shown.indexOfFirst { it.padding.isNear(PRESSED_PADDING) }
			assertTrue("the box is padded more on each frame while it is pressed: ${shown.take(pressed + 1)}", shown.take(pressed + 1).count { it.padding.isBetween(0f, PRESSED_PADDING) } >= 5)
			assertTrue("the box is padded less on each frame once it is let go: ${shown.drop(pressed)}", shown.drop(pressed).count { it.padding.isBetween(0f, PRESSED_PADDING) } >= 5)
			assertTrue("the box's top is padded more on each frame while it is pressed: ${shown.take(pressed + 1)}", shown.take(pressed + 1).count { it.top.isBetween(0f, PRESSED_TOP) } >= 5)
			assertTrue("the box's top is padded less on each frame once it is let go: ${shown.drop(pressed)}", shown.drop(pressed).count { it.top.isBetween(0f, PRESSED_TOP) } >= 5)
		}
	}

	/** "Grow" makes the box in the list's row taller, and the box in the overlay wider, over three seconds. */
	@Test
	fun aBoxInAListsRowAndOneInAnOverlayAreLaidOutOnTheirWay() {
		show(animations = true) { _, activity, frames ->
			val grown = onMain { frames.last().rowBox.isNear(WIDE) }
			val (from, to) = if (grown) WIDE to SIZE else SIZE to WIDE
			val start = onMain { frames.size }
			onMain { click(activity, "Grow") }
			awaitFrame(frames) { it.rowBox.isNear(to) && it.overlayBox.isNear(to) }

			val shown = onMain { frames.drop(start) }
			assertTrue("the row's box is laid out on its way: $shown", shown.count { it.rowBox.isBetween(from, to) } >= 5)
			assertTrue("the overlay's box is laid out on its way: $shown", shown.count { it.overlayBox.isBetween(from, to) } >= 5)
		}
	}

	/**
	 * "Shift" takes the margin left of the box after the first one away, which its spring moves to 0 and past it, and the
	 * gap after the padded box with it, which its spring moves to 0 and no further.
	 */
	@Test
	fun aSpringMovesAMarginPast0AndAGapNoFurtherThan0() {
		show(animations = true) { _, activity, frames ->
			if (onMain { !frames.last().margin.isNear(MARGIN) }) {
				onMain { click(activity, "Shift") }
				awaitFrame(frames) { abs(it.margin - MARGIN) < 0.1f && abs(it.gap - MARGIN) < 0.1f }
			}
			val start = onMain { frames.size }
			onMain { click(activity, "Shift") }
			awaitFrame(frames) { it.margin < -0.5f }
			awaitFrame(frames) { abs(it.margin) < 0.1f && abs(it.gap) < 0.1f }

			val shown = onMain { frames.drop(start) }
			assertTrue("the box after the first one overlaps it on the way: $shown", shown.any { it.margin < -0.5f })
			assertTrue(
				"the gap, on the same spring, moves to 0 and no further: $shown",
				shown.count { it.gap.isBetween(0f, MARGIN) } >= 5 && shown.all { it.gap > -0.5f },
			)
		}
	}

	/** "Pad" pads the box while it is held, and takes away how it looks pressed, which it then shows no longer. */
	@Test
	fun aHeldBoxThatNoLongerLooksPressedMovesFromHowItDidToItsOwnPadding() {
		show(animations = true) { scenario, activity, frames ->
			unpad(activity, frames)
			val box = texts(scenario) { true }.first { it.text == "Padded" }
			val down = SystemClock.uptimeMillis()
			touch(box, MotionEvent.ACTION_DOWN, down)
			try {
				awaitFrame(frames) { it.padding.isNear(PRESSED_PADDING) }
				val start = onMain { frames.size }
				onMain { click(activity, "Pad") }
				awaitFrame(frames) { it.padding.isNear(PADDING) }

				val shown = onMain { frames.drop(start) }
				assertTrue(
					"the padding moves from the pressed one to the box's own: $shown",
					shown.all { it.padding > PRESSED_PADDING - 0.5f } && shown.count { it.padding.isBetween(PRESSED_PADDING, PADDING) } >= 5,
				)
			} finally {
				touch(box, MotionEvent.ACTION_UP, down)
			}
		}
	}

	@Test
	fun withAnimationsTurnedOffAHeldBoxThatNoLongerLooksPressedIsLaidOutWithItsOwnPaddingAtOnce() {
		shell("settings put global animator_duration_scale 0")
		show(animations = false) { scenario, activity, frames ->
			unpad(activity, frames)
			val box = texts(scenario) { true }.first { it.text == "Padded" }
			val down = SystemClock.uptimeMillis()
			touch(box, MotionEvent.ACTION_DOWN, down)
			try {
				awaitFrame(frames) { it.padding.isNear(PRESSED_PADDING) && it.top.isNear(PRESSED_TOP) }
				val start = onMain { frames.size }
				onMain { click(activity, "Pad") }
				awaitFrame(frames) { it.padding.isNear(PADDING) && it.top == 0f }

				val shown = onMain { frames.drop(start) }
				assertTrue(
					"each frame lays the box out with the pressed padding or its own: $shown",
					shown.all { it.padding.isNear(PRESSED_PADDING) || it.padding.isNear(PADDING) },
				)
			} finally {
				touch(box, MotionEvent.ACTION_UP, down)
			}
		}
	}

	/**
	 * What a frame laid out, in dp: how wide the first box is, how far right of it the box after it is, how far the
	 * padded box's label is in from its left and down from its top, how far right of the padded box the box after it is,
	 * how tall the box in the list's row is, and how wide the overlay's box is.
	 */
	private data class Shown(
		val width: Float,
		val margin: Float,
		val padding: Float,
		val top: Float,
		val gap: Float,
		val rowBox: Float,
		val overlayBox: Float,
	)

	/**
	 * Shows the app's boxes, once each has been laid out, the window shown and animations turned on or off as the
	 * system's settings were last told, to [check], with the activity and what each frame lays out from then on, from a
	 * frame drawn at once.
	 */
	private fun show(animations: Boolean, check: (ActivityScenario<GpuiActivity>, GpuiActivity, MutableList<Shown>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> LABELS.all { label -> texts.any { it.text == label } } }
			awaitAnimators(animations)
			val frames = ArrayList<Shown>()
			val activity = onActivity(scenario) { it }
			onMain {
				val content = activity.findViewById<View>(android.R.id.content)
				val density = content.resources.displayMetrics.density
				content.viewTreeObserver.addOnPreDrawListener {
					val widened = element(activity, "Widened")
					val after = element(activity, "After")
					val padded = element(activity, "Padded")
					val label = (padded as ViewGroup).getChildAt(0)
					frames.add(
						Shown(
							width = widened.width / density,
							margin = (after.left - widened.right) / density,
							padding = label.left / density,
							top = label.top / density,
							gap = (element(activity, "Gap end").left - padded.right) / density,
							rowBox = (elementOrNull(activity, "Row box")?.height ?: 0) / density,
							overlayBox = (elementOrNull(activity, "Overlay box")?.width ?: 0) / density,
						),
					)
					true
				}
				content.invalidate()
			}
			awaitFrame(frames) { true }
			check(scenario, activity, frames)
		}
	}

	/** Gives the first box its narrow width, if it has another, and waits until a frame lays it out so. */
	private fun narrow(activity: GpuiActivity, frames: List<Shown>) {
		if (onMain { frames.last().width.isNear(SIZE) }) return
		onMain { click(activity, "Narrow") }
		awaitFrame(frames) { it.width.isNear(SIZE) }
	}

	/** Takes the padded box's padding away, if "Pad" has padded it, and waits until a frame lays it out so. */
	private fun unpad(activity: GpuiActivity, frames: List<Shown>) {
		if (onMain { frames.last().padding == 0f }) return
		onMain { click(activity, "Pad") }
		awaitFrame(frames) { it.padding == 0f }
	}

	/** Waits until a frame that [shows] accepts is drawn, and fails if none is in ten seconds. */
	private fun awaitFrame(frames: List<Shown>, shows: (Shown) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onMain { frames.lastOrNull()?.let(shows) == true }) {
			check(SystemClock.uptimeMillis() < deadline) { "no frame showed it: ${onMain { frames.takeLast(5) }}" }
			SystemClock.sleep(16)
		}
	}

	/**
	 * Runs [read] on the main thread and returns what it does. Unlike [onActivity], this does not first wait until the
	 * thread has nothing to do, which it does not have while a layout moves on a device that takes a frame to lay out.
	 */
	private fun <T> onMain(read: () -> T): T {
		var result: T? = null
		InstrumentationRegistry.getInstrumentation().runOnMainSync { result = read() }
		@Suppress("UNCHECKED_CAST")
		return result as T
	}

	/** Whether this length in dp is that of [other], which a whole number of pixels can be only so near. */
	private fun Float.isNear(other: Float): Boolean = abs(this - other) < 0.5f

	private fun Float.isBetween(a: Float, b: Float): Boolean = this > minOf(a, b) + 0.5f && this < maxOf(a, b) - 0.5f

	private companion object {
		/** The labels of the example's boxes and buttons, which are each laid out once the app has shown them. */
		val LABELS = listOf("Widened", "After", "Padded", "Gap end", "Row box", "Overlay box", "Narrow", "Many")

		/** How wide and tall each box is before it grows, in dp, and how wide the first box is when it is wide. */
		const val SIZE = 40f
		const val WIDE = 200f

		/** How wide the first box's row is, in dp. */
		const val STAGE = 300f

		/** The margin of the box after the first one and the gap after the padded box, which "Shift" takes away, in dp. */
		const val MARGIN = 40f

		/**
		 * The left padding that "Pad" gives the padded box, and that it has while it is pressed unless it is padded, in dp: a
		 * tenth and a twentieth of its row.
		 */
		const val PADDING = STAGE / 10
		const val PRESSED_PADDING = STAGE / 20

		/** The top padding that the padded box has while it is pressed unless it is padded, in dp. */
		const val PRESSED_TOP = 12f

		/** More than a tween moves a width in a frame, even one drawn late. */
		const val STEP = 50f
	}
}
