package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.roundToInt

/** The width in dp of a card in `examples/lanes` and the gap after it. */
private const val CARD = 128f

/** The height in dp of the strip of cards. */
private const val STRIP = 96f

/** The margin in dp around a tile or a note. */
private const val TILE_MARGIN = 4f

/** The height in dp of each tile, and each note, by its number. */
private val TILE_HEIGHTS = floatArrayOf(40f, 60f, 80f, 100f)

private const val LANES = 3

@RunWith(AndroidJUnit4::class)
class LanesTest {
	@Test
	fun theStripLaysItsCardsOutSideBySideAndScrollsSideways() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val card = dp(scenario, CARD)
			val start = atStart(scenario, ::strip)
			assertEquals((0 until start.size).toList(), start.map { it.index })
			for (slot in start) {
				assertEquals("Card ${slot.index}", slot.label)
				assertEquals("the left of card ${slot.index}", slot.index * card, slot.left)
				assertEquals("card ${slot.index} is as wide as it is", card, slot.right - slot.left)
				assertEquals("card ${slot.index} takes the strip's height", dp(scenario, STRIP), slot.bottom - slot.top)
			}
			val views = onActivity(scenario) { strip(it).childCount }
			assertTrue("the strip has $views views for its thousand cards", views < 30)

			scenario.onActivity { strip(it).scrollBy(20_000, 0) }

