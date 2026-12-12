package io.github.namecallfilter.gpui.bench.compose

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

/**
 * Shows the screen that the intent's link names, as `benchmarks/gpui` does: `bench://news` the feed, `bench://chat` the
 * chat, and any other link, or none, the greeting.
 */
class MainActivity : ComponentActivity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		// Drawn under the system bars, as GpuiActivity draws the window.
		enableEdgeToEdge()
		val link = intent.dataString
		setContent {
			BenchTheme {
				when (link) {
					"bench://news" -> News(Tagged)
					"bench://chat" -> Chat(Tagged)
					else -> Hello(Tagged)
				}
			}
		}
	}
}
