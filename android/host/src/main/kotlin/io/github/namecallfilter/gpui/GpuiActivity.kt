package io.github.namecallfilter.gpui

import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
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
 *
 * In an app that is debuggable or profileable from the shell, the boolean extra [PERFORMANCE_OVERLAY] of the intent
 * that starts it, or of a new intent to it, shows or hides [GpuiView.performanceOverlay]:
 *
 * ```sh
 * adb shell am start --activity-single-top -n <package>/io.github.namecallfilter.gpui.GpuiActivity \
 *     --ez io.github.namecallfilter.gpui.PERFORMANCE_OVERLAY true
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
		view.performanceOverlay = performanceOverlay(intent)
		setContentView(view)
		if (savedInstanceState == null) GpuiHost.deliverIntent(intent)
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
			window.attributes = window.attributes.apply {
				layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
			}
		}
	}

	override fun onNewIntent(intent: Intent) {
		super.onNewIntent(intent)
		GpuiHost.deliverIntent(intent)
		if (!intent.hasExtra(PERFORMANCE_OVERLAY)) return
		// The activity is made again from its last intent.
		setIntent(intent)
		view.performanceOverlay = performanceOverlay(intent)
	}

	// Any app can start the activity, so only an app built to be inspected lets the extra show the overlay.
	private fun performanceOverlay(intent: Intent): Boolean {
		val inspectable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 || applicationInfo.isProfileableByShell
		return inspectable && intent.getBooleanExtra(PERFORMANCE_OVERLAY, false)
	}

	@Deprecated("Android 13 and later tell callbacks of back, which GpuiView registers itself.")
	override fun onBackPressed() {
		if (!view.onBackPressed()) super.onBackPressed()
	}

	override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
		super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
		view.onPictureInPictureModeChanged(isInPictureInPictureMode)
	}

	override fun onUserLeaveHint() {
		super.onUserLeaveHint()
		view.onUserLeaveHint()
	}

	companion object {
		/** The boolean extra of an intent to the activity that shows or hides [GpuiView.performanceOverlay]. */
		const val PERFORMANCE_OVERLAY = "io.github.namecallfilter.gpui.PERFORMANCE_OVERLAY"

		private const val LIBRARY = "io.github.namecallfilter.gpui.library"
	}
}
