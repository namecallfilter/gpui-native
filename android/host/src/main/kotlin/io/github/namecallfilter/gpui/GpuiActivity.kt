package io.github.namecallfilter.gpui

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.FrameLayout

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

		// From Android 15 an activity is drawn behind the system bars. The view is kept clear of
		// them here, and of the keyboard by the manifest's `adjustResize`.
		val content = FrameLayout(this)
		content.fitsSystemWindows = true
		view = GpuiView(this)
		content.addView(view)
		setContentView(content)
	}

	@Deprecated("Android 13 and later tell callbacks of back, which GpuiView registers itself.")
	override fun onBackPressed() {
		if (!view.onBackPressed()) super.onBackPressed()
	}

	private companion object {
		const val LIBRARY = "io.github.namecallfilter.gpui.library"
	}
}
