package io.github.namecallfilter.gpui.examples

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextTest {
	@Test
	fun boldTextIsWiderThanTheSameTextInTheRegularWeight() {
		val (regular, bold) = read { views -> views[REGULAR].width to views[BOLD].width }
		assertTrue("the bold text is $bold wide and the regular $regular", bold > regular)
	}

	@Test
	fun italicTextIsDrawnWithOtherLettersThanTheSameTextUpright() {
		val (upright, italic) = read { views ->
			val width = views[REGULAR].width
			Ink(views[REGULAR]).drawn(width) to Ink(views[ITALIC]).drawn(width)
		}
		assertNotEquals(upright, italic)
	}

	@Test
	fun theLettersOfAMonospaceFamilyAreOneWidth() {
		val (narrow, wide) = read { views -> views[NARROW_LETTERS].width to views[WIDE_LETTERS].width }
		assertEquals(wide, narrow)
	}

	@Test
	fun aLineIsAsHighAsItsStyleSays() {
		val heights = read { views ->
			listOf(
				lineHeight(views[REGULAR], 16f, 1.618034f) to views[REGULAR].height,
				lineHeight(views[FORTY_HIGH], 16f, 2.5f) to views[FORTY_HIGH].height,
				lineHeight(views[TWICE_ITS_SIZE], 20f, 2f) to views[TWICE_ITS_SIZE].height,
			)
		}
		for ((expected, height) in heights) assertEquals(expected, height)
	}

	@Test
	fun theLettersOfALineHigherThanItsFontAreInItsMiddle() {
		val (above, below) = read { views -> Ink(views[FORTY_HIGH]).aboveAndBelow() }
		assertInTheMiddle(above, below)
	}

	@Test
	fun textIsDrawnAgainstTheSideItIsAlignedTo() {
		val (center, right) = read { views -> Ink(views[CENTER]).sides() to Ink(views[RIGHT]).sides() }
		assertCentered(center)
		assertTrue("text aligned right has $right pixels to its sides", right.second <= SIDE_BEARING && right.first > right.second)
	}

	@Test
	fun textThatIsNotWrappedIsOneLineHoweverLongItIs() {
		val (line, screen, text) = read { views ->
			Triple(views[REGULAR].height, views[ITALIC].width, views[NOWRAP].width to views[NOWRAP].height)
		}
		assertEquals(line, text.second)
		assertTrue("the text is ${text.first} wide on a screen that leaves it $screen", text.first > screen)
	}

	@Test
	fun textThatIsNotWrappedKeepsItsOwnLinesInAnElementNarrowerThanThey() {
		val (line, height, second) = read { views ->
			val line = views[REGULAR].height
			val ink = Ink(views[NOWRAP_LINES])
			Triple(line, ink.height, ink.columns(0 until ink.width, line until 2 * line).last to ink.width)
		}
		assertEquals(2 * line, height)
		assertTrue(
			"the second line is one short word, and its ink ends at ${second.first} of ${second.second} pixels",
			second.first < second.second / 2,
		)
	}

	@Test
	fun theLettersOfALineUnderAnotherAreInItsMiddle() {
		val (above, below) = read { views ->
			val line = views[REGULAR].height
			val ink = Ink(views[NOWRAP_LINES])
			val letters = ink.rows(0 until ink.width, line until 2 * line)
			letters.first - line to 2 * line - 1 - letters.last
		}
		assertInTheMiddle(above, below)
	}

	@Test
	fun truncatedTextIsOneLineThatEndsInAnEllipsis() {
		val (line, height, ellipsis) = read { views ->
			val text = views[TRUNCATED]
			Triple(views[REGULAR].height, text.height, Ink(text).endsInAnEllipsis(0 until text.height))
		}
		assertEquals(line, height)
		assertTrue("the line ends in an ellipsis", ellipsis)
	}

	@Test
	fun clampedTextHasNoMoreLinesThanItIsClampedTo() {
		val (line, clamped, withEllipsis) = read { views ->
			Triple(views[REGULAR].height, views[CLAMPED].height, views[CLAMPED_WITH_ELLIPSIS].height)
		}
		assertEquals(2 * line, clamped)
		assertEquals(2 * line, withEllipsis)
	}

	@Test
	fun theLastLineOfClampedTextEndsInAnEllipsisIfTheTextHasOne() {
		val (without, with) = read { views ->
			val line = views[REGULAR].height
			Ink(views[CLAMPED]).endsInAnEllipsis(line until 2 * line) to
				Ink(views[CLAMPED_WITH_ELLIPSIS]).endsInAnEllipsis(line until 2 * line)
		}
		assertTrue("text with no ellipsis is cut where its lines run out", !without)
		assertTrue("the second line ends in an ellipsis", with)
	}

	@Test
	fun anUnderlineIsDrawnUnderTheLettersAndAStrikethroughThroughThem() {
		val (plain, underline, strikethrough) = read { views ->
			Triple(Ink(views[CENTER]).ruled(), Ink(views[UNDERLINED]).ruled(), Ink(views[STRUCK]).ruled())
		}
		assertEquals("text with neither has no line across it", emptyList<Int>(), plain)
		val rows = "the underline is on the rows $underline and the strikethrough on $strikethrough"
		assertTrue(rows, underline.isNotEmpty() && strikethrough.isNotEmpty())
		assertTrue(rows, underline.first() > strikethrough.last())
	}

	@Test
	fun aRunIsMeasuredInItsOwnFont() {
		val widths = read { views -> views.map { it.width } }
		assertEquals(widths[BOLD], widths[BOLD_RUN])
		assertEquals(widths[NARROW_LETTERS], widths[MONOSPACE_RUN])
		// Half of its letters are as wide as those of the monospace family, and the others are narrower.
		assertTrue(
			"a text that is half monospace is ${widths[HALF_MONOSPACE]} wide, and all monospace ${widths[MONOSPACE_RUN]}",
			widths[HALF_MONOSPACE] > widths[MONOSPACE_RUN] / 2 && widths[HALF_MONOSPACE] < widths[MONOSPACE_RUN],
		)
		// A line of italic letters of the monospace family measures a pixel or two wider than one of its upright ones.
		assertTrue(
			"italic letters in monospace text are ${widths[ITALIC_RUN_IN_MONOSPACE]} wide, and upright ones ${widths[NARROW_LETTERS]}",
			abs(widths[ITALIC_RUN_IN_MONOSPACE] - widths[NARROW_LETTERS]) <= SIDE_BEARING,
		)
	}

	@Test
	fun anItalicRunIsDrawnWithOtherLettersThanTheSameTextUpright() {
		val (upright, italic) = read { views ->
			val width = minOf(views[NARROW_LETTERS].width, views[ITALIC_RUN_IN_MONOSPACE].width)
			Ink(views[NARROW_LETTERS]).drawn(width) to Ink(views[ITALIC_RUN_IN_MONOSPACE]).drawn(width)
		}
		assertNotEquals(upright, italic)
	}

	@Test
	fun aRunIsDrawnInItsOwnColor() {
		val (first, last) = read { views ->
			val ink = Ink(views[RED_RUN])
			val letters = ink.columns(0 until ink.width, 0 until ink.height)
			ink.color(letters.first) to ink.color(letters.last)
		}
		assertTrue("the first letter is red", Color.red(first) > 200 && Color.green(first) < 50)
		assertTrue("the last letter is black", Color.red(last) < 50)
	}

	@Test
	fun aBackgroundIsBehindTheTextOrTheRunThatHasOne() {
		val (text, run) = read { views ->
			val run = Ink(views[MARKED_RUN])
			val behind = run.columns(0 until run.width, 0..0)
			Ink(views[MARKED]).pixel(0, 0) to (behind.first to run.pixel((behind.first + behind.last) / 2, 0))
		}
		assertYellow(text)
		assertTrue("the background starts with the run, ${run.first} pixels into the text", run.first > 0)
		assertYellow(run.second)
	}

	@Test
	fun aRunHasTheLinesItIsGivenAndNotThoseOfItsText() {
		val (underline, strikethrough, neither) = read { views ->
			Triple(Ink(views[UNDERLINED_RUN]).ruled(), Ink(views[STRUCK_RUN]).ruled(), Ink(views[NOT_UNDERLINED_RUN]).ruled())
		}
		val rows = "the underline is on the rows $underline and the strikethrough on $strikethrough"
		assertTrue(rows, underline.isNotEmpty() && strikethrough.isNotEmpty())
		assertTrue(rows, underline.first() > strikethrough.last())
		assertEquals("a run that is not underlined in underlined text has no line", emptyList<Int>(), neither)
	}

	@Test
	fun textsThatAreGivenAnotherStyleAndThenTheirOwnAreLaidOutAndDrawnAgain() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val restyle = texts(scenario, ::laidOut) { true }[RESTYLE]

			tap(restyle)

			texts(scenario, { views(it)[HIGH_WHEN_RESTYLED].let { text -> text.height == lineHeight(text, 16f, 2.5f) } }) { true }
			val restyled = onActivity(scenario) { activity ->
				val views = views(activity)
				val centered = Ink(views[CENTERED_WHEN_RESTYLED])
				Restyled(
					views[BOLD].width,
					listOf(BOLD_WHEN_RESTYLED, BOLD_WITH_OTHER_WORDS_WHEN_RESTYLED, BOLD_RUN_WHEN_RESTYLED).map { views[it].width },
					Ink(views[HIGH_WHEN_RESTYLED]).aboveAndBelow(),
					centered.sides(),
					centered.ruled(),
					Ink(views[MARKED_WHEN_RESTYLED]).pixel(0, 0),
				)
			}
			for (width in restyled.boldWhenRestyled) assertEquals(restyled.bold, width)
			assertInTheMiddle(restyled.aboveAndBelow.first, restyled.aboveAndBelow.second)
			assertCentered(restyled.sides)
			assertTrue("the text that is centered is underlined too", restyled.ruled.isNotEmpty())
			assertYellow(restyled.background)

			tap(restyle)

			texts(scenario, { views(it)[HIGH_WHEN_RESTYLED].let { text -> text.height == lineHeight(text, 16f, 1.618034f) } }) { true }
			val (regular, asTheyWere, background) = onActivity(scenario) { activity ->
				val views = views(activity)
				Triple(
					views[REGULAR].width,
					listOf(BOLD_WHEN_RESTYLED, BOLD_RUN_WHEN_RESTYLED).map { views[it].width },
					Ink(views[MARKED_WHEN_RESTYLED]).pixel(0, 0),
				)
			}
			for (width in asTheyWere) assertEquals(regular, width)
			assertEquals("the text that was marked has no background", 0, background)
		}
	}

	@Test
	fun textIsAsLargeAsTheFontScaleOfTheSystemMakesItWhenThatChanges() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario, ::laidOut) { true }
			val regular = { activity: GpuiActivity ->
				val text = views(activity)[REGULAR]
				Triple(text.width, text.height, lineHeight(text, 16f, 1.618034f))
			}
			val before = onActivity(scenario, regular)
			try {
				fontScale(scenario, 1.3f)
				val scaled = onActivity(scenario, regular)
				assertTrue("the text was ${before.first} wide and is ${scaled.first} wide", scaled.first > before.first)
				assertTrue("a line was ${before.third} high and is ${scaled.third} high", scaled.third > before.third)
				assertEquals(scaled.third, scaled.second)
			} finally {
				fontScale(scenario, 1f)
			}
		}
	}

	/** Sets the font scale of the system, and waits for the app to show its texts at that scale. */
	private fun fontScale(scenario: ActivityScenario<GpuiActivity>, scale: Float) {
		InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("settings put system font_scale $scale").close()
		texts(scenario, { it.resources.configuration.fontScale == scale && laidOut(it) }) { true }
	}

	private class Restyled(
		val bold: Int,
		val boldWhenRestyled: List<Int>,
		val aboveAndBelow: Pair<Int, Int>,
		val sides: Pair<Int, Int>,
		val ruled: List<Int>,
		val background: Int,
	)

	private fun assertCentered(sides: Pair<Int, Int>) {
		assertTrue("centered text has $sides pixels to its sides", abs(sides.first - sides.second) <= SIDE_BEARING)
	}

	private fun assertYellow(color: Int) {
		assertTrue(
			"${Integer.toHexString(color)} is yellow",
			Color.alpha(color) == 255 && Color.red(color) > 200 && Color.green(color) > 200 && Color.blue(color) < 50,
		)
	}

	private fun assertInTheMiddle(above: Int, below: Int) {
		assertTrue("$above pixels are above the letters and $below below them", abs(above - below) < (above + below) / 4)
	}

	/** What [read] makes of the views of the app's texts, top to bottom, once they are laid out. */
	private fun <T> read(read: (List<View>) -> T): T =
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario, ::laidOut) { true }
			onActivity(scenario) { read(views(it)) }
		}

	private fun laidOut(activity: GpuiActivity): Boolean {
		val views = views(activity)
		return views.size == TEXTS && views.all { it.isLaidOut }
	}

	/** The views of the app's texts, top to bottom, in sight or not. */
	private fun views(activity: GpuiActivity): List<View> {
		val texts = ArrayList<View>()
		collect(activity.findViewById(android.R.id.content), texts)
		return texts
	}

	private fun collect(view: View, texts: MutableList<View>) {
		if (view is ViewGroup) {
			for (index in 0 until view.childCount) collect(view.getChildAt(index), texts)
		} else {
			texts.add(view)
		}
	}

	/** The height in pixels of a line of [text] whose font is [size] sp and whose lines are [multiple] times that. */
	private fun lineHeight(text: View, size: Float, multiple: Float): Int =
		(multiple * TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, size, text.resources.displayMetrics)).roundToInt()

	/** Which of its pixels a view draws on. */
	private class Ink(view: View) {
		val width = view.width
		val height = view.height
		private val pixels = IntArray(width * height)

		init {
			val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
			view.draw(Canvas(bitmap))
			bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
		}

		fun pixel(column: Int, row: Int): Int = pixels[row * width + column]

		private fun at(column: Int, row: Int): Boolean = Color.alpha(pixel(column, row)) >= 128

		/** The color of the highest pixel with ink in [column]. */
		fun color(column: Int): Int = pixel(column, (0 until height).first { at(column, it) })

		/** The first and the last of [columns] that have ink in [rows]. */
		fun columns(columns: IntRange, rows: IntRange): IntRange {
			val inked = columns.filter { column -> rows.any { at(column, it) } }
			return inked.first()..inked.last()
		}

		/** The first and the last of [rows] that have ink in [columns]. */
		fun rows(columns: IntRange, rows: IntRange): IntRange {
			val inked = rows.filter { row -> columns.any { at(it, row) } }
			return inked.first()..inked.last()
		}

		/** How many pixels are left of the ink and how many are right of it. */
		fun sides(): Pair<Int, Int> {
			val inked = columns(0 until width, 0 until height)
			return inked.first to width - 1 - inked.last
		}

		/** How many pixels are above the ink and how many are under it. */
		fun aboveAndBelow(): Pair<Int, Int> {
			val inked = rows(0 until width, 0 until height)
			return inked.first to height - 1 - inked.last
		}

		/** The ink of the first [columns] columns, a row to a line. */
		fun drawn(columns: Int): String =
			(0 until height).joinToString("\n") { row -> (0 until columns).joinToString("") { if (at(it, row)) "#" else "." } }

		/**
		 * Whether the line in [rows] ends in the last dot of an ellipsis, which is ink that is a
		 * small part of the line high. The last letter of a line that is only cut is higher.
		 */
		fun endsInAnEllipsis(rows: IntRange): Boolean {
			val end = columns(0 until width, rows).last
			val dot = rows((end - 2)..end, rows)
			return dot.last - dot.first < rows.count() / 6
		}

		/**
		 * The rows that are drawn on all the way from the first column with ink to the last. A line
		 * a pixel thick that is between two rows is faint in both.
		 */
		fun ruled(): List<Int> {
			val inked = columns(0 until width, 0 until height)
			return (0 until height).filter { row -> inked.all { Color.alpha(pixel(it, row)) >= 32 } }
		}
	}

	private companion object {
		const val TEXTS = 33

		const val RESTYLE = 0
		const val REGULAR = 1
		const val BOLD = 2
		const val ITALIC = 3
		const val NARROW_LETTERS = 4
		const val WIDE_LETTERS = 5
		const val FORTY_HIGH = 6
		const val TWICE_ITS_SIZE = 7
		const val CENTER = 8
		const val RIGHT = 9
		const val NOWRAP = 10
		const val NOWRAP_LINES = 11
		const val TRUNCATED = 12
		const val CLAMPED = 13
		const val CLAMPED_WITH_ELLIPSIS = 14
		const val UNDERLINED = 15
		const val STRUCK = 16
		const val BOLD_WHEN_RESTYLED = 17
		const val HIGH_WHEN_RESTYLED = 18
		const val CENTERED_WHEN_RESTYLED = 19
		const val BOLD_RUN = 20
		const val HALF_MONOSPACE = 21
		const val MONOSPACE_RUN = 22
		const val ITALIC_RUN_IN_MONOSPACE = 23
		const val RED_RUN = 24
		const val MARKED = 25
		const val MARKED_RUN = 26
		const val UNDERLINED_RUN = 27
		const val STRUCK_RUN = 28
		const val NOT_UNDERLINED_RUN = 29
		const val BOLD_WITH_OTHER_WORDS_WHEN_RESTYLED = 30
		const val BOLD_RUN_WHEN_RESTYLED = 31
		const val MARKED_WHEN_RESTYLED = 32

		/** More pixels than a letter leaves between its ink and the edge of the space it takes. */
		const val SIDE_BEARING = 8
	}
}
