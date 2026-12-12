package io.github.namecallfilter.gpui

import android.app.Activity
import android.app.PictureInPictureParams
import android.os.Build
import android.util.Log
import android.util.Rational
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

// Main thread only.
internal object PictureInPicture {
	val shown = MutableStateFlow(false)
	private var onLeave: PictureInPictureParams? = null

	fun registerMethods() {
		GpuiHost.registerMethod("gpui.enter_picture_in_picture") { arguments ->
			val params = params(arguments).build()
			GpuiHost.withActivity { it.enterPictureInPictureMode(params) }
		}
		WindowControls.register("gpui.set_picture_in_picture_on_leave") { activity, arguments ->
			val enters = !arguments.isNull("aspect_ratio")
			val params = if (enters) params(arguments) else PictureInPictureParams.Builder()
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
				ifAllowed { activity.setPictureInPictureParams(params.setAutoEnterEnabled(enters).build()) }
			} else {
				onLeave = if (enters) params.build() else null
			}
		}
		GpuiHost.registerStream("gpui.picture_in_picture_changes") { shown }
	}

	fun onUserLeaveHint(activity: Activity) {
		onLeave?.let { ifAllowed { activity.enterPictureInPictureMode(it) } }
	}

	private inline fun ifAllowed(ask: () -> Unit) {
		try {
			ask()
		} catch (e: IllegalStateException) {
			Log.w("gpui", "the Activity does not go into picture-in-picture as the user leaves it", e)
		}
	}

	// Android throws on PiP aspect ratios outside [1:2.39, 2.39:1] (common cinema ratios like 2.4:1 exceed this).
	private fun params(arguments: JSONObject): PictureInPictureParams.Builder {
		val ratio = arguments.getDouble("aspect_ratio").coerceIn(0.4185, 2.39)
		return PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 10_000).roundToInt(), 10_000))
	}
}
