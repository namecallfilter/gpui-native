package io.github.namecallfilter.gpui

import android.os.Build
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi

/**
 * [BackCallback.update] for [gpui], or null before Android 13: lint follows this check, and not one held in a field's
 * value.
 */
internal fun takeBackFor(gpui: GpuiView): ((Boolean) -> Unit)? =
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) BackCallback(gpui)::update else null

/**
 * Takes back from Android for [gpui] while it wants it, from Android 13 on: there an Activity whose
 * manifest sets `android:enableOnBackInvokedCallback` hears of back only through callbacks, which
 * the predictive back gesture asks before it starts whether one takes it.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class BackCallback(private val gpui: GpuiView) {
	/** The dispatcher the callback is registered with, while it is. */
	private var registered: OnBackInvokedDispatcher? = null

	/** Whether Android has shown the progress of a gesture since back started. */
	private var progressed = false

	// From Android 14 on, Android shows a gesture's progress to a callback that animates, and
	// starts back from the back button too, with no progress.
	private val callback: OnBackInvokedCallback =
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
			object : OnBackAnimationCallback {
				override fun onBackStarted(backEvent: BackEvent) {
					progressed = false
					gpui.backStarted()
				}

				override fun onBackProgressed(backEvent: BackEvent) {
					progressed = true
					gpui.backProgressed(backEvent.swipeEdge == BackEvent.EDGE_RIGHT, backEvent.progress)
				}

				override fun onBackInvoked() {
					gpui.back(gesture = progressed)
				}

				override fun onBackCancelled() = gpui.backCancelled()
			}
		} else {
			OnBackInvokedCallback { gpui.back(gesture = false) }
		}

	/** Takes back from the window that shows [gpui] if [wanted], and leaves it to Android if not. */
	fun update(wanted: Boolean) {
		val dispatcher = if (wanted) gpui.findOnBackInvokedDispatcher() else null
		if (dispatcher === registered) return
		registered?.unregisterOnBackInvokedCallback(callback)
		dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
		registered = dispatcher
	}
}
