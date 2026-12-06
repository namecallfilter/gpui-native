package io.github.namecallfilter.gpui

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Choreographer

/**
 * Android's animator duration scale, which developer options and the accessibility setting that removes animations
 * set: how many times as long as its own an animation takes, or 0 while animations are off. Everything the host
 * animates reads it here.
 */
internal object DurationScale {
	/** The setting below Android 13, where [ValueAnimator] keeps its scale to itself, as a watch last read it. */
	private var setting = 1f

	/** The scale now. Below Android 13 it follows the setting only while a view [watch]es it. */
	fun current(): Float = when {
		Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> ValueAnimator.getDurationScale()
		// The window manager turns animators off in battery saver without changing the setting.
		!ValueAnimator.areAnimatorsEnabled() -> 0f
		else -> setting
	}

	/** Calls [changed] on the main thread each time the scale changes, until the watch this returns is closed. */
	fun watch(context: Context, changed: () -> Unit): AutoCloseable {
		val main = Handler(Looper.getMainLooper())
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			// ValueAnimator tells its listeners on a binder thread, and holds them weakly, so the watch holds this one.
			val listener = ValueAnimator.DurationScaleChangeListener { main.post { changed() } }
			ValueAnimator.registerDurationScaleChangeListener(listener)
			return AutoCloseable { ValueAnimator.unregisterDurationScaleChangeListener(listener) }
		}
		val resolver = context.contentResolver
		val read = {
			// The window manager gives animators the setting kept from 0 to 20.
			setting = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f).coerceIn(0f, 20f)
		}
		read()
		val flip = Flip(changed)
		val observer = object : ContentObserver(main) {
			override fun onChange(selfChange: Boolean) {
				read()
				flip.lookFor("the setting")
			}
		}
		resolver.registerContentObserver(
			Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
			false,
			observer,
		)
		val app = context.applicationContext
		val batterySaver = object : BroadcastReceiver() {
			override fun onReceive(context: Context, intent: Intent) = flip.lookFor("battery saver")
		}
		app.registerReceiver(batterySaver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), null, main)
		return AutoCloseable {
			resolver.unregisterContentObserver(observer)
			app.unregisterReceiver(batterySaver)
			flip.stop()
		}
	}
}

/**
 * Below Android 13, tells of each change of the setting or of battery saver, and of animators turning on or off after
 * it. The window manager pushes the scale to the process some time after either, and tells the process of nothing, so
 * after each this looks at each frame for animators to turn on or off, until they do or for [LIMIT] at most.
 */
private class Flip(private val changed: () -> Unit) : Choreographer.FrameCallback {
	private val choreographer = Choreographer.getInstance()

	/** Whether animators were on as the change was told, and when the look ends, in [System.nanoTime]'s time. */
	private var enabled = false
	private var since = 0L
	private var cause = ""

	fun lookFor(cause: String) {
		this.cause = cause
		enabled = ValueAnimator.areAnimatorsEnabled()
		changed()
		since = System.nanoTime()
		choreographer.removeFrameCallback(this)
		choreographer.postFrameCallback(this)
	}

	fun stop() = choreographer.removeFrameCallback(this)

	override fun doFrame(frameTimeNanos: Long) {
		val ms = (System.nanoTime() - since) / 1_000_000
		when {
			ValueAnimator.areAnimatorsEnabled() != enabled -> {
				Log.i("gpui", "flip: animators turned ${if (enabled) "off" else "on"} $ms ms after $cause changed")
				changed()
			}
			frameTimeNanos - since < LIMIT -> choreographer.postFrameCallback(this)
			else -> Log.i("gpui", "flip: animators stayed ${if (enabled) "on" else "off"} for $ms ms after $cause changed")
		}
	}

	private companion object {
		const val LIMIT = 10_000_000_000L
	}
}
