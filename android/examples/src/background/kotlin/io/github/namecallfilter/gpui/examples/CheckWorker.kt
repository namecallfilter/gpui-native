package io.github.namecallfilter.gpui.examples

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.namecallfilter.gpui.AppCallException
import io.github.namecallfilter.gpui.GpuiHost

/** Has the app check for a message, and gives how many there are then as [MESSAGES]. */
class CheckWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
	override suspend fun doWork(): Result = try {
		Result.success(workDataOf(MESSAGES to GpuiHost.callApp(applicationContext, "background.check")))
	} catch (_: AppCallException) {
		Result.retry()
	}

	companion object {
		const val MESSAGES = "messages"
	}
}
