package io.github.namecallfilter.gpui.examples

import android.app.Activity
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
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
 *
 * The app outlives each test's activity, and fonts stay added for as long as it runs, so each test that adds fonts adds
 * a family of its own, but for the regular face of Ahem that "Add fonts" adds and the one the app brings is drawn in
 * place of. Each such test runs once in its process: run again, it would find its family added.
 */
@RunWith(AndroidJUnit4::class)
class FontsTest {
	@Test
	fun aFamilyThatTheAppBringsIsDrawnInItsFonts() {
		val (widths, em) = widths()
		assertEquals(7 * em, widths.getValue("Regular"), SLACK)
	}

	@Test
	fun aWeightIsDrawnInTheFamilysFontNearestToIt() {
		val (widths, em) = widths()
		assertEquals("500 is drawn in the regular face", 6 * em, widths.getValue("Medium"), SLACK)
		assertEquals("600 is drawn in the bold face", 8 * 2 * em, widths.getValue("Semibold"), SLACK)
		assertEquals(4 * 2 * em, widths.getValue("Bold"), SLACK)
	}

	@Test
	fun anItalicThatTheFamilyHasNoFontOfIsDrawnInItsUprightFont() {
		val (widths, em) = widths()
		assertEquals(6 * em, widths.getValue("Italic"), SLACK)
	}

	@Test
	fun eachRunIsDrawnInTheFamilysFontOfItsWeight() {
		val (widths, em) = widths()
		assertEquals("3 regular and 4 bold glyphs", (3 + 4 * 2) * em, widths.getValue("RunBold"), SLACK)
	}

	@Test
	fun anInputAndItsHintAreDrawnInTheFamily() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Unknown" } }
			val (hint, width, em) = onActivity(scenario) {
				val input = input(it, "Hint")
				Triple(input.hint.toString(), input.paint.measureText(input.hint.toString()), input.textSize)
			}
			assertEquals(hint.length * em, width, SLACK)
		}
	}

	@Test
	fun aFamilyThatNeitherTheAppNorTheDeviceHasIsDrawnInTheDevicesDefault() {
		val (widths, em) = widths()
		assertEquals(default("Unknown", em), widths.getValue("Unknown"), SLACK)
	}

	@Test
	fun fontsAddedInTheTurnThatShowsTextInThemDrawItFromItsFirstFrame() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Never" } }
			val (first, em) = onActivity(scenario) { activity ->
				val first = FloatArray(1) { Float.NaN }
				activity.window.decorView.viewTreeObserver.addOnPreDrawListener {
					val early = elementOrNull(activity, "Early") as ViewGroup?
					if (early != null && first[0].isNaN()) first[0] = early.getChildAt(0).width.toFloat()
					true
				}
				first to em(activity)
			}
			onActivity(scenario) { click(it, "Add early") }
			await("a frame that draws the line in Ahem Early") { !onActivity(scenario) { first[0] }.isNaN() }
			assertEquals(5 * 3 * em, first[0], SLACK)
		}
	}

	@Test
	fun textInAFamilyThatGainsFontsIsDrawnInThemOnceTheyAreAdded() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val before = texts(scenario) { texts -> texts.any { it.text == "Row" } }
			val em = onActivity(scenario, ::em)
			assertEquals("Late before its font is added", default("Late", em), width(before, "Late"), SLACK)
			onActivity(scenario) { click(it, "Add fonts") }
			val after = texts(scenario) { texts ->
				texts.any { it.text == "Added: fonts" } && abs(width(texts, "Late") - 4 * 3 * em) <= SLACK
			}
			assertEquals("3 regular glyphs and 4 of Ahem Late", (3 + 4 * 3) * em, width(after, "RunLate"), SLACK)
			assertEquals("a list's row", 3 * 3 * em, width(after, "Row"), SLACK)
			val (hint, heights) = onActivity(scenario) {
				input(it, "Later").paint.measureText("Later") to (input(it, "Hint").height to input(it, "Later").height)
			}
			assertEquals("an input's hint", 5 * 3 * em, hint, SLACK)
			assertEquals("an input measured again as tall as one in Ahem", heights.first, heights.second)
			assertEquals("the regular face that the app brings, before the one it adds", 7 * em, width(after, "Regular"), SLACK)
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
			val em = onActivity(scenario, ::em)
			assertEquals("Ahem Never, whose font was readable", default("Never", em), width(texts, "Never"), SLACK)
		}
	}

	/** How wide each text is, in pixels, by its text, and how many pixels the text's size is. */
	private fun widths(): Pair<Map<String, Float>, Float> =
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val texts = texts(scenario) { texts -> texts.any { it.text == "Unknown" } }
			texts.associate { it.text to it.bounds.width().toFloat() } to onActivity(scenario, ::em)
		}

	/** How many pixels the example's text size is. */
	private fun em(activity: Activity): Float =
		TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, SIZE, activity.resources.displayMetrics)

	/** How wide [text] is, in pixels, in the device's default family at the size [em]. */
	private fun default(text: String, em: Float): Float {
		val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
		paint.textSize = em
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
		/** The size of the example's text, in sp. */
		const val SIZE = 20f

		/** How many pixels a text's width may be off from its glyphs' advances, as the host rounds it. */
		const val SLACK = 2f
	}
}
