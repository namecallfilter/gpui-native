package io.github.namecallfilter.gpui.examples

import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Taps the lowest field that the form shows whole, which the keyboard comes up over, and checks that the field keeps
 * the focus and is in sight above the keyboard once the form has shrunk out of its way. The app keeps where the form
 * is scrolled from one test's activity to the next, so each test scrolls it first.
 */
@RunWith(AndroidJUnit4::class)
class FormTest {
	@Test
	fun aFieldLowInAFormAtItsStartKeepsTheFocusAboveTheKeyboard() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			scrolled(scenario) { list(it).scrollBy(0, -TOP) }
			tapLowestField(scenario)
		}
	}

	@Test
	fun aFieldLowInAScrolledFormKeepsTheFocusAboveTheKeyboard() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			scrolled(scenario) { list(it).scrollBy(0, -TOP) }
			scrolled(scenario) { list(it).run { scrollBy(0, getChildAt(0).height * 3 / 2) } }
			tapLowestField(scenario)
		}
	}

	/** Runs [scroll] on the activity, and waits until the form has laid out its rows where it scrolled them to. */
	private fun scrolled(scenario: ActivityScenario<GpuiActivity>, scroll: (GpuiActivity) -> Unit) {
		texts(scenario, ::rowsShown) { true }
		scenario.onActivity(scroll)
		texts(scenario, { rowsShown(it) && !list(it).isLayoutRequested }) { true }
	}

	private fun tapLowestField(scenario: ActivityScenario<GpuiActivity>) {
		val field = onActivity(scenario) { activity ->
			val list = list(activity)
			checkNotNull(field(slots(activity).last { it.bottom <= list.height }))
		}
		val bounds = onActivity(scenario) { Rect().also { field.getGlobalVisibleRect(it) } }
		try {
			tap(Text("", bounds))
			var seen = ""
			val deadline = SystemClock.uptimeMillis() + 10_000
			while (true) {
				val kept = onActivity(scenario) { activity ->
					val window = activity.window.decorView
					val keyboard = window.height - window.rootWindowInsets.getInsets(WindowInsets.Type.ime()).bottom
					val shown = Rect().also { list(activity).getGlobalVisibleRect(it) }
					val at = IntArray(2).also(field::getLocationInWindow)[1]
					val focused = activity.currentFocus === field
					seen = "the field is at $at to ${at + field.height} px and ${if (focused) "has" else "does not have"} " +
						"the focus, the form shows $shown, and the keyboard's top is at $keyboard px"
					window.rootWindowInsets.isVisible(WindowInsets.Type.ime()) && shown.bottom <= keyboard &&
						focused && at >= shown.top && at + field.height <= shown.bottom
				}
				if (kept) return
				check(SystemClock.uptimeMillis() < deadline) { "the field did not keep the focus in sight above the keyboard: $seen" }
				SystemClock.sleep(16)
			}
		} finally {
			// The app keeps the field's focus, and gives it to the next test's activity, whose keyboard it would bring up.
			scenario.onActivity { activity ->
				val view = activity.window.decorView
				view.findFocus()?.clearFocus()
				activity.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(view.windowToken, 0)
			}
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
	}
}
