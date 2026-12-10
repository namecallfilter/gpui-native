package io.github.namecallfilter.gpui

import android.graphics.drawable.Drawable
import android.view.View
import coil3.Image
import coil3.SingletonImageLoader
import coil3.asDrawable
import coil3.request.CachePolicy
import coil3.request.Disposable
import coil3.request.ImageRequest
import coil3.size.Size

/**
 * The image at [uri], which [view] shows. Coil loads it at [size] while the view is in a window, and gives it to
 * [loaded], or calls [failed]. An image that is loaded is kept, and [animatedImages] plays it while the view is in a
 * window. One that cannot be is loaded again when the view comes back to a window.
 */
internal class LoadedImage(
	private val view: View,
	private val animatedImages: AnimatedImages,
	private val uri: String,
	private val size: Size,
	private val failed: () -> Unit = {},
	private val loaded: (Image, Drawable) -> Unit,
) {
	var drawable: Drawable? = null
		private set

	private var loading: Disposable? = null

	/**
	 * Called as [view] joins a window, or is given the image in one. An image that is loaded for it is kept where
	 * [cachePolicy] says, a [Wire.ImageCachePolicy], unless the app's image loader does not keep images there.
	 */
	fun attach(cachePolicy: Int = Wire.ImageCachePolicy.MEMORY_AND_DISK) {
		drawable?.let { return animatedImages.add(it, view) }
		val request = ImageRequest.Builder(view.context)
			.data(uri)
			.fetcherFactory(InMemoryImages)
			.size(size)
			.target(onError = { failed() }, onSuccess = { image ->
				val drawable = image.asDrawable(view.resources)
				this.drawable = drawable
				animatedImages.add(drawable, view)
				loaded(image, drawable)
			})
		if (cachePolicy == Wire.ImageCachePolicy.DISK || cachePolicy == Wire.ImageCachePolicy.NONE) {
			request.memoryCachePolicy(CachePolicy.DISABLED)
		}
		if (cachePolicy == Wire.ImageCachePolicy.MEMORY || cachePolicy == Wire.ImageCachePolicy.NONE) {
			request.diskCachePolicy(CachePolicy.DISABLED)
		}
		loading = SingletonImageLoader.get(view.context).enqueue(request.build())
	}

	/** Called as [view] leaves its window, or no longer shows the image. */
	fun detach() {
		stopLoading()
		drawable?.let(animatedImages::remove)
	}

	fun stopLoading() {
		loading?.dispose()
		loading = null
	}
}
