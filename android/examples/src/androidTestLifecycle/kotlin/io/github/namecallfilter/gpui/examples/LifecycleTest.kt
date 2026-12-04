package io.github.namecallfilter.gpui.examples

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ScrollView
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LifecycleTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()

	// UiAutomation adopts the shell's permissions from Android 10 on.
	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.Q)
	@Test
	fun anActivityMadeAfterAndroidDestroyedTheLastFindsWhatItShowedWhereItWas() {
		val note = "kept ${SystemClock.uptimeMillis() % 1000}"
		val (counts, before) = ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val counts = counts(texts(scenario) { it.size > NOTE && it[STATUS].text.startsWith("Resumed:") }[STATUS].text)
			scenario.onActivity { activity ->
				items(activity).scrollTo(0, ITEMS_SCROLLED)
				list(activity).scrollBy(0, ROWS_SCROLLED)
			}
			instrumentation.waitForIdleSync()
			scenario.onActivity { input(it).requestFocus() }
			instrumentation.sendStringSync(note)
			// The app hears of the scrolls before the keys that type the note.
			texts(scenario, ::rowsShown) { it.size > NOTE && it[NOTE].text == "Note: $note" }
			val before = onActivity(scenario, ::shown)

			// ActivityScenario launches no activity while "Don't keep activities" is on.
			alwaysFinish(true)
			try {
				instrumentation.uiAutomation.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
				await({ "the activity to be destroyed, where it is ${scenario.state}" }) { scenario.state == Lifecycle.State.DESTROYED }
			} finally {
				alwaysFinish(false)
			}
			counts to before
		}

		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			val (resumes, pauses) = counts
			val status = "Resumed: resumed ${resumes + 1} times, paused ${pauses + 1} times"
			texts(scenario, ::rowsShown) { it.size > NOTE && it[STATUS].text == status && it[NOTE].text == "Note: $note" }
			await({ "the activity to show $before, where it shows ${onActivity(scenario, ::shown)}" }) {
				onActivity(scenario, ::shown) == before
			}
		}
	}

	/** What the activity shows of the state that lives in views. */
	private data class Shown(val itemsScrolled: Int, val firstRow: String?, val firstRowTop: Int, val focused: String?)

	private fun shown(activity: GpuiActivity): Shown {
		val first = slots(activity).first()
		val focused = activity.currentFocus as? EditText
		return Shown(items(activity).scrollY, text(first), first.top, focused?.text?.toString())
	}

	/** How many times the app's top line says the activity was resumed, and paused. */
	private fun counts(status: String): Pair<Int, Int> {
		val (resumes, pauses) = Regex("""resumed (\d+) times, paused (\d+) times""").find(status)!!.destructured
		return resumes.toInt() to pauses.toInt()
	}

	private fun items(activity: GpuiActivity): ScrollView = find(activity.findViewById(android.R.id.content), ScrollView::class.java)

	private fun input(activity: GpuiActivity): EditText = find(activity.findViewById(android.R.id.content), EditText::class.java)

	private fun <T : View> find(view: View, kind: Class<T>): T =
		checkNotNull(search(view, kind)) { "the activity shows no ${kind.simpleName}" }

	private fun <T : View> search(view: View, kind: Class<T>): T? {
		if (kind.isInstance(view)) return kind.cast(view)
		if (view !is ViewGroup) return null
		return (0 until view.childCount).firstNotNullOfOrNull { search(view.getChildAt(it), kind) }
	}

	/** The first text in [view]. */
	private fun text(view: View): String? {
		if (view is ViewGroup) return (0 until view.childCount).firstNotNullOfOrNull { text(view.getChildAt(it)) }
		return view.createAccessibilityNodeInfo().text?.toString()
	}

	/**
	 * Turns "Don't keep activities" on if [always], and off if not: Android then destroys each
	 * activity as soon as it leaves the screen. It is what the developer option calls. Writing
	 * `always_finish_activities` with `settings put` does the same only once Android starts again.
	 */
	private fun alwaysFinish(always: Boolean) {
		val automation = instrumentation.uiAutomation
		automation.adoptShellPermissionIdentity("android.permission.SET_ALWAYS_FINISH")
		try {
			val service = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)
			val manager = Class.forName("android.app.IActivityManager")
			manager.getMethod("setAlwaysFinish", Boolean::class.javaPrimitiveType).invoke(service, always)
		} finally {
			automation.dropShellPermissionIdentity()
		}
	}

	private fun await(what: () -> String, done: () -> Boolean) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!done()) {
			check(SystemClock.uptimeMillis() < deadline) { "waited ten seconds for ${what()}" }
			SystemClock.sleep(16)
		}
	}

	private companion object {
		const val STATUS = 0
		const val NOTE = 1

		/** How far the items and the list are scrolled, in pixels: neither is a whole number of dp at most densities. */
		const val ITEMS_SCROLLED = 301
		const val ROWS_SCROLLED = 3001
	}
}
