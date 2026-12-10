package io.github.namecallfilter.gpui.examples

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import io.github.namecallfilter.gpui.AppCallException
import io.github.namecallfilter.gpui.GpuiHost
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Gives the app a message in the place of a push service, such as a `FirebaseMessagingService`. Its manifest entry lets adb
 * send one:
 *
 * ```sh
 * adb shell am broadcast --include-stopped-packages \
 *     -n io.github.namecallfilter.gpui.background/io.github.namecallfilter.gpui.examples.PushReceiver \
 *     --es text Hello --es link gpui-background://hello
 * ```
 */
class PushReceiver : BroadcastReceiver() {
	override fun onReceive(context: Context, intent: Intent) {
		val message = JSONObject().put("text", intent.getStringExtra("text")).put("link", intent.getStringExtra("link"))
		// Android keeps the process until the result is finished, for ten seconds at most.
		val result = goAsync()
		MainScope().launch {
			try {
				GpuiHost.callApp(context, "background.push", message)
			} catch (e: AppCallException) {
				Log.w("background", "the app took no message", e)
			} finally {
				result.finish()
			}
		}
	}
}
