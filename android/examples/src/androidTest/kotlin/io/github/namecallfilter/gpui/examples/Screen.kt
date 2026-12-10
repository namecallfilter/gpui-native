package io.github.namecallfilter.gpui.examples

import android.accessibilityservice.AccessibilityServiceInfo
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.namecallfilter.gpui.GpuiActivity

/** A text node's content and where it is on the screen. */
internal data class Text(val text: String, val bounds: Rect)

/**
 * The texts on screen, top to bottom, once [ready] accepts them, each has been laid out and the
 * window has focus. A window is laid out before it is shown, and until it is shown a touch at one
 * of its texts goes to the window behind it. A text that is scrolled out of sight is not on screen.
 *
 * [settled] is asked of the activity as it is when the texts are read, where what [ready] reads
 * of the activity can have changed since.
 */
internal fun <A : Activity> texts(
	scenario: ActivityScenario<A>,
	settled: (A) -> Boolean = { true },
	ready: (List<Text>) -> Boolean,
): List<Text> {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val (texts, shown) = onActivity(scenario) { activity ->
			val texts = ArrayList<Text>()
			collect(activity.findViewById(android.R.id.content), texts)
			texts to (activity.hasWindowFocus() && settled(activity))
		}
		if (shown && ready(texts) && texts.none { it.bounds.isEmpty }) return texts
		check(SystemClock.uptimeMillis() < deadline) { "the app showed $texts, and the window manager has ${focus()}" }
		SystemClock.sleep(16)
	}
}

/** The window manager's line about which window has focus. */
private fun focus(): String = shell("dumpsys window").lineSequence().first { "mCurrentFocus" in it }.trim()

/** What [command] writes, once it is done. It runs as the shell user, with no shell to quote its words. */
internal fun shell(command: String): String {
	val output = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)
	return ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes().decodeToString() }
}

/**
 * Has Android show the app in [locale], a language tag, before the user's own locales, or in those alone if it is empty.
 * Android makes the app's activity again for it, unless the manifest says that the activity takes the change itself.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun setAppLocale(locale: String) {
	val app = InstrumentationRegistry.getInstrumentation().targetContext.packageName
	shell("cmd locale set-app-locales $app --locales $locale".trim())
}

/** Runs [test] while Android shows the app in Arabic, and so from right to left. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal fun inArabic(test: () -> Unit) {
	setAppLocale("ar-EG")
	try {
		test()
	} finally {
		setAppLocale("")
	}
}

private fun collect(view: View, texts: MutableList<Text>) {
	if (view is ViewGroup) {
		for (index in 0 until view.childCount) collect(view.getChildAt(index), texts)
		return
	}
	val text = view.createAccessibilityNodeInfo().text ?: return
	val bounds = Rect()
	val inSight = view.getGlobalVisibleRect(bounds)
	if (inSight || !view.isLaidOut) texts.add(Text(text.toString(), bounds))
}

internal fun <A : Activity, T> onActivity(scenario: ActivityScenario<A>, read: (A) -> T): T {
	var result: T? = null
	scenario.onActivity { result = read(it) }
	@Suppress("UNCHECKED_CAST")
	return result as T
}

/**
 * What [read] reads of the resumed activity on the main thread, without waiting for the thread to be idle as
 * [onActivity] does: a screen laid out on every frame, as one with a layout prop or a text that follows a moving value
 * is, leaves a slow device no idle time until the value stops.
 */
internal fun <T> now(read: (GpuiActivity) -> T): T {
	var result: Result<T>? = null
	InstrumentationRegistry.getInstrumentation().runOnMainSync {
		// What the main thread throws would end the process, where this test thread fails only the test.
		result = runCatching {
			read(ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).single() as GpuiActivity)
		}
	}
	return result!!.getOrThrow()
}

/**
 * Stops the resumed activity for [stopped], by a [Cover] in front of it, and then resumes it, without waiting for the
 * main thread to be idle as [ActivityScenario.moveToState] does, which a screen drawn on every frame keeps a slow device
 * from being. The system stops an activity once the one in front of it is idle, and the cover's main thread is another
 * process's.
 */
