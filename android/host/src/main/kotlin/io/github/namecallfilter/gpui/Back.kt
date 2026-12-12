package io.github.namecallfilter.gpui

import android.os.Build
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi

// Inline SDK check so Android Lint recognizes the API 33 guard (it cannot trace through a stored field).
internal fun takeBackFor(gpui: GpuiView): ((Boolean) -> Unit)? =
	if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) BackCallback(gpui)::update else null

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class BackCallback(private val gpui: GpuiView) {
	private var registered: OnBackInvokedDispatcher? = null
	private var progressed = false

	// On Android 14+, OnBackAnimationCallback receives onBackStarted even for button presses (with no onBackProgressed).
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

	fun update(wanted: Boolean) {
		val dispatcher = if (wanted) gpui.findOnBackInvokedDispatcher() else null
		if (dispatcher === registered) return
		registered?.unregisterOnBackInvokedCallback(callback)
		dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
		registered = dispatcher
	}
}
