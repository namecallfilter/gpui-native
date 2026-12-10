package io.github.namecallfilter.gpui

import android.graphics.Rect
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewTreeObserver

/**
 * Plays the animated images that the views in [host] show, each only while its view is in sight, the window is visible
 * and the system's animators are on. It looks before each frame is drawn, as what scrolls, moves or hides a view has one
 * drawn. An image that stops stands at the frame it is at, and plays from its first frame when it plays again.
 */
internal class AnimatedImages(private val host: View) : ViewTreeObserver.OnPreDrawListener {
	private val views = HashMap<Animatable, View>()
	private val sight = Rect()

	/** Plays [image] if it is animated, which [view] shows, until it is [remove]d. */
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
