package io.github.namecallfilter.gpui.video

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import io.github.namecallfilter.gpui.GpuiHost
import io.github.namecallfilter.gpui.GpuiPlugin
import io.github.namecallfilter.gpui.GpuiView
import io.github.namecallfilter.gpui.NativeViewFactory
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import org.json.JSONObject

/** Registers the stream that opens each player of the `gpui_native_video` crate, its methods, and the factory of its views. */
class VideoPlugin : GpuiPlugin {
	override fun register(context: Context) {
		GpuiHost.registerStream("$PREFIX.playback") { playback(context, it) }
		GpuiHost.registerMethod("$PREFIX.set_playing") { Players.open(it).playWhenReady = it.getBoolean("playing") }
		GpuiHost.registerMethod("$PREFIX.seek_to") { Players.open(it).seekTo(it.getLong("millis")) }
		GpuiHost.registerMethod("$PREFIX.set_speed") { Players.open(it).setPlaybackSpeed(it.getDouble("speed").toFloat()) }
		GpuiView.registerNativeView("$PREFIX.player", Views)
	}

	/** Opens the player that [arguments] say, and tells what it does, now and at each change, until the app closes it. */
	private fun playback(context: Context, arguments: JSONObject): Flow<JSONObject> {
		val id = arguments.getLong("player")
		// The flow's block runs in a later message than this, after a method that the app called in the turn it opened
		// the player, so the player is open from here.
		val player = playerBuilder(context).build().apply {
			setMediaItem(MediaItem.fromUri(arguments.getString("uri")))
			repeatMode = if (arguments.getBoolean("looping")) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
			playWhenReady = arguments.getBoolean("playing")
			prepare()
		}
		Players.opened(id, player)
		return callbackFlow {
			val tell = {
				val playback = JSONObject()
					.put("playing", player.playWhenReady)
					.put("ended", player.playbackState == Player.STATE_ENDED)
					.put("position_millis", player.currentPosition)
				if (player.duration != C.TIME_UNSET) playback.put("duration_millis", player.duration)
				trySend(playback)
			}
			val listener = object : Player.Listener {
				override fun onEvents(player: Player, events: Player.Events) {
					tell()
				}
			}
			player.addListener(listener)
			tell()
			awaitClose {
				player.removeListener(listener)
				Players.closed(id)
				player.release()
			}
		}.conflate()
	}

	/** Makes the views of the players, which show the player that their arguments name while they are in a window. */
	private object Views : NativeViewFactory<VideoView> {
		override fun create(context: Context) = VideoView(context)

		override fun update(view: VideoView, arguments: JSONObject) {
			view.shows = arguments.getLong("player")
			Players.connect(view)
		}
	}

	private class VideoView(context: Context) : PlayerView(context) {
		/** The id of the player that it shows. */
		var shows = 0L

		init {
			useController = false
		}

		override fun onAttachedToWindow() {
			super.onAttachedToWindow()
			Players.attached(this)
		}

		override fun onDetachedFromWindow() {
			Players.detached(this)
			super.onDetachedFromWindow()
		}
	}

	/** The players that are open, by id, and the views in windows that show them. They belong to the main thread. */
	private object Players {
		private val open = HashMap<Long, ExoPlayer>()
		private val inWindows = ArrayList<VideoView>()

		fun open(arguments: JSONObject): ExoPlayer {
			val id = arguments.getLong("player")
			return checkNotNull(open[id]) { "video player $id is not open" }
		}

		fun opened(id: Long, player: ExoPlayer) {
			open[id] = player
			inWindows.forEach(::connect)
		}

		fun closed(id: Long) {
			open.remove(id)
			inWindows.forEach(::connect)
		}

		fun attached(view: VideoView) {
			inWindows += view
			connect(view)
		}

		fun detached(view: VideoView) {
			inWindows -= view
			view.player = null
		}

		/** Has [view] show its player, if it is in a window and the player is open. */
		fun connect(view: VideoView) {
			view.player = if (view in inWindows) open[view.shows] else null
		}
	}

	companion object {
		private const val PREFIX = "io.github.namecallfilter.gpui.video"

		/**
		 * Makes the builder of each player that the app opens. An app sets it before it opens a player, such as in
		 * `Application.onCreate`, to give its players other renderers or a cache.
		 */
		@JvmStatic
		var playerBuilder: (Context) -> ExoPlayer.Builder = { ExoPlayer.Builder(it) }
	}
}
