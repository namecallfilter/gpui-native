package io.github.namecallfilter.gpui.examples

import android.graphics.Color
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/**
 * Taps, types in and reads the gallery's outlined text fields: Name, with only a label; Search, with a label and a leading
 * icon; Username, whose supporting text "Letters and digits only" becomes its error while it holds anything else; and
 * Disabled, which starts with a text.
 */
@RunWith(AndroidJUnit4::class)
class OutlinedTextFieldsTest {
	@Test
	fun theLabelIsMinimizedIntoAGapInTheOutlineWhichThickensInThePrimaryColorWhileTheFieldIsFocused() {
		inBaseline(::show) { scenario ->
			awaitLook(scenario, "Name", minimized = false, accent = ON_SURFACE_VARIANT, outline = OUTLINE, width = 1)

			focus(scenario, "Name")
			awaitLook(scenario, "Name", minimized = true, accent = PRIMARY, outline = PRIMARY, width = 2)

			commit(scenario, "Name", "Ada")
			focus(scenario, "Search")
			awaitLook(scenario, "Name", minimized = true, accent = ON_SURFACE_VARIANT, outline = OUTLINE, width = 1)

			onActivity(scenario) { input(it, "Name").setText("") }
			awaitLook(scenario, "Name", minimized = false, accent = ON_SURFACE_VARIANT, outline = OUTLINE, width = 1)
		}
	}

	@Test
	fun aMinimizedLabelLeavesTheLeadingIconForTheStartOfThePadding() {
		inBaseline(::show) { scenario ->
			assertEquals(ICON_BOX + PADDING - ICON_INSET, onActivity(scenario) { start(it, "Search") }, 0.5f)
			focus(scenario, "Search")
			awaitLook(scenario, "Search", minimized = true, accent = PRIMARY, outline = PRIMARY, width = 2)
		}
	}

	@Test
	fun anErrorColorsTheOutlineAndADisabledFieldsOutlineIsFaded() {
		inBaseline(::show) { scenario ->
			commit(scenario, "Username", "a b")
			awaitLook(scenario, "Username", minimized = true, accent = ERROR, outline = ERROR, width = 1)

			val shown = onActivity(scenario) { Drawn(outline(it, "Disabled")).at(FAR, 0) }
			assertTrue(
				"the disabled outline is onSurface at 12%: #${Integer.toHexString(shown)}",
				abs(Color.alpha(shown) - Color.alpha(DISABLED_OUTLINE)) <= 1 &&
					(0 until 24 step 8).all { abs((shown shr it and 0xff) - (DISABLED_OUTLINE shr it and 0xff)) <= 8 },
			)
		}
	}

	@Test
	fun theUpperHalfOfAMinimizedLabelShowsAboveTheContainer() {
		show { scenario ->
			await("the upper half of the disabled field's label to show above its container") { inkAbove(scenario, "Disabled") > 0 }
		}
	}

	@Test
	fun theGapOpensWithTheLabelAsItIsMinimized() = show { scenario ->
		withAnimators(scenario, durationScale = SLOW) {
			focus(scenario, "Name")
			val gaps = ArrayList<Gap>()
			await("the gap to open around the label") {
				val gap = now { gap(it, "Name") }
				gaps += gap
				gap == Gap.OPEN
			}
			assertTrue("the gap opens through lengths between: $gaps", Gap.OPENING in gaps)
		}
	}

	@Test
	fun theGapAroundALabelMinimizedFromTheStartOpensAtOnce() = show { scenario ->
		withAnimators(scenario, durationScale = SLOW) {
			// The disabled field's label is minimized from the start, so the set is made anew once animators are on.
			choose("Outlined text fields")
			texts(scenario) { texts -> LABELS.all { label -> texts.any { it.text == label } } }
			val gaps = ArrayList<Gap>()
			await("the disabled field's gap to open") {
				val gap = now { gap(it, "Disabled") }
				gaps += gap
				gap == Gap.OPEN
			}
			assertFalse("the gap opens in one frame: $gaps", Gap.OPENING in gaps)
		}
	}

	@Test
	fun eachFieldIsOneNodeThatTellsItsLabelAndSupportingText() {
		show { scenario ->
			assertEquals("Name", node(scenario, "Name").hintText)
			assertEquals("Username, Letters and digits only", node(scenario, "Username").hintText)
			asAScreenReader {
				await("a screen reader to read the disabled field's text") { "Unavailable" in accessibleTexts() }
				val read = accessibleTexts()
				for (text in LABELS + SUPPORTING) assertFalse("a screen reader finds no node of its own for $text in $read", text in read)
			}
		}
	}

