package io.github.namecallfilter.gpui

import android.content.Context
import android.os.Bundle

/**
 * Entry point for an Android plugin library to register native views ([GpuiView.registerNativeView]),
 * host methods ([GpuiHost.registerMethod]), and host streams ([GpuiHost.registerStream]).
 *
 * Declare the implementation class in the library manifest's `<application>` block:
 *
 * ```xml
 * <meta-data android:name="com.example.maps.MapsPlugin" android:value="io.github.namecallfilter.gpui.GpuiPlugin" />
 * ```
 *
 * [GpuiView.load] instantiates each declared plugin via its no-arg constructor and calls [register]
 * once per process on the main thread.
 */
interface GpuiPlugin {
	/** Registers the plugin's native views, methods, and streams using the application [context]. */
	fun register(context: Context)
}

internal object Plugins {
	private var registered = false

	fun register(context: Context, metaData: Bundle) {
		if (registered) return
		registered = true
		for (key in metaData.keySet()) {
			// Meta-data values may be numbers or booleans, for which getString logs a warning.
			@Suppress("DEPRECATION")
			if (metaData.get(key) != GpuiPlugin::class.java.name) continue
			(Class.forName(key).getDeclaredConstructor().newInstance() as GpuiPlugin).register(context.applicationContext)
		}
	}
}
