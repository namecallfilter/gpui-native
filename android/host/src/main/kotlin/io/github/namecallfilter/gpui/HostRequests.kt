package io.github.namecallfilter.gpui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Runs the app's requests of what is registered with [GpuiHost] on the main thread, and gives [answers] what comes of
 * each there. The app asks from its own thread, and nothing it calls here waits for the main thread.
 */
internal class HostRequests(private val answers: Answers) {
	/** What a request is answered with, by its id, until the app cancels it. Values are JSON. */
	interface Answers {
		/** Ends a call, whose method returned [value]. */
		fun reply(request: Long, value: String)

		/** Gives a stream's next item. */
		fun streamItem(request: Long, value: String)

		/** Ends a stream, whose flow ended. */
		fun streamEnded(request: Long)

		/** Ends a request of a method or a stream that is not registered as [name]. */
		fun notRegistered(request: Long, name: String)

		/** Ends a request whose method or flow threw [exception]. */
		fun failed(request: Long, exception: Exception)
	}

	private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

	/** The requests that run, by id. It belongs to the main thread. */
	private val running = HashMap<Long, Job>()

	fun call(request: Long, name: String, arguments: String) = start(request) {
		val method = GpuiHost.method(name) ?: return@start answers.notRegistered(request, name)
		answers.reply(request, json(method(parse(arguments))))
	}

	fun openStream(request: Long, name: String, arguments: String) = start(request) {
		val stream = GpuiHost.stream(name) ?: return@start answers.notRegistered(request, name)
		stream(parse(arguments)).collect { answers.streamItem(request, json(it)) }
		answers.streamEnded(request)
	}

	// The main thread runs what is launched in the order it is launched, so a request has started when its cancel runs.
	fun cancel(request: Long) {
		scope.launch { running[request]?.cancel() }
	}

	private fun start(request: Long, run: suspend () -> Unit) {
		scope.launch {
			running[request] = coroutineContext.job
			try {
				run()
			} catch (e: Exception) {
				// A timeout of the app's code is a cancellation too, but not one of the request.
				ensureActive()
				answers.failed(request, e)
			} finally {
				running.remove(request)
			}
		}
	}

	/** The arguments that [json] has, where a Rust unit struct is null. */
	private fun parse(json: String) = if (json == "null") JSONObject() else JSONObject(json)

	private fun json(value: Any?): String {
		val wrapped = if (value == Unit) JSONObject.NULL else JSONObject.wrap(value)
		// Android writes the JSON only of an object or an array, and returns null for one that holds what has none.
		val array: String? = wrapped?.let { JSONArray().put(it).toString() }
		return requireNotNull(array) { "a value of ${value?.javaClass?.name} has no JSON" }.removeSurrounding("[", "]")
	}
}
