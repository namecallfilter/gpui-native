package io.github.namecallfilter.gpui

import kotlinx.coroutines.CompletableDeferred
import org.json.JSONObject
import org.json.JSONTokener

// Main thread only.
internal class AppCalls(private val start: (Long, String, String) -> Unit, private val cancel: (Long) -> Unit) {
	private val waiting = HashMap<Long, CompletableDeferred<String>>()
	private var last = 0L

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
