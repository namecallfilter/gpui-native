package io.github.namecallfilter.gpui

import android.view.InputDevice
import android.view.MotionEvent
import android.view.View

/**
 * Has each view it listens to take every touch that starts on it and every event of a pointer over it, such as a hover
 * or a turn of the scroll wheel, that the views in it pass on, so that none reaches a view drawn under it or a view
 * around it. A view around it that scrolls still takes a touch that drags far enough, as it does from any view in it.
 */
internal object Occlusion : View.OnTouchListener, View.OnGenericMotionListener {
	override fun onTouch(view: View, event: MotionEvent): Boolean {
		view.onTouchEvent(event)
		return true
	}

	override fun onGenericMotion(view: View, event: MotionEvent): Boolean {
		if (!event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) return false
		view.onGenericMotionEvent(event)
		return true
	}
}
