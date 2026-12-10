package io.github.namecallfilter.gpui

import android.graphics.Bitmap
import android.graphics.drawable.AnimationDrawable
import android.graphics.drawable.BitmapDrawable
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import java.io.IOException
import okio.Buffer

/** Has Coil read the images that the app has in memory at the URIs that the app gives them. */
internal object InMemoryImages : Fetcher.Factory<Uri> {
	override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
		if (data.scheme != "gpui-image") return null
		val uri = data.toString()
		return Fetcher { encoded(uri, options) ?: decoded(uri, options) }
	}

	private fun encoded(uri: String, options: Options): FetchResult? {
		val bytes = Bridge.nativeImageBytes(uri) ?: return null
		return SourceFetchResult(ImageSource(Buffer().write(bytes), options.fileSystem), null, DataSource.MEMORY)
	}

	private fun decoded(uri: String, options: Options): FetchResult {
		val frames = AnimationDrawable()
		while (true) {
			val frame = Bridge.nativeImageFrame(uri, frames.numberOfFrames) ?: break
			val (width, height, duration) = frame
			val bitmap = Bitmap.createBitmap(frame, 3, width, width, height, Bitmap.Config.ARGB_8888)
			frames.addFrame(BitmapDrawable(options.context.resources, bitmap), duration)
		}
		val image = when (frames.numberOfFrames) {
			0 -> throw IOException("the app shows no image at $uri")
			1 -> frames.getFrame(0)
			else -> frames
		}
		return ImageFetchResult(image.asImage(), false, DataSource.MEMORY)
	}
}
