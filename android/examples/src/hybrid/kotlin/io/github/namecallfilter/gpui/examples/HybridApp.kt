package io.github.namecallfilter.gpui.examples

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import io.github.namecallfilter.gpui.GpuiView

/**
 * Registers the factory of the view that the example's `native_view("compose")` element shows: a Jetpack Compose count of
 * taps, with a line for each, and a button that adds one. [io.github.namecallfilter.gpui.GpuiActivity] gives the view the
 * lifecycle that Compose needs.
 */
class HybridApp : Application() {
	override fun onCreate() {
		super.onCreate()
		GpuiView.registerNativeView("compose") { context -> ComposeView(context).apply { setContent { Taps() } } }
	}

	companion object {
		/** What the button says. */
		const val TAP = "Tap in Compose"

		/** What the count says after [taps] taps. */
		fun tapped(taps: Int) = "Compose: tapped $taps times"
	}
}

@Composable
private fun Taps() {
	var taps by remember { mutableIntStateOf(0) }
	Column(Modifier.background(Color(0xFFE8DEF8)).padding(16.dp)) {
		BasicText(HybridApp.tapped(taps))
		for (line in 1..taps) BasicText("Line $line")
		BasicText(HybridApp.TAP, Modifier.clickable { taps++ }.padding(vertical = 12.dp))
	}
}
