package io.github.namecallfilter.gpui

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity

/**
 * Hosts the Rust application library declared in the manifest (see [GpuiView.load]).
 *
 * Extends [ComponentActivity] so native views embedded via `native_view` (such as a Jetpack Compose
 * `ComposeView`) can resolve the activity's lifecycle, saved state, and view models through the window.
 *
 * In debuggable or shell-profileable builds, pass the [PERFORMANCE_OVERLAY] boolean extra to toggle
 * [GpuiView.performanceOverlay] at launch or via a new intent:
 *
 * ```sh
 * adb shell am start --activity-single-top -n <package>/io.github.namecallfilter.gpui.GpuiActivity \
 *     --ez io.github.namecallfilter.gpui.PERFORMANCE_OVERLAY true
 * ```
 */
open class GpuiActivity : ComponentActivity() {
	private lateinit var view: GpuiView

	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		GpuiView.load(this)

		drawEdgeToEdge()
		view = GpuiView(this)
		view.performanceOverlay = performanceOverlay(intent)
		setContentView(view)
		if (savedInstanceState == null) GpuiHost.deliverIntent(intent)
	}

	// Extend under system bars and display cutouts (matching Android 15 edge-to-edge) so GpuiView
	// reports bar and cutout insets; combined with the manifest's adjustResize, IME insets are
	// reported rather than resizing the window.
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
		// Persist the extra across activity recreation.
		setIntent(intent)
		view.performanceOverlay = performanceOverlay(intent)
	}

	// Gate on debuggable/profileable so external apps cannot force the overlay on in release builds.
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
		/** Boolean intent extra that shows or hides [GpuiView.performanceOverlay] in debuggable or profileable builds. */
		const val PERFORMANCE_OVERLAY = "io.github.namecallfilter.gpui.PERFORMANCE_OVERLAY"
	}
}
