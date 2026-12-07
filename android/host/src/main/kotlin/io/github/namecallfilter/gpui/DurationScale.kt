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
	fun current(): Float {
		val scale = when {
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> ValueAnimator.getDurationScale()
			// The window manager turns animators off in battery saver without changing the setting.
			!ValueAnimator.areAnimatorsEnabled() -> 0f
			else -> setting
		}
		// Android lets a setting of NaN through to animators, which then take no time.
		return if (scale.isNaN()) 0f else scale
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
		val app = context.applicationContext
		val power = app.getSystemService(PowerManager::class.java)
		// Battery saver turns animators off or not as its policy says, which an app cannot read, so in it a look runs.
		val flip = Flip(changed) { enabled -> !power.isPowerSaveMode && enabled == (setting != 0f) }
		val observer = object : ContentObserver(main) {
			override fun onChange(selfChange: Boolean) {
				read()
				flip.lookFor()
			}
		}
		resolver.registerContentObserver(
			Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
			false,
			observer,
		)
		val batterySaver = object : BroadcastReceiver() {
			override fun onReceive(context: Context, intent: Intent) = flip.lookFor()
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
 * after each, unless [settled] says animators already are as it leaves them, this looks at each frame for animators to
 * turn on or off, until they do or for [LIMIT] at most.
 */
private class Flip(
	private val changed: () -> Unit,
	private val settled: (enabled: Boolean) -> Boolean,
) : Choreographer.FrameCallback {
	private val choreographer = Choreographer.getInstance()

	/** Whether animators were on as the last change was told, and when, in [System.nanoTime]'s time. */
	private var enabled = false
	private var since = 0L

	/** Whether the watch has ended. A change already queued on the main thread for the setting's observer comes after. */
	private var stopped = false

	/** Tells of a change, and looks for animators to turn on or off after it if they have yet to, in place of a look. */
	fun lookFor() {
		if (stopped) return
		enabled = ValueAnimator.areAnimatorsEnabled()
		changed()
		choreographer.removeFrameCallback(this)
		if (settled(enabled)) return
		since = System.nanoTime()
		choreographer.postFrameCallback(this)
	}

	fun stop() {
		stopped = true
		choreographer.removeFrameCallback(this)
	}

	override fun doFrame(frameTimeNanos: Long) {
		when {
			ValueAnimator.areAnimatorsEnabled() != enabled -> changed()
			frameTimeNanos - since < LIMIT -> choreographer.postFrameCallback(this)
		}
	}

	private companion object {
		/**
		 * On CI's Android 10 emulator, the window manager's push came 1 to 22 ms after the setting or battery saver
		 * changed, where it came after the change at all. A flip from on to off that the look misses is righted by the
		 * next frame that reads the scale, but one from off to on leaves a looping value standing, so the look errs long.
		 */
		const val LIMIT = 2_000_000_000L
	}
}
