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

internal object DurationScale {
	// Pre-API 33 fallback; ValueAnimator.getDurationScale() was added in API 33.
	private var setting = 1f

	fun current(): Float {
		val scale = when {
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> ValueAnimator.getDurationScale()
			// Battery saver disables animators without changing Settings.Global.ANIMATOR_DURATION_SCALE.
			!ValueAnimator.areAnimatorsEnabled() -> 0f
			else -> setting
		}
		// Android passes NaN through to ValueAnimator, which treats it as 0 duration.
		return if (scale.isNaN()) 0f else scale
	}

	fun watch(context: Context, changed: () -> Unit): AutoCloseable {
		val main = Handler(Looper.getMainLooper())
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			// ValueAnimator invokes listeners on a binder thread and stores them weakly, so the AutoCloseable retains this ref.
			val listener = ValueAnimator.DurationScaleChangeListener { main.post { changed() } }
			ValueAnimator.registerDurationScaleChangeListener(listener)
			return AutoCloseable { ValueAnimator.unregisterDurationScaleChangeListener(listener) }
		}
		val resolver = context.contentResolver
		val read = {
			// WindowManager clamps ANIMATOR_DURATION_SCALE to [0, 20].
			setting = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f).coerceIn(0f, 20f)
		}
		read()
		val app = context.applicationContext
		val power = app.getSystemService(PowerManager::class.java)
		// Battery saver's animator-disable policy isn't readable, so poll via Flip while active.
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

// Pre-API 33 WindowManager pushes animator scale changes to the app asynchronously without a callback;
// poll per-frame for up to LIMIT until areAnimatorsEnabled() reflects the setting/battery-saver change.
private class Flip(
	private val changed: () -> Unit,
	private val settled: (enabled: Boolean) -> Boolean,
) : Choreographer.FrameCallback {
	private val choreographer = Choreographer.getInstance()
	private var enabled = false
	private var since = 0L
	private var stopped = false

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
		// WindowManager propagation takes ~1-22ms on API 29 emulator; err long so off->on transitions wake loops.
		const val LIMIT = 2_000_000_000L
	}
}