internal fun <T> whileStopped(stopped: () -> T): T {
	val activity = now { it }
	val context = InstrumentationRegistry.getInstrumentation().context
	val cover = Intent(context, Cover::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
	context.startActivity(cover)
	awaitStage(activity, Stage.STOPPED)
	try {
		return stopped()
	} finally {
		context.startActivity(cover.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
		awaitStage(activity, Stage.RESUMED)
	}
}

/**
 * Waits until [activity] is in [stage], which the main thread tells without waiting to be idle. A stop has taken up to
 * 6 s on a loaded emulator, as the cover's process starts and draws, so the wait gives it five times that.
 */
internal fun awaitStage(activity: Activity, stage: Stage) {
	val start = SystemClock.uptimeMillis()
	while (true) {
		var seen: Stage? = null
		InstrumentationRegistry.getInstrumentation().runOnMainSync {
			seen = ActivityLifecycleMonitorRegistry.getInstance().getLifecycleStageOf(activity)
		}
		if (seen == stage) return
		val waited = SystemClock.uptimeMillis() - start
		check(waited < 30_000) { "the activity is still $seen after $waited ms, not $stage" }
		SystemClock.sleep(16)
	}
}

/** Touches the screen at the middle of [text] and lifts, as a finger does. */
internal fun tap(text: Text) {
	val down = SystemClock.uptimeMillis()
	touch(text, MotionEvent.ACTION_DOWN, down)
	touch(text, MotionEvent.ACTION_UP, down)
}

/** Touches the screen at the point [x], [y] and lifts, as a finger does. */
internal fun tap(x: Int, y: Int) = tap(Text("", Rect(x, y, x, y)))

/**
 * Has a pointer of the tool [tool], a mouse or a stylus, do [action] at ([x], [y]) on the screen, and the views take it
 * before this returns.
 */
internal fun hover(
	scenario: ActivityScenario<GpuiActivity>,
	action: Int,
	x: Int,
	y: Int,
	tool: Int = MotionEvent.TOOL_TYPE_MOUSE,
) = onActivity(scenario) {
	val window = IntArray(2).also { at -> it.window.decorView.getLocationOnScreen(at) }
	val pointer = MotionEvent.PointerProperties().apply { toolType = tool }
	val coords = MotionEvent.PointerCoords().apply {
		this.x = (x - window[0]).toFloat()
		this.y = (y - window[1]).toFloat()
	}
	val source = if (tool == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_MOUSE
	val time = SystemClock.uptimeMillis()
	val event = MotionEvent.obtain(time, time, action, 1, arrayOf(pointer), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, source, 0)
	it.window.decorView.dispatchGenericMotionEvent(event)
	event.recycle()
}

/** Sends one event of a touch that went down at [downTime] in the middle of [text]. */
internal fun touch(text: Text, action: Int, downTime: Long) {
	val event = motion(text, action, downTime)
	inject(event)
	event.recycle()
}

/**
 * Sends [event] of a touch, once Android takes it for the app. Android refuses a touch where the window on top is not
 * one of the app's, as a window still in a transition or a keyboard on its way out can be for a moment after the app's
 * window has focus. Sending a touch is the only way to ask whether Android takes it, and a refused down delivers
 * nothing, so sending it again cannot tap twice: while Android refuses a down, this logs it and sends it again, for
 * five seconds at most, as Android drops an event ten seconds old. The down keeps its times, so the touch reads as
 * having waited that long. Anything else Android refuses fails at once: a refused move or lift means something took
 * the screen in the middle of the touch.
 */
internal fun inject(event: MotionEvent) {
	val deadline = SystemClock.uptimeMillis() + 5_000
	while (true) {
		try {
			InstrumentationRegistry.getInstrumentation().sendPointerSync(event)
			return
		} catch (error: IllegalArgumentException) {
			// Android tells why it refused an event only in the message.
			val elsewhere = "was not directed at a window owned by uid" in error.message.orEmpty()
			if (!elsewhere || event.actionMasked != MotionEvent.ACTION_DOWN) throw error
			val point = "(${event.x}, ${event.y})"
			if (SystemClock.uptimeMillis() >= deadline) {
				throw IllegalStateException(
					"for five seconds Android refused a touch at $point as not over the app's window, and the window " +
						"manager has ${focus()}",
					error,
				)
			}
			Log.w(TAG, "Android refused a touch at $point as not over the app's window; sending it again")
			SystemClock.sleep(100)
		}
	}
}

/** The tag of what the helpers log, in the logcat that each test's results keep. */
private const val TAG = "Screen"

internal fun motion(text: Text, action: Int, downTime: Long): MotionEvent {
	val x = text.bounds.exactCenterX()
	val y = text.bounds.exactCenterY()
	val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
	event.source = InputDevice.SOURCE_TOUCHSCREEN
	return event
}

/** [action] when it is the second of an event's fingers that does it. */
internal fun second(action: Int): Int = action or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)

/**
 * Sends the event of a touch that went down at [downTime] in which a finger does [action]. Each
 * of [fingers] is the id of a finger that is down and the text it is in the middle of.
 */
internal fun fingers(action: Int, downTime: Long, vararg fingers: Pair<Int, Text>) {
	val properties = Array(fingers.size) { index ->
		MotionEvent.PointerProperties().also {
			it.id = fingers[index].first
			it.toolType = MotionEvent.TOOL_TYPE_FINGER
		}
	}
	val coords = Array(fingers.size) { index ->
		MotionEvent.PointerCoords().also {
			it.x = fingers[index].second.bounds.exactCenterX()
			it.y = fingers[index].second.bounds.exactCenterY()
			it.pressure = 1f
			it.size = 1f
		}
	}
	val event = MotionEvent.obtain(
		downTime,
		SystemClock.uptimeMillis(),
		action,
		fingers.size,
		properties,
		coords,
		0,
		0,
		1f,
		1f,
		0,
		0,
		InputDevice.SOURCE_TOUCHSCREEN,
		0,
	)
	inject(event)
	event.recycle()
}

/**
 * Types [text] in the view of [activity] that has focus, with the keys of a keyboard that is
 * plugged in. Android hands a key to the keyboard app first, which can keep it, so these go to the
 * activity, which hands them down to the view with focus.
 */
internal fun type(activity: Activity, text: String) {
	val keys = checkNotNull(KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray())) {
		"no keys type \"$text\""
	}
	for (key in keys) activity.dispatchKeyEvent(key)
}

/**
 * Types [text] in [input] as an on-screen keyboard does, after the word that the keyboard composes, which a keyboard
 * taking the input may make of the word at the cursor: Gboard does on API 29.
 */
internal fun commit(input: View, text: String) {
	input.onCreateInputConnection(EditorInfo())!!.run {
		finishComposingText()
		commitText(text, 1)
	}
}

/**
 * Presses the key [code] with the modifier keys [meta] held, as [type] does. Android moves focus
 * for a Tab or an arrow that the views pass on, and takes the window out of touch mode for a key,
 * in its routing of the key, which these keys skip.
 */
internal fun press(activity: Activity, code: Int, meta: Int = 0) {
	val now = SystemClock.uptimeMillis()
	for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
		activity.dispatchKeyEvent(KeyEvent(now, now, action, code, 0, meta))
	}
}

