package io.github.namecallfilter.gpui.examples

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

/**
 * The app brings Ahem, each of whose glyphs is a square as wide as the text's size, and a bold face of it whose glyphs
 * are twice as wide, so how wide a text is says which of the two faces it is drawn in, or that it is drawn in neither.
 * It brings a face of Ahem whose names read but that Android cannot build too.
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
				val input = checkNotNull(input(it.findViewById(android.R.id.content))) { "the app shows no input" }
				input.hint.toString() to input.paint.measureText(input.hint.toString())
			}
			assertEquals(hint.length * EM, width, SLACK)
		}
	}

	@Test
	fun aFamilyThatNeitherTheAppNorTheDeviceHasIsDrawnInTheDevicesDefault() {
		val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
		paint.textSize = TEXT_SIZE
		paint.typeface = Typeface.DEFAULT
		assertEquals(paint.measureText("Unknown"), widths().getValue("Unknown"), SLACK)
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
	fun aFontWhoseNamesReadButThatAndroidCannotBuildIsLeftOutWithAWarning() {
		assertEquals("Regular, in the family's other regular font", 7 * EM, widths().getValue("Regular"), SLACK)
		val warnings = shell("logcat -d --pid=${Process.myPid()} -s gpui:W").lines()
		assertTrue(
			"a warning names the font that Android cannot build: $warnings",
			warnings.any { "assets/fonts/Ahem-Broken.ttf could not be read as a font" in it },
		)
	}

	/** How wide each text is, in pixels, by its text. */
	private fun widths(): Map<String, Float> = ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
		texts(scenario) { texts -> texts.any { it.text == "Unknown" } }.associate { it.text to it.bounds.width().toFloat() }
	}

	private fun input(view: View): EditText? = when (view) {
		is EditText -> view
		is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { input(view.getChildAt(it)) }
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
