package io.github.namecallfilter.gpui

import android.content.Context
import android.os.Bundle

/**
 * The part of a plugin's Android library that registers what it brings the app: its native views with
 * [GpuiView.registerNativeView], and its methods and streams with [GpuiHost.registerMethod] and
 * [GpuiHost.registerStream].
 *
 * The library names its class in a meta-data entry of its manifest's `application`, whose value is this interface's
 * name:
 *
 * ```xml
 * <meta-data android:name="com.example.maps.MapsPlugin" android:value="io.github.namecallfilter.gpui.GpuiPlugin" />
 * ```
 *
 * [GpuiView.load] makes each class that the app's manifest names so with its constructor that takes no arguments, and
 * calls [register] once a process, on the main thread.
 */
interface GpuiPlugin {
	/** Registers what the plugin brings the app, given the application's [context]. */
	fun register(context: Context)
}

/** The plugins that the app's manifest names. */
internal object Plugins {
	private var registered = false

	/** Registers the plugins that [metaData], the application's, names, if it has not yet in this process. */
	fun register(context: Context, metaData: Bundle) {
		if (registered) return
		registered = true
		for (key in metaData.keySet()) {
			// A meta-data entry can be a number or a boolean, which getString logs a warning for.
			@Suppress("DEPRECATION")
			if (metaData.get(key) != GpuiPlugin::class.java.name) continue
			(Class.forName(key).getDeclaredConstructor().newInstance() as GpuiPlugin).register(context.applicationContext)
		}
	}
}
