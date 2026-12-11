package io.github.namecallfilter.gpui.webview

import android.content.Context
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.namecallfilter.gpui.GpuiPlugin
import io.github.namecallfilter.gpui.GpuiView
import io.github.namecallfilter.gpui.NativeViewFactory
import org.json.JSONObject

/** Registers the factory of the views of the `gpui_native_webview::web_view` elements. */
class WebViewPlugin : GpuiPlugin {
	override fun register(context: Context) = GpuiView.registerNativeView(NATIVE_VIEW, Pages)

	private object Pages : NativeViewFactory<WebView> {
		override fun create(context: Context) = WebView(context).apply {
			// Without a client of its own, a WebView opens the page's links in the browser.
			webViewClient = WebViewClient()
			settings.javaScriptEnabled = true
		}

		// The host gives the view its arguments only when they change, which they do only with the URL.
		override fun update(view: WebView, arguments: JSONObject) = view.loadUrl(arguments.getString("url"))
	}

	private companion object {
		/** The Rust crate's `NATIVE_VIEW`. */
		const val NATIVE_VIEW = "io.github.namecallfilter.gpui.webview"
	}
}
