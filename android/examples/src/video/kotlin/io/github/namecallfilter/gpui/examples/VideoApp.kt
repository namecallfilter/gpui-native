package io.github.namecallfilter.gpui.examples

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.ui.PlayerView
import io.github.namecallfilter.gpui.GpuiView

/**
 * Plays the example's video for as long as the app runs, and registers the factories of the views
 * that the app's `native_view` elements show: a "player" that shows the video while it is in a
 * window, a "poster" of the video, and a "caption".
 */
class VideoApp : Application() {
	private lateinit var player: ExoPlayer

	override fun onCreate() {
		super.onCreate()
		// The hardware decoders of the Android 17 emulator fail on their first input: the emulator's
		// policy denies their process the app's queue to them.
		val renderers = DefaultRenderersFactory(this).setMediaCodecSelector { mimeType, secure, tunneling ->
			MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling).sortedBy { it.hardwareAccelerated }
		}
		player = ExoPlayer.Builder(this, renderers).build().apply {
			setMediaItem(MediaItem.fromUri("asset:///quadrants.mp4"))
			repeatMode = Player.REPEAT_MODE_ONE
			playWhenReady = true
			prepare()
		}
		GpuiView.registerNativeView("player", ::playerView)
		GpuiView.registerNativeView("poster", ::poster)
		GpuiView.registerNativeView("caption", ::caption)
	}

	private fun playerView(context: Context): PlayerView {
		val view = PlayerView(context)
		view.useController = false
		view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
			override fun onViewAttachedToWindow(attached: View) {
				view.player = player
			}

			override fun onViewDetachedFromWindow(detached: View) {
				view.player = null
			}
		})
		return view
	}

	/** Makes the view of a `native_view("poster")` element, which shows the video's quadrants at the video's ratio. */
	private fun poster(context: Context): ImageView {
		val view = ImageView(context)
		view.contentDescription = POSTER
		// Given its width exactly, it is as high as the image is at that width.
		view.adjustViewBounds = true
		val quadrants = IntArray(32 * 18) { pixel ->
			val right = pixel % 32 >= 16
			val bottom = pixel / 32 >= 9
			when {
				bottom && right -> Color.YELLOW
				bottom -> Color.BLUE
				right -> Color.GREEN
				else -> Color.RED
			}
		}
		view.setImageBitmap(Bitmap.createBitmap(quadrants, 32, 18, Bitmap.Config.ARGB_8888))
		return view
	}

	companion object {
		/** What the caption says. */
		const val CAPTION = "Made by the app's Android code"

		/** What the poster says to accessibility services. */
		const val POSTER = "The video's poster"

		/** Makes the view of a `native_view("caption")` element, which a keyboard can focus. */
		fun caption(context: Context): TextView {
			val view = TextView(context)
			view.isFocusable = true
			view.text = CAPTION
			view.setTextColor(Color.WHITE)
			return view
		}
	}
}
