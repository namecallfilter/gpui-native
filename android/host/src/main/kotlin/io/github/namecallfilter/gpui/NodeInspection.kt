package io.github.namecallfilter.gpui

import android.view.View
import android.view.inspector.InspectionCompanion
import android.view.inspector.PropertyMapper
import android.view.inspector.PropertyReader

/**
 * What Android Studio's Layout Inspector shows of the node of a view: `gpuiNode`, the node's id, and `gpuiName`, the type
 * of the app's view that rendered the node and its element's id, while the app names its nodes. Layout Inspector finds a
 * view class's companion as the class nested in it named `InspectionCompanion`, and reads those of the classes it
 * extends too.
 */
internal abstract class NodeInspection<V> : InspectionCompanion<V> where V : View, V : NodeView {
	private var mapped = false
	private var nodeProperty = 0
	private var nameProperty = 0

	override fun mapProperties(mapper: PropertyMapper) {
		nodeProperty = mapper.mapInt("gpuiNode", 0)
		nameProperty = mapper.mapObject("gpuiName", 0)
		mapped = true
	}

	override fun readProperties(view: V, reader: PropertyReader) {
		if (!mapped) throw InspectionCompanion.UninitializedPropertyMapException()
		reader.readInt(nodeProperty, view.node)
		reader.readObject(nameProperty, hostOf(view)?.debugName(view.node))
	}

	/** The host whose node [view] shows, if the view is in one. */
	private fun hostOf(view: View): GpuiView? {
		var parent = view.parent
		while (parent != null && parent !is GpuiView) parent = parent.parent
		return parent as GpuiView?
	}
}
