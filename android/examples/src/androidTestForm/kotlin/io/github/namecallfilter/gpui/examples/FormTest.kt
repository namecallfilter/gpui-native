package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Taps the lowest field that the form shows whole, which the keyboard comes up over, and checks that the field keeps
 * the focus and stays in sight above the keyboard once the form has shrunk out of its way. The app keeps where the
 * form is scrolled, and which field has the focus, from one test's activity to the next, so each test starts with
 * nothing focused and scrolls the form first.
 */
@RunWith(AndroidJUnit4::class)
class FormTest {
	@Test
	fun aFieldLowInAFormAtItsStartKeepsTheFocusAboveTheKeyboard() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			unfocused(scenario)
			scrolled(scenario) { list(it).scrollBy(0, -TOP) }
			tapLowestField(scenario)
		}
	}

	@Test
	fun aFieldLowInAScrolledFormKeepsTheFocusAboveTheKeyboard() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			unfocused(scenario)
			scrolled(scenario) { list(it).scrollBy(0, -TOP) }
			scrolled(scenario) { list(it).run { scrollBy(0, getChildAt(0).height * 3 / 2) } }
			tapLowestField(scenario)
		}
	}

	/**
	 * Takes the focus from what has it and hides the keyboard, until neither comes back for focus that the app gives
	 * the activity.
	 */
	private fun unfocused(scenario: ActivityScenario<GpuiActivity>) {
		until(scenario, { "nothing has the focus and the keyboard is down" }) { activity ->
			val view = activity.window.decorView
			view.windowInsetsController?.hide(WindowInsets.Type.ime())
			view.findFocus()?.clearFocus()
			view.findFocus() == null && !view.rootWindowInsets.isVisible(WindowInsets.Type.ime())
		}
	}

	/** Runs [scroll] on the activity, and waits until the form has laid out its rows where it scrolled them to. */
	private fun scrolled(scenario: ActivityScenario<GpuiActivity>, scroll: (GpuiActivity) -> Unit) {
		texts(scenario, ::rowsShown) { true }
		scenario.onActivity(scroll)
		texts(scenario, { rowsShown(it) && !list(it).isLayoutRequested }) { true }
	}

	private fun tapLowestField(scenario: ActivityScenario<GpuiActivity>) {
		val (field, bounds) = onActivity(scenario) { activity ->
			val list = list(activity)
			val field = checkNotNull(field(slots(activity).last { it.bottom <= list.height }))
			field to Rect().also { field.getGlobalVisibleRect(it) }
		}
		tap(Text("", bounds))
		var seen = ""
		var keyboardTop = 0
		var keptSince = 0L
		until(scenario, { "the field did not keep the focus in sight above the keyboard for $HOLD ms: $seen" }) { activity ->
			val window = activity.window.decorView
			keyboardTop = window.height - window.rootWindowInsets.getInsets(WindowInsets.Type.ime()).bottom
			val shown = Rect().also { list(activity).getGlobalVisibleRect(it) }
			val at = IntArray(2).also(field::getLocationInWindow)[1]
			val focused = activity.currentFocus === field
			seen = "the field is at $at to ${at + field.height} px and ${if (focused) "has" else "does not have"} " +
				"the focus, the form shows $shown, and the keyboard's top is at $keyboardTop px"
			val kept = window.rootWindowInsets.isVisible(WindowInsets.Type.ime()) && shown.bottom <= keyboardTop &&
				focused && at >= shown.top && at + field.height <= shown.bottom
			val now = SystemClock.uptimeMillis()
			keptSince = if (!kept) 0L else if (keptSince == 0L) now else keptSince
			kept && now - keptSince >= HOLD
		}
		check(bounds.bottom > keyboardTop) { "the keyboard came up below the field, which was at ${bounds.top} to ${bounds.bottom} px: $seen" }
	}

	/** Waits until [condition] holds of the activity, and fails with what [what] says if it does not in ten seconds. */
	private fun until(scenario: ActivityScenario<GpuiActivity>, what: () -> String, condition: (GpuiActivity) -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario, condition)) {
			check(SystemClock.uptimeMillis() < deadline) { what() }
			SystemClock.sleep(16)
		}
	}

	/** The view of the field in [view], the view of a row or one in it. */
	private fun field(view: View): View? = when {
		view.javaClass.simpleName == "TextInputView" -> view
		view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { field(view.getChildAt(it)) }
		else -> null
	}

	private companion object {
		/** Farther than the form scrolls, so that a scroll back by it leaves the form at its start. */
		const val TOP = 1_000_000

		/** How long in ms the field is to stay focused in sight, past any layout that a late node or the keyboard makes. */
		const val HOLD = 500L
	}
}
