package io.github.namecallfilter.gpui

import android.view.View
import android.view.inspector.InspectionCompanion
import android.view.inspector.PropertyMapper
import android.view.inspector.PropertyReader

// Discovered reflectively by Android Studio Layout Inspector via nested `InspectionCompanion` classes on node views.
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

	private fun hostOf(view: View): GpuiView? {
		var parent = view.parent
		while (parent != null && parent !is GpuiView) parent = parent.parent
		return parent as GpuiView?
	}
}
