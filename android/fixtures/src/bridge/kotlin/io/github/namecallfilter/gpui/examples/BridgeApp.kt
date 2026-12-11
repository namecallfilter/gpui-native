package io.github.namecallfilter.gpui.examples

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import io.github.namecallfilter.gpui.GpuiHost
import kotlin.coroutines.resume
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine

/** Registers the methods and the stream that the example's Rust code asks for. */
class BridgeApp : Application() {
	override fun onCreate() {
		super.onCreate()
		GpuiHost.registerMethod("bridge.device") { mapOf("sdk" to Build.VERSION.SDK_INT) }
		GpuiHost.registerStream("bridge.battery_levels") { batteryLevels() }
		GpuiHost.registerMethod("bridge.wait_for_battery") { arguments ->
			val wanted = arguments.getInt("level")
			batteryLevels().first { it >= wanted }
		}
		GpuiHost.registerMethod("bridge.confirm") { arguments ->
			GpuiHost.withActivity { confirm(it, arguments.getString("question")) }
		}
	}

	/** The battery's level in percent, now and each time it changes. */
	private fun batteryLevels(): Flow<Int> = callbackFlow {
		val receiver = object : BroadcastReceiver() {
			override fun onReceive(context: Context, battery: Intent) {
				trySend(battery.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) * 100 / battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100))
			}
		}
		registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
		batteryReceivers++
		awaitClose {
			unregisterReceiver(receiver)
			batteryReceivers--
		}
	}.distinctUntilChanged()

	/** Asks [question] in a dialog of [activity], and returns whether the user said yes. */
	private suspend fun confirm(activity: Activity, question: String): Boolean = suspendCancellableCoroutine { answer ->
		val dialog = AlertDialog.Builder(activity)
			.setMessage(question)
			.setPositiveButton("Yes") { _, _ -> answer.resume(true) }
			.setNegativeButton("No") { _, _ -> answer.resume(false) }
			.setOnCancelListener { answer.resume(false) }
			.show()
		answer.invokeOnCancellation { dialog.dismiss() }
	}

	companion object {
		/** How many receivers listen for the battery's level. It belongs to the main thread. */
		var batteryReceivers = 0
			private set
	}
}
