package io.github.namecallfilter.gpui

import android.util.SparseArray
import android.view.View
import android.view.ViewGroup

/** The order that a keyboard moves focus in: the places in it that the app gave nodes, and the nodes it keeps out of it. */
internal class TabOrder(private val overlays: ViewGroup) {
	private val places = SparseArray<Place>()

	fun index(node: Int, value: Int) = change(node) { it.index = value }

	fun group(node: Int, value: Boolean) = change(node) { it.isGroup = value }

	fun stop(node: Int, value: Boolean) = change(node) { it.isStop = value }

	fun forget(node: Int) = places.remove(node)

	fun clear() = places.clear()

	/**
	 * Takes out of [views], which a key finds the next view to focus in, those from [from] on that no key moves focus to,
	 * apart from the one that has focus, which it goes on from. If the key goes through them in order, as Tab does and
	 * [direction] says, puts them in the order of the app's tab indexes, and those with the same one as Android has them.
	 */
	fun arrange(views: ArrayList<View>, from: Int, direction: Int) {
		if (places.size() == 0) return
		val added = views.subList(from, views.size)
		added.removeAll { !it.isFocused && isKeptOut(it) }
		if (direction != View.FOCUS_FORWARD && direction != View.FOCUS_BACKWARD) return
		val firstIn = HashMap<View, Int>()
		val paths = HashMap<View, List<Int>>()
		for ((at, view) in added.withIndex()) paths[view] = path(view, at) { list -> firstIn.getOrPut(list) { at } }
		added.sortWith { one, other -> compare(paths.getValue(one), paths.getValue(other)) }
	}

	/**
	 * Where [view] comes, which Android has at [at]: the place of the overlay it is in, which is after the content, then
	 * that of each group and list it is in, from the outermost in, and its own. Such a place is an index and then where it
	 * comes among those with the same one: a view where Android has it, a list where Android has the first view in it, as
	 * [firstIn] tells, and what is in a group after both, as in GPUI.
	 */
	private inline fun path(view: View, at: Int, firstIn: (View) -> Int): List<Int> {
		val path = ArrayDeque<Int>()
		var child = view
		while (true) {
			if (child is NodeView) {
				val place = places[child.node]
				val amongEquals = when {
					path.isEmpty() -> at
					place?.isGroup == true -> Int.MAX_VALUE
					child is ListView -> firstIn(child)
					else -> null
				}
				if (amongEquals != null) {
					path.addFirst(amongEquals)
					path.addFirst(place?.index ?: 0)
				}
			}
			val around = child.parent as? View
			if (around == null || around === overlays) break
			child = around
		}
		path.addFirst(overlays.indexOfChild(child))
		return path
	}

	private fun compare(one: List<Int>, other: List<Int>): Int {
		for (index in 0 until minOf(one.size, other.size)) {
			if (one[index] != other[index]) return one[index].compareTo(other[index])
		}
		return one.size.compareTo(other.size)
	}

	/** Whether the app keeps the node of [view], or of the nearest view around one that its own code made, out of the order. */
	private fun isKeptOut(view: View): Boolean {
		val node = generateSequence(view) { it.parent as? View }.firstNotNullOfOrNull { it as? NodeView }
		return node != null && places[node.node]?.isStop == false
	}

	private inline fun change(node: Int, change: (Place) -> Unit) {
		val place = places[node] ?: Place().also { places.put(node, it) }
		change(place)
		if (place.index == 0 && !place.isGroup && place.isStop) places.remove(node)
	}

	private class Place {
		var index = 0
		var isGroup = false
		var isStop = true
	}
}
