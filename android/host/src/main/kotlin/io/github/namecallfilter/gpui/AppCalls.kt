package io.github.namecallfilter.gpui

import kotlinx.coroutines.CompletableDeferred
import org.json.JSONObject
import org.json.JSONTokener

/**
 * The calls that the app's Android code makes of the app's methods. [start] gives the app a call's id, the method's name
 * and its JSON arguments, and [cancel] takes back the call with an id. It belongs to the main thread.
 */
internal class AppCalls(private val start: (Long, String, String) -> Unit, private val cancel: (Long) -> Unit) {
	/** The calls that the app has not answered, by id. */
	private val waiting = HashMap<Long, CompletableDeferred<String>>()
	private var last = 0L

	/** Calls the method [name], as [GpuiHost.callApp] says. */
	suspend fun call(name: String, arguments: JSONObject?): Any? {
		val call = ++last
		start(call, name, arguments.toString())
		val answer = CompletableDeferred<String>()
		waiting[call] = answer
		try {
			return JSONTokener(answer.await()).nextValue().takeUnless { it == JSONObject.NULL }
		} finally {
			if (waiting.remove(call) != null) cancel(call)
		}
	}

	fun reply(call: Long, value: String) {
		waiting.remove(call)?.complete(value)
	}

	fun fail(call: Long, error: String) {
		waiting.remove(call)?.completeExceptionally(AppCallException(error))
	}
}
