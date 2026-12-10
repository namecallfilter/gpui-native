package io.github.namecallfilter.gpui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.view.ViewCompat
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.size.Size

/**
 * What the app asks of Android itself: the clipboard, and the methods of [GpuiHost] whose names start with `gpui.`, which
 * are the host's own.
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
		WindowControls.registerMethods()
		PictureInPicture.registerMethods()
		MediaSessions.registerMethods(app)
		SystemIntents.register()
		Notifications(app).registerMethods()
		Storage(app).registerMethods()
	}

	// Android matches schemes by case, and a URL can have its scheme in any.
	private fun view(url: String) = Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme())

	private suspend fun open(intent: Intent) = GpuiHost.withActivity { it.startActivity(intent) }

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
