package io.github.namecallfilter.gpui.bench.gpui

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import io.github.namecallfilter.gpui.GpuiHost
import java.lang.ref.WeakReference

/**
 * Holds each Activity's report that it is fully drawn, which Macrobenchmark reads as the time to full display, until
 * the app's Rust code calls `bench.report_fully_drawn` once the Activity's screen shows all of its content. The
 * Activity then reports with its next frame, as an Activity of Compose's app does once its `ReportDrawnWhen` holds.
 */
class BenchApplication : Application() {
	/** The last Activity made, which has yet to report. */
	private var waiting: WeakReference<ComponentActivity>? = null

	override fun onCreate() {
		super.onCreate()
		registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
			override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
				val made = activity as? ComponentActivity ?: return
				made.fullyDrawnReporter.addReporter()
				waiting = WeakReference(made)
			}

			override fun onActivityStarted(activity: Activity) = Unit

			override fun onActivityResumed(activity: Activity) = Unit

			override fun onActivityPaused(activity: Activity) = Unit

			override fun onActivityStopped(activity: Activity) = Unit

			override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

			override fun onActivityDestroyed(activity: Activity) = Unit
		})
		GpuiHost.registerMethod("bench.report_fully_drawn") {
			waiting?.get()?.fullyDrawnReporter?.removeReporter()
			waiting = null
		}
	}
}
