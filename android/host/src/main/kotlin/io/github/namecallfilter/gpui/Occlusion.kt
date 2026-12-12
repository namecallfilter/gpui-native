package io.github.namecallfilter.gpui

import android.view.InputDevice
import android.view.MotionEvent
import android.view.View

// Consumes touch and pointer events on occluding views so they don't fall through to siblings beneath.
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
