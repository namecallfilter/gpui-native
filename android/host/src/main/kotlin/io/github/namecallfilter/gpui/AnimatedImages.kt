package io.github.namecallfilter.gpui

import android.graphics.Rect
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewTreeObserver

internal class AnimatedImages(private val host: View) : ViewTreeObserver.OnPreDrawListener {
	private val views = HashMap<Animatable, View>()
	private val sight = Rect()

	fun add(image: Drawable, view: View) {
		if (image is Animatable) views[image] = view
	}

	fun remove(image: Drawable) {
		if (image is Animatable && views.remove(image) != null) image.stop()
	}

	fun update() {
		val play = host.windowVisibility == View.VISIBLE && DurationScale.current() > 0f
		for ((image, view) in views) {
			if (play && view.isShown && view.getGlobalVisibleRect(sight)) image.start() else image.stop()
		}
	}

	override fun onPreDraw(): Boolean {
		update()
		return true
	}
}
