package io.github.namecallfilter.gpui

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.app.ActivityCompat
import androidx.core.app.ShareCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onSubscription
import org.json.JSONObject

/**
 * What the app has Android do through intents: ask the user for permissions, open the system's pickers and its share sheet,
 * and open the app. The app's library has the arguments and the values of these methods and of the stream in `intents.rs`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal object SystemIntents {
	private const val GRANTED = "granted"

	/** The intents that opened the app, of which it replays those that no stream has been given. */
	private val intents = MutableSharedFlow<Map<String, String?>>(replay = Int.MAX_VALUE)

	fun register() {
		GpuiHost.registerStream("gpui.intents") { intents.onSubscription { intents.resetReplayCache() } }
		GpuiHost.registerMethod("gpui.check_permissions") { permissionStatuses(it.strings("permissions")) }
		GpuiHost.registerMethod("gpui.request_permissions") { requestPermissions(it.strings("permissions")) }
		GpuiHost.registerMethod("gpui.pick_media") { pickMedia(it.getString("kind"), it.getLong("limit")) }
		GpuiHost.registerMethod("gpui.pick_files") { pickFiles(it.strings("mime_types"), it.getBoolean("multiple")) }
		GpuiHost.registerMethod("gpui.share") { share(it) }
	}

	/** Gives the app [intent], as [GpuiHost.deliverIntent] says. */
	fun deliver(intent: Intent) {
		if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
		intents.tryEmit(mapOf("action" to intent.action, "data" to intent.dataString))
		if (intents.subscriptionCount.value > 0) intents.resetReplayCache()
	}

	private suspend fun permissionStatuses(permissions: List<String>): Map<String, String> = GpuiHost.withActivity { activity ->
		permissions.associateWith { permission ->
			when {
				ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED -> GRANTED
				ActivityCompat.shouldShowRequestPermissionRationale(activity, permission) -> "show_rationale"
				else -> "denied"
			}
		}
	}

	private suspend fun requestPermissions(permissions: List<String>): Map<String, String> {
		val statuses = permissionStatuses(permissions)
		// Android pauses the Activity to answer even a request of permissions that the app has.
		if (statuses.values.all { it == GRANTED }) return statuses
		ResultFragment.awaitPermissions(permissions)
		return permissionStatuses(permissions)
	}

	private suspend fun pickMedia(kind: String, limit: Long): List<String> {
		val request = PickVisualMediaRequest(
			when (kind) {
				"images" -> PickVisualMedia.ImageOnly
				"videos" -> PickVisualMedia.VideoOnly
				"images_and_videos" -> PickVisualMedia.ImageAndVideo
				else -> throw IllegalArgumentException("no kind of media is $kind")
			},
		)
		val most = limit.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
		val picked = if (most == 1) {
			listOfNotNull(ResultFragment.await(PickVisualMedia(), request))
		} else {
			ResultFragment.await(PickMultipleVisualMedia(most), request)
		}
		// The document picker, which stands in where there is no photo picker, has no limit.
		return picked.take(most).map(Uri::toString)
	}

	private suspend fun pickFiles(mimeTypes: List<String>, multiple: Boolean): List<String> {
		val contract = object : OpenMultipleDocuments() {
			override fun createIntent(context: Context, input: Array<String>) = super.createIntent(context, input)
				.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, multiple)
				.addCategory(Intent.CATEGORY_OPENABLE)
		}
		return ResultFragment.await(contract, mimeTypes.ifEmpty { listOf("*/*") }.toTypedArray()).map(Uri::toString)
	}

	private suspend fun share(arguments: JSONObject) = GpuiHost.withActivity { activity ->
		val share = ShareCompat.IntentBuilder(activity)
		val files = arguments.optJSONObject("files")
		if (files == null) {
			share.setType("text/plain").setText(arguments.getString("text"))
		} else {
			share.setType(files.getString("mime_type"))
			files.strings("uris").forEach { share.addStream(Uri.parse(it)) }
		}
		share.startChooser()
	}

	private fun JSONObject.strings(name: String): List<String> = getJSONArray(name).let { array -> List(array.length(), array::getString) }
}