/**
 * Takes the window of [scenario]'s activity out of touch mode, where only a view that a touch can focus takes focus,
 * as a key would. `Instrumentation.setInTouchMode` does not: before Android 13 it tells only the window manager, and a
 * window that is shown hears of it only as it next gains focus.
 */
internal fun <A : Activity> leaveTouchMode(scenario: ActivityScenario<A>) {
	scenario.onActivity { activity ->
		val window = activity.window.decorView
		// It also asks focus for the view it is called on: the view that has focus keeps it, and asked of the window,
		// focus goes to the first of its views that takes it.
		(window.findFocus() ?: window).requestFocusFromTouch()
	}
}

/**
 * What covers the window that [view] is in at each of its edges, of the [WindowInsetsCompat.Type]s [types]. The
 * platform's own types are Android 11's, where androidx's read the same from Android 10's insets.
 */
internal fun insets(view: View, types: Int): Insets = rootInsets(view).getInsets(types)

/**
 * Takes the focus from what has it in [scenario]'s activity and hides the keyboard, until neither comes back for focus
 * that the app gives the activity, and then [awaitKeyboardGone].
 */
internal fun <A : Activity> unfocus(scenario: ActivityScenario<A>) {
	await("nothing to have focus and the keyboard to be down") {
		onActivity(scenario) { activity ->
			val window = activity.window.decorView
			WindowCompat.getInsetsController(activity.window, window).hide(WindowInsetsCompat.Type.ime())
			window.findFocus()?.clearFocus()
			window.findFocus() == null && !keyboardShown(window)
		}
	}
	awaitKeyboardGone(scenario)
}

/**
 * Waits until the keyboard is gone from [scenario]'s activity and a touch can no longer land on it. The input
 * dispatcher sends the keyboard app's window the touches that land on it while the window slides away, after the
 * window's insets and the keyboard app say the keyboard is gone, and a tap there is refused, as it goes to another app.
 */
