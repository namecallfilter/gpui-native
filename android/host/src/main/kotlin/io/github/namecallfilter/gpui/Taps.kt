package io.github.namecallfilter.gpui

import android.util.SparseBooleanArray
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.hypot

/**
 * The clicks and long presses that Android makes on the views of nodes, and the double taps that two clicks make.
 *
 * A click that a touch makes on a node that takes double taps waits for a second tap, as Compose's `combinedClickable`
 * has it wait. If a finger that [makesSecondTap] comes down, the click waits on until that finger lifts: a click it makes
 * on the node is then a double tap in place of the two, and the first is reported if it makes none, or makes a long
 * press. Otherwise the first is reported once Android's double tap timeout has passed, or before that as another finger
 * comes down or another click is made, so that the app is told of clicks in the order they were made in.
 */
internal class Taps(private val view: View, private val host: Host) {
	interface Host {
		/** Whether a touch at ([x], [y]) in the host's view goes to the view of [node] or to a view in it. */
		fun isAt(node: Int, x: Float, y: Float): Boolean

		/** Tells the app that [source] clicked [node]. */
		fun click(node: Int, source: Int)

		/** Tells the app that [source] made a long press on [node], with a finger that came down at ([x], [y]) if it is one. */
		fun longPress(node: Int, source: Int, x: Float, y: Float)

		/** Tells the app of a double tap on [node], whose second tap came down at ([x], [y]). */
		fun doubleTap(node: Int, x: Float, y: Float)
	}

	private val slop = ViewConfiguration.get(view.context).scaledDoubleTapSlop

	/** The nodes that take double taps. */
	private val declared = SparseBooleanArray()

	/** The fingers that are down on the host's view, the first to come down first. */
	private val down = ArrayList<Finger>()

	/**
	 * The fingers that have lifted and may have made clicks that Android has yet to run, the first to lift first. One is
	 * `null` if its down still waited to be seen when the app left the host, and so never was.
	 */
	private val lifted = ArrayDeque<Finger?>()

	/** The click that waits for a second tap, if one does. */
	private var first: Click? = null

	private val timeout = Runnable(::settle)

	/** Has [node] take double taps, or not. */
	fun declare(node: Int, takes: Boolean) = if (takes) declared.put(node, true) else declared.delete(node)

	/** Drops the click that waits on [node], which no longer takes clicks. */
	fun drop(node: Int) {
		if (first?.node == node) forgetFirst()
	}

	/** Forgets [node], which is gone. */
	fun forget(node: Int) {
		declared.delete(node)
		drop(node)
	}

	fun clear() {
		declared.clear()
		forgetFirst()
	}

	/**
	 * Follows [event] of a touch on the host's view, in its coordinates, before the views in it are given it. For each
	 * finger that lifts, [clicked] is called once the click it may have made has run.
	 */
	fun follow(event: MotionEvent) {
		val id = event.getPointerId(event.actionIndex)
		when (event.actionMasked) {
			MotionEvent.ACTION_DOWN -> {
				down.clear()
				comeDown(event, id)
			}
			MotionEvent.ACTION_POINTER_DOWN -> comeDown(event, id)
			MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
				val finger = down.find { it.id == id }
				down.remove(finger)
				finger?.upTime = event.eventTime
				lifted.addLast(finger)
			}
			MotionEvent.ACTION_CANCEL -> {
				down.clear()
				settle()
			}
		}
	}

	private fun comeDown(event: MotionEvent, id: Int) {
		val finger = Finger(id, event.getX(event.actionIndex), event.getY(event.actionIndex))
		down.add(finger)
		val first = first ?: return
		if (makesSecondTap(first, finger, event.eventTime)) {
			first.second = finger
			view.removeCallbacks(timeout)
		} else {
			settle()
		}
	}

	/**
	 * Whether [finger], which comes down at [time], can make the second tap of a double tap whose first is [click]: on its
	 * node, and as near it and as soon after it as Android's `GestureDetector` has it, but not so soon that it is the first
	 * touch bouncing.
	 */
	private fun makesSecondTap(click: Click, finger: Finger, time: Long): Boolean {
		val tap = click.finger
		return click.second == null && time - tap.upTime in DOUBLE_TAP_MIN_TIME..ViewConfiguration.getDoubleTapTimeout() &&
			hypot(finger.x - tap.x, finger.y - tap.y) < slop && host.isAt(click.node, finger.x, finger.y)
	}

	/** Takes the click of the finger that lifted first as made, if it made one, and reports the click that waits for its tap. */
	fun clicked() {
		val finger = lifted.removeFirst()
		if (finger != null && first?.second === finger) settle()
	}

	/** Reports the click that waits for a second tap, if one does, as none follows it. */
	fun settle() {
		val click = first ?: return
		forgetFirst()
		host.click(click.node, Wire.ClickSource.TOUCH)
	}

	/** Takes a click that [source] made on [node]. */
	fun click(node: Int, source: Int) {
		// A click that the host app's own code makes counts as a touch, with no finger that has lifted.
		val finger = if (source == Wire.ClickSource.TOUCH && declared[node]) lifted.firstOrNull() else null
		if (finger != null && first?.node == node && first?.second === finger) {
			forgetFirst()
			host.doubleTap(node, finger.x, finger.y)
			return
		}
		settle()
		if (finger == null) return host.click(node, source)
		first = Click(node, finger)
		view.postDelayed(timeout, ViewConfiguration.getDoubleTapTimeout().toLong())
	}

	/** Takes a long press on [node] that [source] made, or a key if that is a touch and no finger is down. */
	fun longPress(node: Int, source: Int) {
		settle()
		// The node can have moved from under the finger since it came down.
		val finger = down.findLast { host.isAt(node, it.x, it.y) } ?: down.lastOrNull()
		// Android makes the long press of a key after the event of the key, in which the host knows its source.
		val key = source == Wire.ClickSource.TOUCH && finger == null
		host.longPress(node, if (key) Wire.ClickSource.KEYBOARD else source, finger?.x ?: 0f, finger?.y ?: 0f)
	}

	private fun forgetFirst() {
		first = null
		view.removeCallbacks(timeout)
	}

	/** The finger [id], which came down at ([x], [y]) in the host's view. */
	private class Finger(val id: Int, val x: Float, val y: Float) {
		/** When the finger lifted, once it has. */
		var upTime = 0L
	}

	/** A click on [node] that the tap of [finger] made. */
	private class Click(val node: Int, val finger: Finger) {
		/** The finger whose tap would be the second, once it is down. */
		var second: Finger? = null
	}
}

/** Android's `ViewConfiguration.getDoubleTapMinTime`, which apps cannot call. */
private const val DOUBLE_TAP_MIN_TIME = 40L
