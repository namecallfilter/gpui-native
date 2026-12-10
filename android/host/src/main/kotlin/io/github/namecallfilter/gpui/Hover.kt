package io.github.namecallfilter.gpui

import android.view.InputDevice
import android.view.MotionEvent

/**
 * The nodes that a mouse or a stylus hovers over: each whose view a click there would go to or through. Android has at
 * most one view hovered, the innermost that can be clicked, where GPUI has every element around it hovered too.
 */
internal class Hover(private val host: Host) {
	interface Host {
		/** The nodes that a pointer at ([x], [y]) in the host's view is over, from the outermost in. */
		fun nodesUnder(x: Float, y: Float): List<Int>

		/** Shows [node] hovered over, or not. */
		fun show(node: Int, hovered: Boolean)

		/** Tells the app that the pointer is over [node], or no longer is. */
		fun report(node: Int, hovered: Boolean)

		/** Tells the app that the pointer is at ([x], [y]) in the host's view. */
		fun move(x: Float, y: Float)
	}

	/** The nodes that the pointer is over, from the outermost in. */
	private var over = emptyList<Int>()

	/** The nodes that the app asks to be told of. */
	private val declared = HashSet<Int>()

	/** Those that the app was last told that the pointer is over. */
	private var told = emptyList<Int>()

	operator fun contains(node: Int) = node in over

	/** Has the app be told when the pointer is over [node], or not. */
	fun declare(node: Int, reports: Boolean) {
		if (reports) {
			declared.add(node)
		} else {
			declared.remove(node)
			if (node in told) told -= node
		}
	}

	/** Forgets [node], which is gone. */
	fun forget(node: Int) {
		declare(node, false)
		if (node in over) over -= node
	}

	fun clear() {
		over = emptyList()
		declared.clear()
		told = emptyList()
	}

	/** Follows [event] of a pointer that hovers over the host's view, in its coordinates. */
	fun follow(event: MotionEvent) {
		// The finger of someone who explores the screen with a screen reader hovers too.
		if (!event.isFromSource(InputDevice.SOURCE_MOUSE) && !event.isFromSource(InputDevice.SOURCE_STYLUS)) return
		if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) {
			end()
		} else {
			moveTo(host.nodesUnder(event.x, event.y))
			host.move(event.x, event.y)
		}
	}

	/** Has the pointer be over no node. */
	fun end() = moveTo(emptyList())

	private fun moveTo(nodes: List<Int>) {
		val left = over - nodes
		val entered = nodes - over
		over = nodes
		for (node in left) host.show(node, false)
		for (node in entered) host.show(node, true)
		for (node in told - nodes) host.report(node, false)
		val reported = nodes.filter { it in declared }
		for (node in reported - told) host.report(node, true)
		told = reported
	}
}