internal fun <A : Activity> awaitKeyboardGone(scenario: ActivityScenario<A>) {
	await("the keyboard to go") { !onActivity(scenario) { keyboardShown(it.window.decorView) } }
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (true) {
		val windows = shell("dumpsys input").lines().filter { DISPATCHED_WINDOW.containsMatchIn(it) }
		// Android 10 tells a window's visibility as `visible=true`, and Android 17 as an `inputConfig=` without
		// `NOT_VISIBLE`.
		check(windows.any { "visible=" in it || "inputConfig=" in it }) { "dumpsys input tells no window's visibility: $windows" }
		val keyboard = windows.filter { "InputMethod" in it && ("visible=true" in it || "inputConfig=" in it && "NOT_VISIBLE" !in it) }
		if (keyboard.isEmpty()) return
		check(SystemClock.uptimeMillis() < deadline) { "the keyboard's window still took touches after ten seconds: $keyboard" }
		SystemClock.sleep(16)
	}
}

/** The start of a line of `dumpsys input` about a window that the input dispatcher sends touches to. */
private val DISPATCHED_WINDOW = Regex("""^\s*\d+: name=""")

private fun rootInsets(view: View): WindowInsetsCompat =
	checkNotNull(ViewCompat.getRootWindowInsets(view)) { "$view is in no window" }

/** The state that accessibility services are told [info]'s view is in, such as a slider's value. */
internal fun stateDescription(info: AccessibilityNodeInfo): String? =
	AccessibilityNodeInfoCompat.wrap(info).stateDescription?.toString()

/**
 * Clicks the element labelled [label] as an accessibility service does, with no touch. The click
 * is made before this returns.
 */
internal fun click(activity: GpuiActivity, label: String) = click(element(activity, label), label)

/** Clicks [view], which shows [label], as [click] clicks the element labelled [label]. */
internal fun click(view: View, label: String) {
	check(view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null)) { "$label cannot be clicked" }
}

/** The color that the element labelled [label] draws at its top left corner, as `0xAARRGGBB`. */
internal fun color(activity: GpuiActivity, label: String): Int {
	val element = element(activity, label)
	val bitmap = Bitmap.createBitmap(element.width, element.height, Bitmap.Config.ARGB_8888)
	element.draw(Canvas(bitmap))
	return bitmap.getPixel(0, 0)
}

/** The view of the text [text]. */
internal fun textView(activity: GpuiActivity, text: String): View =
	checkNotNull(textViewOrNull(activity, text)) { "nothing shows $text" }

/** The view of the text [text], if anything shows it. */
internal fun textViewOrNull(activity: GpuiActivity, text: String): View? = find(activity.findViewById(android.R.id.content), text)

/** The view [places] after that of the text [text], or before it where [places] is negative, in the view that holds both. */
internal fun neighbor(activity: GpuiActivity, text: String, places: Int): View {
	val view = textView(activity, text)
	val parent = view.parent as ViewGroup
	return parent.getChildAt(parent.indexOfChild(view) + places)
}

/** The view that holds that of the text [label], which is of the nearest element around the text that does more than lay it out. */
internal fun element(activity: GpuiActivity, label: String): View =
	checkNotNull(elementOrNull(activity, label)) { "nothing shows $label" }

/** The view that accessibility services are told is [label], as an element that shows no text is. */
internal fun described(activity: GpuiActivity, label: String): View =
	checkNotNull(describedOrNull(activity, label)) { "nothing is labelled $label" }

