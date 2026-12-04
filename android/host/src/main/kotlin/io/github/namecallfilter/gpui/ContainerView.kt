package io.github.namecallfilter.gpui

import android.content.Context
import android.view.ViewGroup

/** The view of a node that can have children. */
internal interface ParentView {
	val node: Int

	/** The [Wire.PointerEvents] of the pointer over this view that the app is told of as on [node]. */
	var pointerEvents: Int

	/** The view that holds the views of the node's children. */
	val content: ViewGroup
}

internal class ContainerView(context: Context, override val node: Int) : ViewGroup(context), ParentView {
	override var pointerEvents = Wire.PointerEvents.NONE
	override val content: ViewGroup get() = this

	// `GpuiView` places every node's view, at any depth.
	override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) = Unit

	// A container does not scroll, so a view in it is pressed as soon as a finger is on it.
	override fun shouldDelayChildPressedState(): Boolean = false
}
