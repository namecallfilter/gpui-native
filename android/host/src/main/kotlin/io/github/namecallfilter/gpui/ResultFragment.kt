package io.github.namecallfilter.gpui

import android.app.Activity
import android.app.Fragment
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContract
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred

// Platform Fragment survives Activity recreation on any Activity subclass (no ComponentActivity requirement).
@Suppress("DEPRECATION")
internal class ResultFragment : Fragment() {
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) = complete(ActivityResult(resultCode, data))

	// Interrupted permission dialogs deliver empty arrays, so callers re-check grant status themselves.
	override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) =
		complete(ActivityResult(Activity.RESULT_OK, null))

	override fun onDestroy() {
		super.onDestroy()
		if (activity.isFinishing) takeWaiting()?.completeExceptionally(NoActivityException())
	}

	private fun complete(result: ActivityResult) {
		takeWaiting()?.complete(result)
		remove()
	}

	private fun takeWaiting() = waiting.remove(arguments.getString(REQUEST))

	private fun remove() {
		fragmentManager.beginTransaction().remove(this).commitAllowingStateLoss()
	}

	companion object {
		private const val REQUEST = "request"

		// Keyed by process-unique UUID so restored fragments from a killed process never collide; main thread only.
		private val waiting = HashMap<String, CompletableDeferred<ActivityResult>>()

		suspend fun <I, O> await(contract: ActivityResultContract<I, O>, input: I): O {
			val result = await { startActivityForResult(contract.createIntent(activity, input), 0) }
			return contract.parseResult(result.resultCode, result.data)
		}

		suspend fun awaitPermissions(permissions: List<String>) {
			await { requestPermissions(permissions.toTypedArray(), 0) }
		}

		private suspend fun await(start: ResultFragment.() -> Unit): ActivityResult {
			val request = UUID.randomUUID().toString()
			val result = CompletableDeferred<ActivityResult>()
			waiting[request] = result
			try {
				GpuiHost.withActivity { activity ->
					val fragment = ResultFragment()
					fragment.arguments = Bundle().apply { putString(REQUEST, request) }
					activity.fragmentManager.beginTransaction().add(fragment, null).commitNowAllowingStateLoss()
					try {
						fragment.start()
					} catch (e: Exception) {
						fragment.remove()
						throw e
					}
				}
				return result.await()
			} finally {
				waiting.remove(request)
			}
		}
	}
}
