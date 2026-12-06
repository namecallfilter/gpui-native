package io.github.namecallfilter.gpui.examples

import android.app.Activity
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Process
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * The app brings Ahem, each of whose glyphs is a square as wide as the text's size, and a bold face of it whose glyphs
 * are twice as wide, and adds families whose glyphs are three times as wide as it runs, so how wide a text is says which
 * face it is drawn in, or that it is drawn in none of them.
 * It brings two faces of Ahem whose names read but that Android cannot draw too: one it cannot build, and one it builds
 * but cannot make a family of.
 *
 * The app outlives each test's activity, and fonts stay added for as long as it runs, so each test that adds fonts adds
 * a family of its own, but for the regular face of Ahem that "Add fonts" adds and the one the app brings is drawn in
 * place of. Each such test runs once in its process: run again, it would find its family added.
 */
@RunWith(AndroidJUnit4::class)
class FontsTest {
	@Test
	fun theEmThatTheTestsMeasureByIsAhemsSquareGlyphAtTheTextSize() {
		assertEquals("the em is the text size, to a pixel", TEXT_SIZE, EM, 1f)
		val glyph = Rect().also { AHEM.getTextBounds("X", 0, 1, it) }
		assertEquals("Ahem's glyph is square, to a pixel", glyph.width().toFloat(), glyph.height().toFloat(), 1f)
	}

	@Test
	fun aFamilyThatTheAppBringsIsDrawnInItsFonts() {
		assertEquals(7 * EM, widths().getValue("Regular"), SLACK)
	}

	@Test
	fun aWeightIsDrawnInTheFamilysFontNearestToIt() {
		val widths = widths()
		assertEquals("500 is drawn in the regular face", 6 * EM, widths.getValue("Medium"), SLACK)
		assertEquals("600 is drawn in the bold face", 8 * 2 * EM, widths.getValue("Semibold"), SLACK)
		assertEquals(4 * 2 * EM, widths.getValue("Bold"), SLACK)
	}

	@Test
	fun anItalicThatTheFamilyHasNoFontOfIsDrawnInItsUprightFont() {
		assertEquals(6 * EM, widths().getValue("Italic"), SLACK)
	}

	@Test
	fun eachRunIsDrawnInTheFamilysFontOfItsWeight() {
		assertEquals("3 regular and 4 bold glyphs", (3 + 4 * 2) * EM, widths().getValue("RunBold"), SLACK)
	}

