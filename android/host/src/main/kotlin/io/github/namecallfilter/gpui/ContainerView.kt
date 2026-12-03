package io.github.namecallfilter.gpui

import android.content.Context
import android.view.ViewGroup

internal class ContainerView(context: Context) : ViewGroup(context) {
	// `GpuiView` places every node's view, at any depth.
	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit
}
