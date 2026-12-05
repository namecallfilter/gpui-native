package io.github.namecallfilter.gpui

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager

/**
 * Shows the app of a Rust library. The manifest names the library on the activity:
 *
 * ```xml
 * <meta-data android:name="io.github.namecallfilter.gpui.library" android:value="hello" />
 * ```
 */
open class GpuiActivity : Activity() {
	private lateinit var view: GpuiView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val metaData = packageManager.getActivityInfo(componentName, PackageManager.GET_META_DATA).metaData
		val library = checkNotNull(metaData?.getString(LIBRARY)) {
			"the manifest gives ${componentName.className} no `$LIBRARY` meta-data naming the app's library"
		}
		GpuiView.load(library)

		drawEdgeToEdge()
		view = GpuiView(this)
		setContentView(view)
	}

	/**
	 * Draws the window under the system bars and the display cutout, as Android does from Android 15 on for an app
	 * that targets it, so that the view tells the app how far they cover it. With the manifest's `adjustResize`, the
	 * keyboard covers the window too, and the view is told how far rather than made shorter.
	 */
	@Suppress("DEPRECATION")
	private fun drawEdgeToEdge() {
		window.statusBarColor = Color.TRANSPARENT
		window.navigationBarColor = Color.TRANSPARENT
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			window.setDecorFitsSystemWindows(false)
			window.attributes = window.attributes.apply {
				layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
			}
		} else {
			window.decorView.systemUiVisibility = window.decorView.systemUiVisibility or
				View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
				View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
				View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
				window.attributes = window.attributes.apply {
					layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
				}
			}
		}
	}

	@Deprecated("Android 13 and later tell callbacks of back, which GpuiView registers itself.")
	override fun onBackPressed() {
		if (!view.onBackPressed()) super.onBackPressed()
	}

	private companion object {
		const val LIBRARY = "io.github.namecallfilter.gpui.library"
	}
}