	@Test
	fun anInputAndItsHintAreDrawnInTheFamily() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Unknown" } }
			val (hint, width) = onActivity(scenario) {
				val input = input(it, "Hint")
				input.hint.toString() to input.paint.measureText(input.hint.toString())
			}
			assertEquals(hint.length * EM, width, SLACK)
		}
	}

	@Test
	fun aFamilyThatNeitherTheAppNorTheDeviceHasIsDrawnInTheDevicesDefault() {
		assertEquals(default("Unknown"), widths().getValue("Unknown"), SLACK)
	}

	@Test
	fun theHostWarnsOnceOfTheFontsThatTheApkHoldsCompressed() {
		// Each activity makes a view of its own, so a second view that read the fonts again would warn again.
		repeat(2) {
			ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
				texts(scenario) { texts -> texts.any { it.text == "Unknown" } }
			}
		}
		val warnings = shell("logcat -d --pid=${Process.myPid()} -s gpui:W").lines().filter { "noCompress" in it }
		assertEquals("one warning of compressed fonts: $warnings", 1, warnings.size)
		assertTrue(
			"the warning names the example's fonts, which the APK holds compressed: ${warnings[0]}",
			"assets/fonts/Ahem.ttf" in warnings[0] && "assets/fonts/Ahem-Bold.ttf" in warnings[0],
		)
	}

	@Test
	fun aFontWhoseNamesReadButThatAndroidCannotBuildOrMakeAFamilyOfIsLeftOutWithAWarning() {
		assertEquals("Regular, in the family's other regular font", 7 * EM, widths().getValue("Regular"), SLACK)
		val warnings = shell("logcat -d --pid=${Process.myPid()} -s gpui:W").lines()
		assertTrue(
			"a warning names the font that Android cannot build: $warnings",
			warnings.any { "assets/fonts/Ahem-Broken.ttf could not be read as a font" in it },
		)
		assertTrue(
			"a warning names the font that Android cannot make a family of: $warnings",
			warnings.any { "assets/fonts/Ahem-NoCmap.ttf could not be read as a font" in it },
		)
	}

	@Test
	fun fontsAddedInTheTurnThatShowsTextInThemDrawItFromItsFirstFrame() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Never" } }
			val first = onActivity(scenario) { activity ->
				FloatArray(1) { Float.NaN }.also { first ->
					activity.window.decorView.viewTreeObserver.addOnPreDrawListener {
						val early = elementOrNull(activity, "Early") as ViewGroup?
						if (early != null && first[0].isNaN()) first[0] = early.getChildAt(0).width.toFloat()
						true
					}
				}
			}
			onActivity(scenario) { click(it, "Add early") }
			await("a frame that draws the line in Ahem Early") { !onActivity(scenario) { first[0] }.isNaN() }
			assertEquals(5 * 3 * EM, first[0], SLACK)
		}
	}

	@Test
	fun textInAFamilyThatGainsFontsIsDrawnInThemOnceTheyAreAdded() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val before = texts(scenario) { texts -> texts.any { it.text == "Row" } }
			assertEquals("Late before its font is added", default("Late"), width(before, "Late"), SLACK)
			onActivity(scenario) { click(it, "Add fonts") }
			val after = texts(scenario) { texts ->
				texts.any { it.text == "Added: fonts" } && abs(width(texts, "Late") - 4 * 3 * EM) <= SLACK
			}
			assertEquals("3 regular glyphs and 4 of Ahem Late", (3 + 4 * 3) * EM, width(after, "RunLate"), SLACK)
			assertEquals("a list's row", 3 * 3 * EM, width(after, "Row"), SLACK)
			val (hint, heights) = onActivity(scenario) {
				input(it, "Later").paint.measureText("Later") to (input(it, "Hint").height to input(it, "Later").height)
			}
			assertEquals("an input's hint", 5 * 3 * EM, hint, SLACK)
			assertEquals("an input measured again as tall as one in Ahem", heights.first, heights.second)
			assertEquals("the regular face that the app brings, before the one it adds", 7 * EM, width(after, "Regular"), SLACK)
		}
	}

	@Test
	fun fontsOfWhichOneIsUnreadableAreNoneOfThemAdded() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Never" } }
			onActivity(scenario) { click(it, "Add unreadable") }
			val texts = texts(scenario) { texts -> texts.any { it.text.startsWith("Added: none") } }
			val added = texts.first { it.text.startsWith("Added: none") }.text
			assertTrue("the error names the font it could not read: $added", added.startsWith("Added: none, font 1: "))
			assertEquals("Ahem Never, whose font was readable", default("Never"), width(texts, "Never"), SLACK)
		}
	}

	@Test
	fun aFontThatAndroidBuildsButCannotMakeAFamilyOfIsNotAdded() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Never" } }
			onActivity(scenario) { click(it, "Add without cmap") }
			val texts = texts(scenario) { texts -> texts.any { it.text.startsWith("Added: none") } }
			val added = texts.first { it.text.startsWith("Added: none") }.text
			assertTrue("the error names the font: $added", added.startsWith("Added: none, font 0: "))
			assertEquals("Ahem Never, still in the device's default", default("Never"), width(texts, "Never"), SLACK)
		}
	}

	/** How wide each text is, in pixels, by its text. */
	private fun widths(): Map<String, Float> = ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
		texts(scenario) { texts -> texts.any { it.text == "Unknown" } }.associate { it.text to it.bounds.width().toFloat() }
	}

	/** How wide [text] is, in pixels, in the device's default family at the example's text size. */
	private fun default(text: String): Float {
		val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
		paint.textSize = TEXT_SIZE
		paint.typeface = Typeface.DEFAULT
		return paint.measureText(text)
	}

	private fun width(texts: List<Text>, text: String): Float = texts.first { it.text == text }.bounds.width().toFloat()

	private fun input(activity: Activity, hint: String): EditText =
		checkNotNull(input(activity.findViewById(android.R.id.content), hint)) { "the app shows no input with the hint $hint" }

	private fun input(view: View, hint: String): EditText? = when (view) {
		is EditText -> view.takeIf { it.hint?.toString() == hint }
		is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { input(view.getChildAt(it), hint) }
		else -> null
	}

	private companion object {
		/** How many pixels a text's width may be off from its glyphs' advances, as the host rounds it. */
		const val SLACK = 2f

		private val app = InstrumentationRegistry.getInstrumentation().targetContext

		/** How many pixels the example's text size, 20 sp, is. */
		val TEXT_SIZE = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 20f, app.resources.displayMetrics)

		/**
		 * Ahem at the example's text size, as the test builds it from the APK's font: a typeface that cannot be built falls
		 * back to the device's default.
		 */
		val AHEM = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
			textSize = TEXT_SIZE
			typeface = Typeface.Builder(app.assets, "fonts/Ahem.ttf").build()
		}

		/**
		 * How wide one of Ahem's glyphs is drawn at the example's text size, in pixels: Android draws a hinted font at a
		 * whole number of pixels, so this is the text size rounded.
		 */
		val EM = AHEM.measureText("X")
	}
}
