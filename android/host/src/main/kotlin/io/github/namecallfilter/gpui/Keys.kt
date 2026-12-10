package io.github.namecallfilter.gpui

import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager

/**
 * The keys of a hardware keyboard that the host offers the app before Android has them, which are those that the app
 * could use.
 *
 * Android wants to know at once whether a key is used, and the app answers later, from its own thread. So a key that is
 * offered counts as used, and is given back to Android if the app answers that it is not. Keys that go down meanwhile are
 * offered too, whether or not the app could use them, and Android is given back each in its turn. Only those that GPUI
 * has no name for, such as Back and a modifier alone, go to Android at once.
 */
internal class Keys(private val host: View) {
	/** A key that the app was offered, or that came up behind one. [used] is null until the app answers. */
	private class Offered(val id: Int, val event: KeyEvent, var used: Boolean?)

	private val offered = ArrayDeque<Offered>()

	/** The events given back to Android that it has yet to dispatch. */
	private val givenBack = ArrayList<KeyEvent>()

	/** The codes of the keys that are down and that the app used, so that Android is not told that they come up. */
	private val used = HashSet<Int>()

	/** The codes of the keys that are down and that Android gives only to [offerUnhandled] until they come up. */
	private val captured = HashSet<Int>()

	/** Offers [event] to the app if it could use it. Returns whether nothing else may handle it for now. */
	fun offer(event: KeyEvent): Boolean {
		// An on-screen keyboard edits the text between its keys, which would come after those edits.
		if (event in givenBack || event.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return false
		val code = event.keyCode
		val plain = event.getUnicodeChar(event.metaState and PLAIN)
		when (event.action) {
			KeyEvent.ACTION_DOWN -> {
				val waits = offered.isNotEmpty() || givenBack.isNotEmpty()
				val id = Bridge.nativeKeyDown(code, event.metaState, plain, event.unicodeChar, event.repeatCount > 0, waits)
				if (id == NOT_OFFERED) {
					used.remove(code)
					return false
				}
				offered.add(Offered(id, event, null))
			}
			KeyEvent.ACTION_UP -> {
				Bridge.nativeKeyUp(code, event.metaState, plain, event.unicodeChar)
				val downWaits = offered.any { it.event.keyCode == code } || givenBack.any { it.keyCode == code }
				if (!downWaits) return used.remove(code)
				offered.add(Offered(NOT_OFFERED, event, false))
				settle()
			}
			else -> return false
		}
		return true
	}

	/**
	 * Offers [event], which no view handled, to the app as [offer] does if that is for want of a view that has focus, or if
	 * it is the release of a key that the app used while a view had focus.
	 */
	fun offerUnhandled(event: KeyEvent): Boolean {
		val code = event.keyCode
		if (event.action == KeyEvent.ACTION_UP) return (captured.remove(code) || code in used) && offer(event)
		if (code !in captured && host.rootView.findFocus() != null) return false
		return offer(event).also { if (it) captured.add(code) }
	}

	/** Takes the app's answer of whether it used the key that it was offered as [id]. */
	fun answered(id: Int, used: Boolean) {
		// A key that was offered before the window lost focus is in the queue no more.
		offered.find { it.id == id }?.used = used
		settle()
	}

	/** Forgets every key, as Android drops those that were on their way to a window that loses focus. */
	fun clear() {
		offered.clear()
		givenBack.clear()
		used.clear()
		captured.clear()
	}

	/** Gives back to Android the keys at the front of the queue that the app answered and did not use. */
	private fun settle() {
		while (true) {
			val first = offered.firstOrNull() ?: return
			val isUsed = first.used ?: return
			val code = first.event.keyCode
			// Android would give this one to [offerUnhandled] alone too.
			if (!isUsed && code in captured) return
			offered.removeFirst()
			val isKept = when {
				first.event.action == KeyEvent.ACTION_UP -> used.remove(code)
				isUsed -> used.add(code).let { true }
				else -> used.remove(code).let { false }
			}
			if (!isKept) giveBack(first.event)
		}
	}

	private fun giveBack(event: KeyEvent) {
		// Android dispatches a copy of an event that has this flag, which would not be the one in `givenBack`.
		val again = KeyEvent.changeFlags(event, event.flags and KeyEvent.FLAG_FROM_SYSTEM.inv())
		givenBack.add(again)
		// This is how an input method gives a window a key that it does not use itself. Android dispatches the event to the
		// views and then does all that it does with a key they leave, such as moving focus. It posts that to this thread.
		host.context.getSystemService(InputMethodManager::class.java).dispatchKeyEventFromInputMethod(host, again)
		host.post { givenBack.remove(again) }
	}

	private companion object {
		/** The id of no key, which the native side gives a key that it does not offer. */
		const val NOT_OFFERED = 0

		/** The modifiers that make a key type another character that it has printed on it. */
		const val PLAIN = KeyEvent.META_SHIFT_MASK or KeyEvent.META_NUM_LOCK_ON
	}
}