	/** Shows the gallery's outlined text fields, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Outlined text fields")
			texts(scenario) { texts -> LABELS.all { label -> texts.any { it.text == label } } }
			check(scenario)
		}
	}

	/** The drawn label of the field labelled [label], whose only child is its text. */
	private fun label(activity: GpuiActivity, label: String): View = element(activity, label)

	/** The view that places the drawn label of the field labelled [label], and moves it onto the outline. */
	private fun placed(activity: GpuiActivity, label: String): View = label(activity, label).parent as View

	/** The outline of the field labelled [label], which is as large as the field's container and drawn under its input. */
	private fun outline(activity: GpuiActivity, label: String): View {
		val input = input(activity, label)
		return (input.parent as ViewGroup).run { getChildAt(indexOfChild(input) - 1) }
	}

	/** The input of the field labelled [label], the last one before the placed label. */
	private fun input(activity: GpuiActivity, label: String): EditText {
		val placed = placed(activity, label)
		val parent = placed.parent as ViewGroup
		return (0 until parent.indexOfChild(placed)).map(parent::getChildAt).filterIsInstance<EditText>().last()
	}

	/** The text in [element], its only child. */
	private fun text(element: View): View = (element as ViewGroup).getChildAt(0)

	/** How far from the container's left the drawn label of the field labelled [label] starts, in dp. */
	private fun start(activity: GpuiActivity, label: String): Float {
		val drawn = label(activity, label)
		val placed = placed(activity, label)
		val left = placed.left - outline(activity, label).left + placed.translationX + drawn.left + drawn.translationX + drawn.width * (1 - drawn.scaleX) / 2
		return left / activity.resources.displayMetrics.density
	}

	/** How far below the container's top the middle of the drawn label of the field labelled [label] is, in dp. */
	private fun middle(activity: GpuiActivity, label: String): Float {
		val placed = placed(activity, label)
		return (placed.top - outline(activity, label).top + placed.translationY + placed.height / 2f) / activity.resources.displayMetrics.density
	}

	/**
	 * How far from the container's left the gap in the outline of the field labelled [label] ends once it is open, in dp:
	 * as far past the label's minimized end as it starts before the label.
	 */
	private fun gapEnd(activity: GpuiActivity, label: String): Float =
		PADDING + label(activity, label).width / activity.resources.displayMetrics.density * MINIMIZED_SCALE + GAP_PADDING

	/** How open the gap in the top of the outline of the field labelled [label] is, by whether each of its ends is cut. */
	private fun gap(activity: GpuiActivity, label: String): Gap {
		val drawn = Drawn(outline(activity, label))
		val end = gapEnd(activity, label)
		val cut = { x: Int -> Color.alpha(drawn.at(x, 0)) == 0 }
		return Gap(cut(GAP_START + 2), cut(floor(end).toInt() - 2))
	}

	/**
	 * How many pixels of the screen in the [ABOVE] dp above the container of the field labelled [label], between the
	 * ends of its minimized label, differ from the screen [FAR] dp from the container's left in the same row.
	 */
	private fun inkAbove(scenario: ActivityScenario<GpuiActivity>, label: String): Int {
		val (columns, rows, far) = onActivity(scenario) { activity ->
			val density = activity.resources.displayMetrics.density
			val (left, top) = IntArray(2).also { outline(activity, label).getLocationOnScreen(it) }
			val dp = { x: Float -> left + (x * density).toInt() }
			Triple(dp(PADDING) until dp(gapEnd(activity, label) - GAP_PADDING), top - (ABOVE * density).toInt() until top, dp(FAR.toFloat()))
		}
		val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
		try {
			return rows.sumOf { y -> columns.count { x -> screen.getPixel(x, y) != screen.getPixel(far, y) } }
		} finally {
			screen.recycle()
		}
	}

	private fun node(scenario: ActivityScenario<GpuiActivity>, label: String) =
		onActivity(scenario) { input(it, label).createAccessibilityNodeInfo() }

	/** Taps the input of the field labelled [label] and waits until it has focus. */
	private fun focus(scenario: ActivityScenario<GpuiActivity>, label: String) {
		tap(Text("", onActivity(scenario) { onScreen(input(it, label)) }))
		await("$label to take focus") { now { input(it, label).isFocused } }
	}

	/** Types [text] in the field labelled [label] as an on-screen keyboard does. */
	private fun commit(scenario: ActivityScenario<GpuiActivity>, label: String, text: String) =
		onActivity(scenario) { commit(input(it, label), text) }

