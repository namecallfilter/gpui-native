package io.github.namecallfilter.gpui

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.json.JSONObject

/**
 * What the app asks of the window that shows it, with the methods that the Rust `Window` and `AppExt` call. Each
 * Activity that shows the app is given what the app last asked for with each, and keeps the rest of its window as it is.
 * It belongs to the main thread.
 */
internal object WindowControls {
	/** Gives an Activity what the app last asked for with each method, by the method's name. */
	private val asked = HashMap<String, (Activity) -> Unit>()

	fun registerMethods() {
		register("gpui.set_fullscreen") { activity, arguments ->
			setFullscreen(activity.window, arguments.getBoolean("fullscreen"))
		}
		register("gpui.set_keep_screen_on") { activity, arguments ->
			val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
			if (arguments.getBoolean("keep_on")) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
		}
		register("gpui.set_screen_orientation") { activity, arguments ->
			activity.requestedOrientation = when (arguments.get("orientation")) {
				"portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
				"landscape" -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
				else -> activity.packageManager.getActivityInfo(activity.componentName, 0).screenOrientation
			}
		}
	}

	/** Gives [activity], which shows the app or is about to, what the app asked for. */
	fun giveTo(activity: Activity) = asked.values.forEach { it(activity) }

	/** Registers a method as [name] that has [control] apply its arguments to each Activity that shows the app. */
	fun register(name: String, control: (activity: Activity, arguments: JSONObject) -> Unit) {
		GpuiHost.registerMethod(name) { arguments ->
			asked[name] = { control(it, arguments) }
			try {
				GpuiHost.withActivity { control(it, arguments) }
			} catch (_: NoActivityException) {
				// The next Activity is given it as it shows the app.
			}
		}
	}

	private fun setFullscreen(window: Window, fullscreen: Boolean) {
		val bars = WindowCompat.getInsetsController(window, window.decorView)
		if (fullscreen) {
			bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
			bars.hide(WindowInsetsCompat.Type.systemBars())
		} else {
			bars.show(WindowInsetsCompat.Type.systemBars())
		}
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) keepInsetsStable(window.decorView, !fullscreen)
	}

	/**
	 * Has Android 10 tell the window of [decor] of the insets of the system bars whether they show or not, if [stable], as
	 * a window drawn edge to edge has it, or only while they show.
	 */
	@Suppress("DEPRECATION")
	private fun keepInsetsStable(decor: View, stable: Boolean) {
		val flag = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
		decor.systemUiVisibility = if (stable) decor.systemUiVisibility or flag else decor.systemUiVisibility and flag.inv()
	}
}
