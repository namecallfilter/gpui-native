package io.github.namecallfilter.gpui.examples

import android.app.Application
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import io.github.namecallfilter.gpui.GpuiHost
import java.util.concurrent.TimeUnit

/** Registers the method that has the example's Rust code called later. */
class BackgroundApp : Application() {
	override fun onCreate() {
		super.onCreate()
		GpuiHost.registerMethod("background.schedule_check") { arguments ->
			val check = OneTimeWorkRequestBuilder<CheckWorker>().setInitialDelay(arguments.getLong("seconds"), TimeUnit.SECONDS).build()
			WorkManager.getInstance(this).enqueue(check)
			Unit
		}
	}
}