	/**
	 * Waits until the field labelled [label] has its label [minimized] onto the outline's top edge at the start of its
	 * padding, in a gap in the outline, or resting where it is laid out, the label's text in [accent], and its outline
	 * [width] dp thick in [outline], whole but for the gap.
	 */
	private fun awaitLook(scenario: ActivityScenario<GpuiActivity>, label: String, minimized: Boolean, accent: Int, outline: Int, width: Int) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (true) {
			val (looks, look) = onActivity(scenario) { activity ->
				val drawn = label(activity, label)
				val placed = placed(activity, label)
				val density = activity.resources.displayMetrics.density
				val color = Drawn(text(drawn)).opaque()
				val container = outline(activity, label)
				val outlined = Drawn(container)
				val end = gapEnd(activity, label)
				val (start, middle) = start(activity, label) to middle(activity, label)
				val rest = (placed.top - container.top + placed.height / 2f) / density
				val placedRight = if (minimized) {
					abs(drawn.scaleX - MINIMIZED_SCALE) < 0.001f && abs(start - PADDING) <= 1 / density && abs(middle) <= 1 / density
				} else {
					drawn.scaleX == 1f && abs(start - (placed.left - container.left) / density) <= 1 / density && abs(middle - rest) <= 1 / density
				}
				val edge = outlined.at(GAP_START - 4 to 0, ceil(end).toInt() to 0, FAR to 0)
				val inner = outlined.at(FAR, 1)
				val gap = gap(activity, label)
				val looks = placedRight &&
					color == accent &&
					edge.all { it == outline } &&
					inner == (if (width == 2) outline else Color.TRANSPARENT) &&
					gap == (if (minimized) Gap.OPEN else Gap.CLOSED)
				looks to "scale ${drawn.scaleX}, start $start dp, middle $middle dp, text #${color?.let(Integer::toHexString)}, " +
					"edge ${edge.map(Integer::toHexString)}, inner #${Integer.toHexString(inner)}, $gap"
			}
			if (looks) return
			check(SystemClock.uptimeMillis() < deadline) {
				"$label is not ${if (minimized) "minimized" else "at rest"} in #${Integer.toHexString(accent)} " +
					"in a $width dp outline of #${Integer.toHexString(outline)}: $look"
			}
			SystemClock.sleep(50)
		}
	}

	/** Whether the gap in an outline is cut at its start and at its end. */
	private data class Gap(val start: Boolean, val end: Boolean) {
		companion object {
			val CLOSED = Gap(false, false)
			val OPENING = Gap(true, false)
			val OPEN = Gap(true, true)
		}
	}

	private companion object {
		/** The labels of the fields. */
		val LABELS = listOf("Name", "Search", "Username", "Disabled")

		/** The supporting texts of the fields that have one. */
		val SUPPORTING = listOf("Letters and digits only")

		/** The space between the container's edges and its content, which a minimized label starts at, in dp. */
		const val PADDING = 16f

		/** The space between a minimized label and each end of its gap, in dp. */
		const val GAP_PADDING = 4f

		/** Where the gap starts, in dp from the container's left. */
		const val GAP_START = 12

		/** The width of the box an icon is centered in, in dp. */
		const val ICON_BOX = 48f

		/** The room on each side of a 24 dp icon in its box, which counts toward the padding beside the box, in dp. */
		const val ICON_INSET = 12f

		/** How far above the container a minimized label's capitals reach at the least, in dp. */
		const val ABOVE = 3f

		/** A place along the outline's top edge well past any label's gap, in dp. */
		const val FAR = 200

		/** How large a minimized label is beside one at rest: `bodySmall`'s size over `bodyLarge`'s. */
		const val MINIMIZED_SCALE = 0.75f

		/** Material's baseline light `primary`. */
		const val PRIMARY = 0xff6750a4.toInt()

		/** Material's baseline light `onSurfaceVariant`, an unfocused field's label. */
		const val ON_SURFACE_VARIANT = 0xff49454f.toInt()

		/** Material's baseline light `outline`, an unfocused field's outline. */
		const val OUTLINE = 0xff79747e.toInt()

		/** Material's baseline light `error`. */
		const val ERROR = 0xffb3261e.toInt()

		/** Material's baseline light `onSurface` at 12%, a disabled field's outline, as it draws over nothing. */
		const val DISABLED_OUTLINE = 0x1f1d1b20

		/** How many times as long as its own the gap's opening takes, so that frames 100 to 300 ms apart see it move. */
		const val SLOW = 10
	}
}
