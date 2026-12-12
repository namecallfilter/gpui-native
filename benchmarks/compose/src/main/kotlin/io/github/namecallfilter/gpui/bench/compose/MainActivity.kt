package io.github.namecallfilter.gpui.bench.compose

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
	override fun onCreate(savedInstanceState: Bundle?) {
		super.onCreate(savedInstanceState)
		// Match GpuiActivity's edge-to-edge layout.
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
