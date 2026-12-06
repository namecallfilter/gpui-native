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
		val observer = object : ContentObserver(main) {
			override fun onChange(selfChange: Boolean) {
				read()
				changed()
			}
		}
		resolver.registerContentObserver(
			Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
			false,
			observer,
		)
		val app = context.applicationContext
		val batterySaver = object : BroadcastReceiver() {
			override fun onReceive(context: Context, intent: Intent) = changed()
		}
		app.registerReceiver(batterySaver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), null, main)
		return AutoCloseable {
			resolver.unregisterContentObserver(observer)
			app.unregisterReceiver(batterySaver)
		}
	}
}

