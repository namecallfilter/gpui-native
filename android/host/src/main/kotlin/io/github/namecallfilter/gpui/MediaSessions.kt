package io.github.namecallfilter.gpui

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableSharedFlow
import org.json.JSONObject

/**
 * The media session that tells Android what the app plays, as the Rust `AppExt` says, and tells the app what the user
 * asks of it. It belongs to the main thread.
 */
internal object MediaSessions {
	/** The session, while the app plays something. */
	var session: MediaSession? = null
		private set

	/** The JSON of each Rust `MediaAction` that the user asks for. */
	private val actions = MutableSharedFlow<Any>(extraBufferCapacity = 64)

	fun registerMethods(context: Context) {
		GpuiHost.registerMethod("gpui.set_media_session") { arguments ->
			val played = arguments.optJSONObject("session")
			if (played == null) {
				session?.release()
				session = null
			} else {
				val session = session ?: start(context).also { session = it }
				session.setMetadata(metadata(played))
				session.setPlaybackState(playbackState(played))
			}
		}
		GpuiHost.registerStream("gpui.media_actions") { actions }
	}

	private fun start(context: Context) = MediaSession(context, "gpui").apply {
		setCallback(object : MediaSession.Callback() {
			override fun onPlay() = ask("play")

			override fun onPause() = ask("pause")

			override fun onStop() = ask("stop")

			override fun onSkipToNext() = ask("skip_to_next")

			override fun onSkipToPrevious() = ask("skip_to_previous")

			override fun onSeekTo(pos: Long) = ask(JSONObject().put("seek_to", duration(pos)))
		})
		isActive = true
	}

	private fun ask(action: Any) {
		actions.tryEmit(action)
	}

	private fun metadata(played: JSONObject): MediaMetadata = MediaMetadata.Builder()
		.putString(MediaMetadata.METADATA_KEY_TITLE, played.getString("title"))
		.putString(MediaMetadata.METADATA_KEY_ARTIST, played.getString("artist"))
		.apply { played.optJSONObject("duration")?.let { putLong(MediaMetadata.METADATA_KEY_DURATION, millis(it)) } }
		.build()

	private fun playbackState(played: JSONObject): PlaybackState {
		val state = when (val state = played.getString("state")) {
			"playing" -> PlaybackState.STATE_PLAYING
			"paused" -> PlaybackState.STATE_PAUSED
			"buffering" -> PlaybackState.STATE_BUFFERING
			else -> error("the app's playback state is $state")
		}
		var actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP
		if (!played.isNull("duration")) actions = actions or PlaybackState.ACTION_SEEK_TO
		if (played.getBoolean("has_next")) actions = actions or PlaybackState.ACTION_SKIP_TO_NEXT
		if (played.getBoolean("has_previous")) actions = actions or PlaybackState.ACTION_SKIP_TO_PREVIOUS
		return PlaybackState.Builder()
			.setState(state, millis(played.getJSONObject("position")), played.getDouble("speed").toFloat())
			.setActions(actions)
			.build()
	}

	/** The milliseconds of [duration], the JSON of a Rust `Duration`. */
	private fun millis(duration: JSONObject): Long =
		TimeUnit.SECONDS.toMillis(duration.getLong("secs")) + TimeUnit.NANOSECONDS.toMillis(duration.getLong("nanos"))

	/** The JSON of a Rust `Duration` of [millis] milliseconds. */
	private fun duration(millis: Long): JSONObject =
		JSONObject().put("secs", millis / 1_000).put("nanos", TimeUnit.MILLISECONDS.toNanos(millis % 1_000))
}
