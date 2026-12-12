package io.github.namecallfilter.gpui

import android.content.Context
import android.view.View
import org.json.JSONObject

/**
 * Creates and updates Android views for Rust `native_view` elements registered via
 * [GpuiView.registerNativeView].
 */
interface NativeViewFactory<V : View> {
	/** Creates a new view using the host Activity's [context]. */
	fun create(context: Context): V

	/**
	 * Applies [arguments] from Rust `NativeView::arguments` to [view]. Called once right after
	 * [create] (with an empty object if none were supplied) and again whenever the arguments change.
	 */
	fun update(view: V, arguments: JSONObject)
}
