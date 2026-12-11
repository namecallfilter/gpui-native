package io.github.namecallfilter.gpui

import android.content.Context
import android.view.View
import org.json.JSONObject

/**
 * Makes the views of the app's `native_view` elements of the name that it is registered as with
 * [GpuiView.registerNativeView], and gives each view the arguments of its element.
 */
interface NativeViewFactory<V : View> {
	/** A new view for [context], the Activity's. */
	fun create(context: Context): V

	/**
	 * Shows what [arguments], which the element gave with `NativeView::arguments`, ask of [view]: once after [create]
	 * makes it, with an object with no members if the element gave none, and again each time they change.
	 */
	fun update(view: V, arguments: JSONObject)
}
