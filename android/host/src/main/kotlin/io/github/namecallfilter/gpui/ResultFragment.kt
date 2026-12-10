package io.github.namecallfilter.gpui

import android.app.Activity
import android.app.Fragment
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContract
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred

/**
 * Waits in an Activity for the result of one that it starts. Android makes the fragment again with the Activity and gives
 * it the result, so a request gets its result however often that happens, whichever class of Activity shows the app.
 */
@Suppress("DEPRECATION")
internal class ResultFragment : Fragment() {
	override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) = complete(ActivityResult(resultCode, data))

	// What the user granted is for the app to check, as a request that Android interrupts is told of no permission.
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

		/**
		 * The requests that wait for a result, by an id that no fragment from an earlier process of the app has. It belongs
		 * to the main thread.
		 */
		private val waiting = HashMap<String, CompletableDeferred<ActivityResult>>()

		/** Starts the Activity that [contract] asks for [input], and returns its result. */
		suspend fun <I, O> await(contract: ActivityResultContract<I, O>, input: I): O {
			val result = await { startActivityForResult(contract.createIntent(activity, input), 0) }
			return contract.parseResult(result.resultCode, result.data)
		}

		/** Asks the user for [permissions], and returns once they have answered. */
		suspend fun awaitPermissions(permissions: List<String>) {
			await { requestPermissions(permissions.toTypedArray(), 0) }
		}

		/** Has a fragment [start] an Activity from the one that shows the app, and waits for the result outside of both. */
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