			val moved = shown(scenario, ::strip) { it.first().index > 0 }
			sideBySide(moved, card)
		}
	}

	@Test
	fun theGridFillsItsLanesALineAtATimeAndEachLineIsAsTallAsItsTallestTile() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val start = atStart(scenario, ::grid)
			val width = onActivity(scenario) { grid(it).width }
			lines(scenario, start, width, fromLeft = true)

			scenario.onActivity { grid(it).scrollBy(0, 20_000) }

			val moved = shown(scenario, ::grid) { it.first().index > 0 }
			lines(scenario, moved, width, fromLeft = true)
		}
	}

	@Test
	fun theStaggeredGridPutsEachNoteInTheLaneThatEndsNearestTheTop() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val width = onActivity(scenario) { masonry(it).width }
			staggered(scenario, atStart(scenario, ::masonry), width, fromLeft = true)

			scenario.onActivity { masonry(it).scrollBy(0, 20_000) }

			val moved = shown(scenario, ::masonry) { it.first().index > 0 }
			stacked(scenario, moved, width, fromLeft = true)
			val views = onActivity(scenario) { masonry(it).childCount }
			assertTrue("the staggered grid has $views views for its thousand notes", views < 40)
		}
	}

	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
	@Test
	fun theListsStartAtTheRightInAnAppShownFromRightToLeft() = inArabic {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val card = dp(scenario, CARD)
			val strip = atStart(scenario, ::strip)
			val stripWidth = onActivity(scenario) { strip(it).width }
			for (slot in strip) {
				assertEquals("the right of card ${slot.index}", stripWidth - slot.index * card, slot.right)
			}
			val width = onActivity(scenario) { grid(it).width }
			lines(scenario, atStart(scenario, ::grid), width, fromLeft = false)
			staggered(scenario, atStart(scenario, ::masonry), width, fromLeft = false)
		}
	}

	/** Where a list has the slot of the item [index], in pixels in the list, what it shows and the height of that. */
	private data class Slot(
		val index: Int,
		val label: String?,
		val left: Int,
		val top: Int,
		val right: Int,
		val bottom: Int,
		val itemTop: Int,
		val itemHeight: Int,
	)

	/** The list of cards, which is the first in the app's root. */
	private fun strip(activity: GpuiActivity): RecyclerView = (masonry(activity).parent as ViewGroup).getChildAt(0) as RecyclerView

	/** The grid of tiles, which is the second in the app's root. */
	private fun grid(activity: GpuiActivity): RecyclerView = (masonry(activity).parent as ViewGroup).getChildAt(1) as RecyclerView

	/** The staggered grid of notes, which is the last in the app's root. */
	private fun masonry(activity: GpuiActivity): RecyclerView = list(activity) as RecyclerView

	/**
	 * The slots in sight of the list that [which] finds, scrolled back to its start, which is at the right of a horizontal
	 * list shown from right to left: the app keeps where a test left it.
	 */
	private fun atStart(scenario: ActivityScenario<GpuiActivity>, which: (GpuiActivity) -> RecyclerView): List<Slot> {
		shown(scenario, which)
		scenario.onActivity {
			val list = which(it)
			list.scrollBy(if (list.layoutDirection == View.LAYOUT_DIRECTION_RTL) 3_000_000 else -3_000_000, -3_000_000)
		}
		return shown(scenario, which) { it.first().index == 0 }
	}

	/** The slots in sight of the list that [which] finds once each shows its item and [ready] accepts them, in order. */
	private fun shown(
		scenario: ActivityScenario<GpuiActivity>,
		which: (GpuiActivity) -> RecyclerView,
		ready: (List<Slot>) -> Boolean = { true },
	): List<Slot> {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val slots = onActivity(scenario) { activity ->
				if (!given(activity) || which(activity).isLayoutRequested) emptyList() else slotsOf(which(activity))
			}
			if (slots.isNotEmpty() && slots.all { it.label != null } && ready(slots)) return slots
			check(SystemClock.uptimeMillis() < deadline) { "the list showed $slots" }
			SystemClock.sleep(16)
		}
	}

	private fun slotsOf(list: RecyclerView): List<Slot> {
		val slots = (0 until list.childCount).map { list.getChildAt(it) as ViewGroup }
		val inSight = slots.filter { it.right > 0 && it.left < list.width && it.bottom > 0 && it.top < list.height }
		return inSight.map { slot ->
			val item = slot.getChildAt(0)
			Slot(
				list.getChildAdapterPosition(slot),
				item?.let(::label),
				slot.left,
				slot.top,
				slot.right,
				slot.bottom,
				item?.top ?: 0,
				item?.height ?: 0,
			)
		}.sortedBy { it.index }
	}

	private fun label(view: View): String? = if (view is ViewGroup) {
		(0 until view.childCount).firstNotNullOfOrNull { label(view.getChildAt(it)) }
	} else {
		view.createAccessibilityNodeInfo().text?.toString()
	}

	/** Checks that [slots] of cards [card] pixels wide follow on from each other, each showing its own card. */
	private fun sideBySide(slots: List<Slot>, card: Int) {
		assertEquals((slots.first().index..slots.last().index).toList(), slots.map { it.index })
		for (slot in slots) assertEquals("Card ${slot.index}", slot.label)
		slots.zipWithNext { before, after ->
			assertEquals("card ${after.index} follows card ${before.index}", before.right, after.left)
			assertEquals(card, after.right - after.left)
		}
	}

	/**
	 * Checks that [slots], of a grid [width] pixels wide, fill its lanes from the left, or the right if not [fromLeft], a
	 * line at a time: that the slots of a line share a top and are as tall as the tallest tile in the line and its
	 * margins, that each line is under the last, and that each tile is at the top of its slot and as tall as its own.
	 */
	private fun lines(scenario: ActivityScenario<GpuiActivity>, slots: List<Slot>, width: Int, fromLeft: Boolean) {
		val margin = dp(scenario, TILE_MARGIN)
		assertEquals((slots.first().index..slots.last().index).toList(), slots.map { it.index })
		val lines = slots.groupBy { it.index / LANES }.values.filter { it.size == LANES }
		assertTrue("the grid shows ${lines.size} whole lines", lines.size >= 2)
		for (line in lines) {
			val tallest = line.maxOf { TILE_HEIGHTS[it.index % TILE_HEIGHTS.size] }
			for (slot in line) {
				val lane = slot.index % LANES
				val start = if (fromLeft) slot.left else width - slot.right
				assertEquals("Tile ${slot.index}", slot.label)
				assertNear("where tile ${slot.index} starts in lane $lane", width * lane / LANES, start)
				assertNear("the width of tile ${slot.index}'s lane", width / LANES, slot.right - slot.left)
				assertEquals("tile ${slot.index} is in line with the first of its line", line[0].top, slot.top)
				assertNear("the height of tile ${slot.index}'s line", dp(scenario, tallest + 2 * TILE_MARGIN), slot.bottom - slot.top)
				assertNear("the top of tile ${slot.index} in its slot", margin, slot.itemTop)
				assertNear("the height of tile ${slot.index}", dp(scenario, TILE_HEIGHTS[slot.index % TILE_HEIGHTS.size]), slot.itemHeight)
			}
		}
		lines.zipWithNext { above, below -> assertEquals("a line is under the one before", above[0].bottom, below[0].top) }
	}

	/**
	 * Checks [stacked] of [slots] of the staggered grid at its start, and that from its first note on each note is in
	 * the lane that ends nearest the top, or the first of those from the left, or the right if not [fromLeft].
	 */
	private fun staggered(scenario: ActivityScenario<GpuiActivity>, slots: List<Slot>, width: Int, fromLeft: Boolean) {
		stacked(scenario, slots, width, fromLeft)
		val lane = width / LANES
		val ends = IntArray(LANES)
		val first = slots.withIndex().takeWhile { (index, slot) -> slot.index == index }.map { it.value }
		assertTrue("the staggered grid shows ${first.size} notes from its first", first.size >= 2 * LANES)
		for (slot in first) {
			val nearest = ends.indices.minBy { ends[it] }
			val start = if (fromLeft) slot.left else width - slot.right
			assertNear("where note ${slot.index} starts in lane $nearest", nearest * lane, start)
			assertEquals("the top of note ${slot.index}", ends[nearest], slot.top)
			ends[nearest] = slot.bottom
		}
	}

	/**
	 * Checks that [slots] of the staggered grid, [width] pixels wide, are each in a lane from the left, or the right if
	 * not [fromLeft], show their own note at the top and are as tall as it and its margins, and that the slots in a lane
	 * follow on from each other.
	 */
	private fun stacked(scenario: ActivityScenario<GpuiActivity>, slots: List<Slot>, width: Int, fromLeft: Boolean) {
		val margin = dp(scenario, TILE_MARGIN)
		val lane = width / LANES
		for (slot in slots) {
			val height = TILE_HEIGHTS[slot.index % TILE_HEIGHTS.size]
			val start = if (fromLeft) slot.left else width - slot.right
			assertEquals("Note ${slot.index}", slot.label)
			assertNear("where note ${slot.index} starts in its lane", (start + lane / 2) / lane * lane, start)
			assertNear("the width of note ${slot.index}'s lane", lane, slot.right - slot.left)
			assertNear("the height of note ${slot.index}'s slot", dp(scenario, height + 2 * TILE_MARGIN), slot.bottom - slot.top)
			assertNear("the top of note ${slot.index} in its slot", margin, slot.itemTop)
			assertNear("the height of note ${slot.index}", dp(scenario, height), slot.itemHeight)
		}
		for (inLane in slots.groupBy { it.left }.values) {
			inLane.zipWithNext { above, below ->
				assertEquals("note ${below.index} follows note ${above.index} in its lane", above.bottom, below.top)
			}
		}
	}

	/** Asserts that [actual] is within a pixel of [expected], which rounding moves it by. */
	private fun assertNear(message: String, expected: Int, actual: Int) =
		assertTrue("$message is $actual, not $expected", abs(expected - actual) <= 1)

	private fun dp(scenario: ActivityScenario<GpuiActivity>, dp: Float): Int =
		onActivity(scenario) { (dp * it.resources.displayMetrics.density).roundToInt() }
}
