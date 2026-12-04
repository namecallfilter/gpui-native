package io.github.namecallfilter.gpui.examples

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import io.github.namecallfilter.gpui.GpuiView

/** Shows the app in a view that fills the window, under the system bars and the keyboard. */
class EdgeToEdgeActivity : Activity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		GpuiView.load("environment")
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			window.setDecorFitsSystemWindows(false)
		} else {
			@Suppress("DEPRECATION")
			window.decorView.systemUiVisibility =
				View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
		}
		setContentView(GpuiView(this))
	}
}
