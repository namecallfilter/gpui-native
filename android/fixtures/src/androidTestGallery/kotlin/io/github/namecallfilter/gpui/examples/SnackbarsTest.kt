package io.github.namecallfilter.gpui.examples

import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * Shows the gallery's snackbars: one that goes by itself and one with an action and a dismiss button, each shown by a
 * button, and a line that says what ended the last snackbar to end.
 */
@RunWith(AndroidJUnit4::class)
class SnackbarsTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	@Test
	fun aSnackbarIsCentered12DpAboveTheBottomOfTheSafeAreaAndGoesByItselfAfterFourSeconds() {
		show { scenario ->
			val tapped = SystemClock.uptimeMillis()
			tap(text(scenario, "Show snackbar"))
			shown(scenario, ARCHIVED)
			val (above, off) = onActivity(scenario) { activity ->
				val content = activity.findViewById<View>(android.R.id.content)
				val safe = insets(content, WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
				val area = onScreen(content)
				val snackbar = onScreen(snackbar(activity))
				val middle = (area.left + safe.left + area.right - safe.right) / 2f
				(area.bottom - safe.bottom - snackbar.bottom) / activity.resources.displayMetrics.density to
					abs(middle - snackbar.exactCenterX())
			}
			assertTrue("the snackbar is $above dp above the bottom of the safe area", abs(above - 12) < 1)
			assertTrue("the snackbar is $off pixels across from the middle of the safe area", off <= 1)
			texts(scenario) { texts -> texts.none { it.text == ARCHIVED } && texts.any { it.text == "Result: Dismissed" } }
			val shownFor = SystemClock.uptimeMillis() - tapped
			assertTrue("the snackbar goes $shownFor ms after the tap", shownFor >= 4_000)
		}
	}

	@Test
	fun theActionOrTheDismissButtonOfASnackbarEndsItAndTheNextIsShownInItsPlace() {
		show { scenario ->
			tap(text(scenario, "Show snackbar with action"))
			shown(scenario, DELETED)
			tap(onScreen(scenario, "Dismiss"))
			ended(scenario, "Dismissed")

			tap(text(scenario, "Show snackbar with action"))
			shown(scenario, DELETED)
			tap(text(scenario, "Show snackbar"))
			tap(text(scenario, "Undo"))
			ended(scenario, "Action performed")
			text(scenario, ARCHIVED)
		}
	}

	@Test
	fun aScreenReaderIsToldOfASnackbarAsItAppearsAndIsOfferedToDismissIt() {
		val automation = instrumentation.uiAutomation
		show { scenario ->
			servicesOn(scenario)
			asAScreenReader {
				val told = automation.executeAndWaitForEvent(
					{ tap(text(scenario, "Show snackbar with action")) },
					{ event ->
						event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
							event.source?.liveRegion == View.ACCESSIBILITY_LIVE_REGION_POLITE
					},
					5_000,
				)
				val snackbar = checkNotNull(told.source) { "the event comes from the snackbar" }
				assertTrue("the live region that is told of is the snackbar", shows(snackbar, DELETED))
				assertEquals("Alert", snackbar.paneTitle?.toString())
				assertTrue(
					"the snackbar offers its dismiss: ${snackbar.actionList}",
					AccessibilityAction.ACTION_DISMISS in snackbar.actionList,
				)
				assertTrue(snackbar.performAction(AccessibilityNodeInfo.ACTION_DISMISS))
			}
			ended(scenario, "Dismissed")
		}
	}

	@Test
	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.TIRAMISU)
	fun theSnackbarAndItsDismissButtonAreNamedInTheLocaleThatTheAppIsShownIn() {
		setAppLocale("ar")
		try {
			show { scenario ->
				tap(text(scenario, "Show snackbar with action"))
				shown(scenario, DELETED)
				assertEquals("تنبيه", onActivity(scenario) { snackbar(it).accessibilityPaneTitle?.toString() })
				tap(onScreen(scenario, "إغلاق"))
				ended(scenario, "Dismissed")
			}
		} finally {
			setAppLocale("")
		}
	}

	/** Shows the gallery's snackbars, chosen anew, to [check]. */
	private fun show(check: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			choose("Snackbars")
			texts(scenario) { texts -> texts.any { it.text == "Result: nothing yet" } }
			check(scenario)
		}
	}

	/** Waits until the snackbar shows [text], once its entrance has ended. */
	private fun shown(scenario: ActivityScenario<GpuiActivity>, text: String) {
		text(scenario, text)
		await("the snackbar's entrance to end") { onActivity(scenario) { entered(snackbar(it)) } }
	}

	/** Waits until the line says that [result] ended the last snackbar, and the snackbar with an action is gone. */
	private fun ended(scenario: ActivityScenario<GpuiActivity>, result: String) {
		texts(scenario) { texts -> texts.any { it.text == "Result: $result" } && texts.none { it.text == DELETED } }
	}

	private fun text(scenario: ActivityScenario<GpuiActivity>, text: String): Text =
		texts(scenario) { texts -> texts.any { it.text == text } }.first { it.text == text }

	/** The view of the snackbar that is shown, which is a polite live region. */
	private fun snackbar(activity: GpuiActivity): View =
		views(activity.findViewById(android.R.id.content)).single {
			it.accessibilityLiveRegion == View.ACCESSIBILITY_LIVE_REGION_POLITE
		}

	/** Whether [node], or a node in it, shows [text]. */
	private fun shows(node: AccessibilityNodeInfo, text: String): Boolean =
		node.text?.toString() == text ||
			(0 until node.childCount).any { index -> node.getChild(index)?.let { shows(it, text) } == true }

	private companion object {
		/** The message of the snackbar that goes by itself. */
		const val ARCHIVED = "Photo archived"

		/** The message of the snackbar with an action and a dismiss button. */
		const val DELETED = "Draft deleted"
	}
}
