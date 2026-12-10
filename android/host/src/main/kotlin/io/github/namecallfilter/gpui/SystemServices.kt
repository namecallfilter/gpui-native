package io.github.namecallfilter.gpui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.core.view.ViewCompat
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.size.Size
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

/**
 * What the app asks of Android itself: the clipboard, the files behind content URIs, and the methods of [GpuiHost] whose
 * names start with `gpui.`, which are the host's own. The app's library has the arguments and the values of the content
 * methods in `content.rs`.
 */
internal object SystemServices {
	/** The clip's extra that holds the metadata of the app's text. */
	private const val METADATA = "io.github.namecallfilter.gpui.METADATA"

	/**
	 * The extra that asks a browser for a Custom Tab, which is `CustomTabsIntent.EXTRA_SESSION` of `androidx.browser`. Its
	 * value is null for a tab that belongs to no session.
	 */
	private const val CUSTOM_TAB_SESSION = "android.support.customtabs.extra.SESSION"

	private lateinit var context: Context

	/** Called by [GpuiHost.start]. */
	fun start(context: Context) {
		if (::context.isInitialized) return
		val app = context.applicationContext
		this.context = app
		GpuiHost.registerMethod("gpui.open_url") { open(view(it.getString("url"))) }
		GpuiHost.registerMethod("gpui.open_custom_tab") {
			open(view(it.getString("url")).putExtras(Bundle().apply { putBinder(CUSTOM_TAB_SESSION, null) }))
		}
		GpuiHost.registerMethod("gpui.perform_haptic_feedback") { arguments ->
			GpuiHost.withActivity { ViewCompat.performHapticFeedback(it.window.decorView, arguments.getInt("feedback")) }
			Unit
		}
		GpuiHost.registerMethod("gpui.show_toast") {
			Toast.makeText(app, it.getString("text"), it.getInt("duration")).show()
		}
		GpuiHost.registerMethod("gpui.prefetch_image") {
			val request = ImageRequest.Builder(app).data(it.getString("uri")).size(Size.ORIGINAL).build()
			(SingletonImageLoader.get(app).execute(request) as? ErrorResult)?.let { error -> throw error.throwable }
		}
		GpuiHost.registerMethod("gpui.query_content") { queryContent(Uri.parse(it.getString("uri"))) }
		GpuiHost.registerMethod("gpui.keep_content_access") {
			app.contentResolver.takePersistableUriPermission(Uri.parse(it.getString("uri")), Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}
		GpuiHost.registerMethod("gpui.release_content_access") {
			app.contentResolver.releasePersistableUriPermission(Uri.parse(it.getString("uri")), Intent.FLAG_GRANT_READ_URI_PERMISSION)
		}
		GpuiHost.registerMethod("gpui.kept_content") {
			app.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }
		}
		GpuiHost.registerStream("gpui.memory_trims") { memoryTrims() }
		WindowControls.registerMethods()
		PictureInPicture.registerMethods()
		MediaSessions.registerMethods(app)
		SystemIntents.register()
		Notifications(app).registerMethods()
		Passkeys.registerMethods()
		SavedState.registerMethods()
		Storage(app).registerMethods()
	}

	// Android matches schemes by case, and a URL can have its scheme in any.
	private fun view(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme())

	private suspend fun open(intent: Intent) = GpuiHost.withActivity { it.startActivity(intent) }

	/** What the provider of [uri] says of its file, as the app's `ContentInfo` has it. Providers can be slow to answer. */
	private suspend fun queryContent(uri: Uri): Map<String, Any?> = withContext(Dispatchers.IO) {
		val resolver = context.contentResolver
		val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
		val row = resolver.query(uri, columns, null, null, null)?.use { row ->
			if (!row.moveToFirst()) return@use emptyMap()
			mapOf(
				"name" to row.getString(0),
				"size" to if (row.isNull(1)) null else row.getLong(1),
			)
		}
		(row ?: emptyMap()) + ("mime_type" to resolver.getType(uri))
	}

	/** Android's asks that the app free memory, by the names of the app's `MemoryTrim`. */
	private fun memoryTrims() = callbackFlow {
		val callbacks = object : ComponentCallbacks2 {
			override fun onTrimMemory(level: Int) {
				trySend(memoryTrim(level))
			}

			override fun onConfigurationChanged(newConfig: Configuration) = Unit

			@Deprecated("onTrimMemory has taken its place since Android 4.")
			override fun onLowMemory() = Unit
		}
		context.registerComponentCallbacks(callbacks)
		awaitClose { context.unregisterComponentCallbacks(callbacks) }
	}

	// Android may add levels between these, which an app is to take as the next one below.
	@Suppress("DEPRECATION")
	private fun memoryTrim(level: Int) = when {
		level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE -> "complete"
		level >= ComponentCallbacks2.TRIM_MEMORY_MODERATE -> "moderate"
		level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> "background"
		level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> "ui_hidden"
		level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> "running_critical"
		level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> "running_low"
		else -> "running_moderate"
	}

	/**
	 * Opens the file at the content URI [uri] for reading, and returns its file descriptor, which the caller then owns. It
	 * can be called from any thread, and blocks until the file's provider gives the file.
	 *
	 * @throws java.io.FileNotFoundException if there is no such file.
	 * @throws SecurityException if the app may not read it.
	 */
	fun openContent(uri: String): Int =
		context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.detachFd() ?: throw FileNotFoundException("$uri has no provider")

	/**
	 * Returns the text on the clipboard, each of its items on a line of its own as Android's text fields paste them, and
	 * the metadata that a gpui-native app wrote with it, if any. Returns null if there is no text, or Android does not let
	 * the app read it. It can be called from any thread, and waits for none of the app's.
	 */
	fun readClipboard(): Array<String?>? {
		val clip = clipboard().primaryClip ?: return null
		val texts = (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).text }
		if (texts.isEmpty()) return null
		return arrayOf(texts.joinToString("\n"), clip.description.extras?.getString(METADATA))
	}

	/** Puts [text] and [metadata] on the clipboard. It can be called from any thread, as [readClipboard] can. */
	fun writeClipboard(text: String, metadata: String?) {
		val clip = ClipData.newPlainText(null, text)
		if (metadata != null) clip.description.extras = PersistableBundle().apply { putString(METADATA, metadata) }
		clipboard().setPrimaryClip(clip)
	}

	private fun clipboard() = context.getSystemService(ClipboardManager::class.java)
}
