package io.github.namecallfilter.gpui.bench.gpui

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import io.github.namecallfilter.gpui.GpuiHost
import java.lang.ref.WeakReference

// Holds Activity.reportFullyDrawn() until Rust calls bench.report_fully_drawn, matching Compose's ReportDrawnWhen.
class BenchApplication : Application() {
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
