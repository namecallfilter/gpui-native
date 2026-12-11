package io.github.namecallfilter.gpui.examples

import android.os.SystemClock
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A tap on a part of a paragraph that the app made clickable clicks that part wherever it is drawn: on any line it is
 * broken over, as an image, or from right to left. A tap on the rest of the paragraph goes to what is around it, and a
 * finger that scrolls the page from a part clicks nothing. The app outlives the activities of earlier tests, so each
 * test clears the line and scrolls the page back before it starts.
 */
@RunWith(AndroidJUnit4::class)
class ParagraphsTest {
	@Test
	fun aTapOnAMentionClicksItAndATapOnTheRestOfTheCardOpensTheCard() {
		show { scenario, texts ->
			val mention = texts.of(MENTION)
			tapAt(mention.bounds.left + 4 * DP, mention.bounds.exactCenterY())
			clicked(scenario, "Mention")
			tapAt(mention.bounds.right - 4 * DP, mention.bounds.exactCenterY())
			clicked(scenario, "Mention, Card opened")
		}
	}

	@Test
	fun aTapOnTheLastLineOfALinkClicksItAndATapOnTheWordsBeforeItOrBesideItsFirstLineDoesNot() {
		show { scenario, texts ->
			val terms = texts.of(TERMS)
			val line = texts.of(MENTION).bounds.height()
			assertTrue("the link runs over more than one line", terms.bounds.height() > line)
			tapAt(terms.bounds.left + 4 * DP, terms.bounds.top + 4 * DP)
			// The first line ends at a line break, short of the edge.
			tapAt(terms.bounds.right - 4 * DP, terms.bounds.top + 4 * DP)
			tapAt(terms.bounds.left + 4 * DP, terms.bounds.bottom - 4 * DP)
			clickedAndNoMore(scenario, "Terms")
		}
	}

	@Test
	fun aTapOnAnImageInAParagraphClicksItAndATapOnTheWordsAfterItDoesNot() {
		show { scenario, texts ->
			val wave = texts.of(WAVE)
			tapAt(wave.bounds.right - 4 * DP, wave.bounds.exactCenterY())
			tapAt(wave.bounds.left + 12 * DP, wave.bounds.exactCenterY())
			clickedAndNoMore(scenario, "Wave")
		}
	}

	@Test
	fun aTapOnTheStartOfAParagraphFromRightToLeftClicksItsLinkThere() {
		show { scenario, texts ->
			val hebrew = texts.of(HEBREW)
			tapAt(hebrew.bounds.left + 4 * DP, hebrew.bounds.exactCenterY())
			tapAt(hebrew.bounds.right - 4 * DP, hebrew.bounds.exactCenterY())
			clickedAndNoMore(scenario, "Hebrew link")
		}
	}

	@Test
	fun aFingerThatScrollsThePageFromALinkClicksNothing() {
		show { scenario, texts ->
			val terms = texts.of(TERMS)
			val x = terms.bounds.left + 4 * DP
			val y = terms.bounds.bottom - 4 * DP
			val down = SystemClock.uptimeMillis()
			send(MotionEvent.ACTION_DOWN, down, x, y)
			for (step in 1..10) send(MotionEvent.ACTION_MOVE, down, x, y - step * 20 * DP)
			// The finger rests before it lifts, so that the page does not fling on past where the test scrolls it back to.
			SystemClock.sleep(150)
			send(MotionEvent.ACTION_MOVE, down, x, y - 200 * DP)
			send(MotionEvent.ACTION_UP, down, x, y - 200 * DP)
			// A tap on a page that still moves stops it and clicks nothing.
			await("the page to scroll and stop") {
				val scrolled = onActivity(scenario) { page(it).scrollY }
				SystemClock.sleep(100)
				scrolled > 0 && onActivity(scenario) { page(it).scrollY } == scrolled
			}
			onActivity(scenario) { page(it).scrollTo(0, 0) }
			val mention = texts(scenario) { it.any { text -> text.text == MENTION } }.of(MENTION)
			tapAt(mention.bounds.left + 4 * DP, mention.bounds.exactCenterY())
			clicked(scenario, "Mention")
		}
	}

	@Test
	fun anAccessibilityServiceClicksAMentionByItsSpan() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		show { scenario, _ ->
			servicesOn(scenario)
			var node: AccessibilityNodeInfo? = null
			await("a service to see $MENTION") {
				node = find(automation.rootInActiveWindow)
				node != null
			}
			val text = checkNotNull(node).text as Spanned
			val spans = text.getSpans(0, text.length, ClickableSpan::class.java)
			assertTrue("the mention is the one span", spans.size == 1 && text.getSpanStart(spans[0]) == 0 && text.getSpanEnd(spans[0]) == 4)
			spans[0].onClick(View(InstrumentationRegistry.getInstrumentation().targetContext))
			clicked(scenario, "Mention")
		}
	}

	/** The accessibility node in [node] that reads [MENTION]. */
	private fun find(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
		if (node == null) return null
		if (node.text?.toString() == MENTION) return node
		return (0 until node.childCount).firstNotNullOfOrNull { find(node.getChild(it)) }
	}

	/** Runs [test] with the texts on screen, once nothing is clicked and the page is scrolled to its top. */
	private fun show(test: (ActivityScenario<GpuiActivity>, List<Text>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val line = texts(scenario) { it.isNotEmpty() }[0].text
			onActivity(scenario) {
				click(it, line)
				page(it).scrollTo(0, 0)
			}
			val texts = texts(scenario) { it.size == 5 && it[0].text == NOTHING }
			test(scenario, texts)
		}
	}

	/** Waits until the line names [parts], and nothing else. */
	private fun clicked(scenario: ActivityScenario<GpuiActivity>, parts: String) {
		texts(scenario) { it.isNotEmpty() && it[0].text == parts }
	}

	/** Waits until the line names [parts], and checks that a tap that clicked nothing named nothing late. */
	private fun clickedAndNoMore(scenario: ActivityScenario<GpuiActivity>, parts: String) {
		clicked(scenario, parts)
		SystemClock.sleep(300)
		assertEquals(parts, texts(scenario) { it.isNotEmpty() }[0].text)
	}

	private fun List<Text>.of(text: String): Text = single { it.text == text }

	/** The view of the page that the paragraphs scroll in. */
	private fun page(activity: GpuiActivity): NestedScrollView =
		generateSequence(textView(activity, MENTION).parent) { it.parent }.firstNotNullOf { it as? NestedScrollView }

	private fun tapAt(x: Float, y: Float) = tap(x.roundToInt(), y.roundToInt())

	/** Sends one event of a touch that went down at [down], at ([x], [y]) on the screen. */
	private fun send(action: Int, down: Long, x: Float, y: Float) {
		val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
		event.source = InputDevice.SOURCE_TOUCHSCREEN
		inject(event)
		event.recycle()
	}

	private companion object {
		const val NOTHING = "Nothing clicked yet"
		const val MENTION = "@ann wrote this"
		const val TERMS = "Read the terms\nof service that apply here"
		const val WAVE = ":wave: wave back"
		const val HEBREW = "קישור ועוד מילים"
		val DP = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
	}
}
