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
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		val metaData = packageManager.getActivityInfo(componentName, PackageManager.GET_META_DATA).metaData
		val library = checkNotNull(metaData?.getString(LIBRARY)) {
			"the manifest gives ${componentName.className} no `$LIBRARY` meta-data naming the app's library"
		}
		GpuiView.load(library)

		// From Android 15 an activity is drawn behind the system bars, and the app is not told
		// where they are.
		val content = FrameLayout(this)
		content.fitsSystemWindows = true
		content.addView(GpuiView(this))
		setContentView(content)
	}

	private companion object {
		const val LIBRARY = "io.github.namecallfilter.gpui.library"
	}
}