/** The view that accessibility services are told is [label], if any is. */
internal fun describedOrNull(activity: GpuiActivity, label: String): View? {
	val found = ArrayList<View>()
	activity.findViewById<View>(android.R.id.content).findViewsWithText(found, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
	return found.firstOrNull { it.contentDescription?.toString() == label }
}

/** The view that holds that of the text [label], as [element] finds it, if anything shows the text. */
internal fun elementOrNull(activity: GpuiActivity, label: String): View? =
	textViewOrNull(activity, label)?.parent as View?

/** Takes the app's view out of its window and puts it back. */
internal fun reattach(activity: Activity) {
	val content = activity.findViewById<ViewGroup>(android.R.id.content)
	val view = content.getChildAt(0)
	content.removeView(view)
	content.addView(view)
}

/** The texts that accessibility services find in the active window, from its root down, in the order they read them. */
internal fun accessibleTexts(): Set<String> {
	val texts = LinkedHashSet<String>()
	InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow?.let { collectAccessible(it, texts) }
	return texts
}

private fun collectAccessible(node: AccessibilityNodeInfo, texts: MutableSet<String>) {
	node.text?.let { texts.add(it.toString()) }
	for (index in 0 until node.childCount) node.getChild(index)?.let { collectAccessible(it, texts) }
}

/** Whether the keyboard shows over the window of [view]. */
internal fun keyboardShown(view: View): Boolean = rootInsets(view).isVisible(WindowInsetsCompat.Type.ime())

/**
 * Runs [block] while the tests' own accessibility service sees only the views that are important for accessibility,
 * as a screen reader does: by default it sees every view.
 */
internal fun <T> asAScreenReader(block: () -> T): T {
	val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
	val info = automation.serviceInfo
	val flags = info.flags
	info.flags = flags and AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS.inv()
	automation.serviceInfo = info
	try {
		return block()
	} finally {
		info.flags = flags
		automation.serviceInfo = info
	}
}

/**
 * Runs [block] with touch exploration on, as a screen reader such as TalkBack turns it on: the tests' own accessibility
 * service asks for it, so no other service is needed. The service is shared by every later test in the process, so it
 * stops asking once [block] ends, whether it fails or not. While touch exploration is on, a touch that a test sends
 * explores the screen rather than tapping it, so [block] acts through accessibility actions.
 */
internal fun <T> withTouchExploration(block: () -> T): T {
	val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
	val info = automation.serviceInfo
	val flags = info.flags
	info.flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE
	automation.serviceInfo = info
	try {
		await("touch exploration to be on") { touchExploration() }
		return block()
	} finally {
		info.flags = flags
		automation.serviceInfo = info
		await("touch exploration to be off") { !touchExploration() }
	}
}

/** Whether the app's process has heard that touch exploration is on. */
private fun touchExploration(): Boolean =
	InstrumentationRegistry.getInstrumentation().targetContext.getSystemService(AccessibilityManager::class.java)
		.isTouchExplorationEnabled

/** Waits until the app's process hears that an accessibility service is on, as the tests' own is. */
internal fun servicesOn(scenario: ActivityScenario<GpuiActivity>) {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (!onActivity(scenario) { it.getSystemService(AccessibilityManager::class.java).isEnabled }) {
		check(SystemClock.uptimeMillis() < deadline) { "the app never heard that a service is on" }
		SystemClock.sleep(16)
	}
}

/** Waits until [done], which is [what]. */
internal fun await(what: String, done: () -> Boolean) {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (!done()) {
		check(SystemClock.uptimeMillis() < deadline) { "waited ten seconds for $what" }
		SystemClock.sleep(16)
	}
}

/**
 * Waits until this process sees animators turned [on] or off, as the system's settings were last told. A process reads
 * the setting once, as it first reaches the window manager, and from then on hears of a change only through a window it
 * has shown, so a test changes the setting and waits for it only once [scenario] has shown its activity.
 */
internal fun awaitAnimators(scenario: ActivityScenario<GpuiActivity>, on: Boolean) {
	val deadline = SystemClock.uptimeMillis() + 10_000
	while (ValueAnimator.areAnimatorsEnabled() != on) {
		check(SystemClock.uptimeMillis() < deadline) { "animators are still ${if (on) "off" else "on"}" }
		SystemClock.sleep(16)
	}
}

/**
 * Turns the system's animators [on] or off, and waits until this process sees it, which it can once [scenario] has shown
 * its activity.
 */
internal fun animations(scenario: ActivityScenario<GpuiActivity>, on: Boolean) {
	shell("settings put global animator_duration_scale ${if (on) 1 else 0}")
	awaitAnimators(scenario, on)
}

/**
 * Runs [test] with the system's animators on, which an emulator set up for tests has off, each taking [durationScale]
 * times as long as its own, and puts their scale back after. It does so once [scenario] has shown its activity, as
 * [awaitAnimators] needs, so where animators are off the scenario launches and closes with any loop standing still:
 * launching and closing wait for the main thread to be idle, which a loop that draws every frame can keep it from being.
 */
internal fun withAnimators(scenario: ActivityScenario<GpuiActivity>, durationScale: Int = 1, test: () -> Unit) {
	val scale = shell("settings get global animator_duration_scale").trim()
	shell("settings put global animator_duration_scale $durationScale")
	awaitAnimators(scenario, on = true)
	try {
		test()
	} finally {
		shell(if (scale == "null") "settings delete global animator_duration_scale" else "settings put global animator_duration_scale $scale")
		awaitAnimators(scenario, on = scale == "null" || scale.toFloat() != 0f)
	}
}

private fun find(view: View, text: String): View? {
	if (view is ViewGroup) {
		return (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), text) }
	}
	return view.takeIf { it.createAccessibilityNodeInfo().text?.toString() == text }
}
